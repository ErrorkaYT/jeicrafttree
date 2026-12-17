package com.example.jeicrafttree.tree;

import mezz.jei.api.ingredients.IIngredientSupplier;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.IRecipeCategoriesLookup;
import mezz.jei.api.recipe.IRecipeLookup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import org.jetbrains.annotations.Nullable;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Рекурсивный построитель дерева крафта поверх публичного JEI-рантайма (19.64.0.455).
 *
 * ТЗ (обновление): индексация НЕ ограничена ванильными типами рецептов — обходятся
 * ВСЕ категории JEI, включая кастомные (Create mechanical_crafting/cutting/pressing/
 * milling/crushing, машины HBM и т.п.).
 *
 * Источники рецептов и ингредиенты (все подписи сверены по исходникам JEI
 * 19.64.0.455 в workspace):
 *  - IJeiRuntime.getRecipeManager() — mezz/jei/api/runtime/IJeiRuntime.java;
 *  - IRecipeManager.createRecipeCategoryLookup() -> IRecipeCategoriesLookup
 *    .includeHidden().get() — Stream<IRecipeCategory<?>> (mezz/jei/api/recipe/
 *    IRecipeCategoriesLookup.java, since 9.5.0);
 *  - IRecipeCategory.getRecipeType() — RecipeType<T> (mezz/jei/api/recipe/category/
 *    IRecipeCategory.java:26);
 *  - IRecipeManager.createRecipeLookup(RecipeType) -> IRecipeLookup.includeHidden().get()
 *    — Stream<R> (mezz/jei/api/recipe/IRecipeLookup.java, since 9.5.0);
 *  - IRecipeManager.getRecipeIngredients(IRecipeCategory<T>, T) -> IIngredientSupplier
 *    (mezz/jei/api/recipe/IRecipeManager.java, since 19.9.0) — реализация
 *    mezz/jei/library/util/IngredientSupplierHelper вызывает category.setRecipe(...)
 *    на headless-билдере, т.е. работает ЛЮБОЮ категорию;
 *  - IIngredientSupplier.getIngredients(RecipeIngredientRole.INPUT/OUTPUT)
 *    -> List<ITypedIngredient<?>> (mezz/jei/api/ingredients/IIngredientSupplier.java,
 *    since 19.9.0); ITypedIngredient.getItemStack() -> Optional<ItemStack>;
 *  - IRecipeManager.createRecipeCatalystLookup(RecipeType).getItemStack()
 *    -> Stream<ItemStack> (mezz/jei/api/recipe/IRecipeCatalystLookup.java, since 11.1.1)
 *    — иконка типа рецепта у узлов кастомных категорий.
 *
 * ВАЖНО про теги: IIngredientSupplier не несёт TagKey (в 19.64.0 slot-билдер
 * теги не хранит — проверено по mezz/jei/library/gui/recipes/supplier/builder/
 * IngredientSupplierBuilder.java). Поэтому для ванильных RecipeHolder входы
 * берутся из vanilla Recipe.getIngredients() (Ingredient.TagValue даёт tagKey —
 * он нужен Totals для агрегации по тегу руды), а для кастомных рецептов модов —
 * из supplier.getIngredients(INPUT). Выходы (OUTPUT) для ВСЕХ рецептов берутся
 * из supplier — это покрывает multi-output (Create Mechanical Crafting, HBM).
 *
 * Фильтрация категорий (ТЗ, пункт 4):
 *  - uid содержит "fuel" (JEI-топливо minecraft:fuel и mod-топливные категории);
 *  - uid содержит "info" (jei:information и другие информационные категории);
 *  - recipeType == null / пустой uid;
 *  - рецепты без единого OUTPUT-стекa (в т.ч. категории, где только CATALYST).
 *
 * Приоритет кандидатов (в стиле JEI Plus Plus «preferredRecipe»): ванильные
 * крафт/плавка прежде кастомных категорий; альтернативы сохраняются для
 * ПКМ-переключения (recipeAlternatives).
 *
 * Защита от циклов (ТЗ, пункт 4; образец — JEI Plus Plus RecipeTreeData.expand):
 * path-based детектор по recipeKey — по каждой ветке рекурсии передаётся
 * Set<String> recipeKey (typeUid|registryId или identityHashCode + outputItem).
 * Кандидат, чей recipeKey уже есть в path ветки, ПРОПУСКАЕТСЯ при выборе
 * рецепта; «Циклическим крафтом» помечается узел, у которого ВСЕ кандидаты
 * цикличны. recipeKey добавляется в path ТОЛЬКО после того, как рецепт найден
 * (корень не может быть «циклом») и снимается после построения поддерева.
 * Никаких глобальных visited-сетов и обходов графа — только O(1)-проверки.
 * ВАЖНО: цикл НЕ определяется по одному лишь вхождению ПРЕДМЕТА в path — при
 * слитке↔блоке железа (слиток -> блок -> слиток) предметный детектор помечал
 * слиток ложным «Циклическим крафтом», хотя рецепт плавки руды существовал.
 */
public class CraftTreeBuilder {

    public static final Logger LOGGER = LogManager.getLogger("jeicrafttree");

    /** Отладочный дамп дерева/индекса в лог: -Djeicrafttree.debug=true. В релизе — тишина. */
    public static final boolean DEBUG = Boolean.getBoolean("jeicrafttree.debug");

    private static final int MAX_DEPTH = 48;

    /**
     * Бюджет узлов на одну сборку дерева (образец — MAX_NODES=384 в JEI Plus Plus):
     * страховка от экспоненциального разрастания ветвей на патологических графах модов.
     * При исчерпании дочерние узлы не создаются (узел остаётся шагом «скрафтить»).
     */
    private static final int MAX_NODES = 1200;

    /** Тип рецепта: определяет иконку узла (сетка крафта / печь / коптильня / костёр / катализатор категории). */
    public enum CraftType { CRAFTING, SMELTING, BLASTING, SMOKING, CAMPFIRE, CUSTOM }

    /**
     * Один входной слот рецепта: канонический стек + ВСЕ альтернативы (тег, развёрнутый
     * в List&lt;ItemStack&gt;) + тег, если ингредиент задан через тег (иначе null).
     * Аналог «getItemStacks()» из EMI — здесь Ingredient.getItems() (ваниль) или
     * ITypedIngredient.getItemStack() (поставщик JEI).
     */
    public record Slot(ItemStack canonical, List<ItemStack> alternatives,
                       @Nullable TagKey<Item> tagKey) {}

    /**
     * Кандидат рецепта для выхода (ТЗ, пункты 1 и 4): тип, RecipeSnapshot
     * (RecipeRef со стабильным ключом + входы/выходы по СТРОГИМ ролям INPUT/OUTPUT),
     * заголовок категории, sourceId, иконка-катализатор для кастомных категорий,
     * recipeKey для path-детектора циклов (type|id/identity|outputItem) и
     * канонический выход этого кандидата.
     */
    public record Candidate(
            CraftType type,
            RecipeSnapshot snapshot,
            Component title,
            String sourceId,
            @Nullable ItemStack catalystIcon,
            String recipeKey,
            ItemStack output) {

        public RecipeRef ref() {
            return snapshot.ref();
        }

        public List<Slot> inputs() {
            return snapshot.inputs();
        }

        public List<ItemStack> outputs() {
            return snapshot.outputs();
        }
    }

    private final IRecipeManager recipeManager;
    /** индекс: предмет-выход -> все рецепты-кандидаты (строится один раз). */
    private final Map<IngKey, List<Candidate>> index = new HashMap<>();
    private boolean indexed = false;
    /** Дедуп одних и тех же объектов рецептов между категориями (identity). */
    private final Set<Object> seenRecipes = Collections.newSetFromMap(new IdentityHashMap<>());

    public CraftTreeBuilder(IJeiRuntime runtime) {
        this.recipeManager = runtime.getRecipeManager(); // JEI: IJeiRuntime.getRecipeManager()
    }

    /**
     * Собрать дерево от целевого стека. totals заполняются (только листья + излишки).
     * recipeOverrides/stackOverrides — принудительный выбор варианта (ПКМ), ключ — IngKey.
     * rawMarks — предметы, помеченные пользователем «основными» (Shift+ПКМ): для них
     * рецепт НЕ ищется и дети НЕ создаются — узел становится базовым материалом.
     */
    public CraftNode build(ItemStack target, Totals totals,
                           Map<IngKey, Integer> recipeOverrides, Map<IngKey, Integer> stackOverrides,
                           Set<IngKey> rawMarks) {
        ensureIndexed();
        totals.clear();
        IngKey rootKey = IngKey.of(target);
        Slot rootSlot = new Slot(target.copy(), List.of(target.copy()), null);
        // Path-детектор циклов (ТЗ, пункт 4): recipeKey текущей ветки. Корень НЕ
        // добавляется в path до поиска и проверки рецепта — корень не может быть
        // «Циклическим крафтом» без предка в path.
        return expand(rootKey, Math.max(1, target.getCount()), rootSlot,
                new HashSet<>(), new HashSet<>(), 0, totals, recipeOverrides,
                stackOverrides, rawMarks, null, new int[]{MAX_NODES});
    }

    // ---------- индексация рецептов (ВСЕ категории JEI) ----------

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void ensureIndexed() {
        if (indexed) {
            return;
        }
        indexed = true;
        long started = System.currentTimeMillis();
        Map<String, Integer> indexedCounts = new TreeMap<>();
        int skippedCategories = 0;
        int skippedFuel = 0;
        int skippedInfo = 0;
        int skippedNoOutput = 0;
        int errors = 0;

        // IRecipeManager.createRecipeCategoryLookup().includeHidden() — подтверждено
        // (IRecipeManager.java:55, IRecipeCategoriesLookup.includeHidden() since 9.5.0).
        final IRecipeCategoriesLookup categories;
        try {
            categories = recipeManager.createRecipeCategoryLookup().includeHidden();
        } catch (Throwable t) {
            LOGGER.error("[TREE-INDEX] createRecipeCategoryLookup failed", t);
            return;
        }

        for (IRecipeCategory<?> category : categories.get().toList()) {
            IRecipeCategory raw = (IRecipeCategory) category;
            RecipeType<?> type;
            ResourceLocation uid;
            try {
                type = raw.getRecipeType();               // IRecipeCategory.getRecipeType()
                uid = type == null ? null : type.getUid(); // RecipeType.getUid()
            } catch (Throwable t) {
                skippedCategories++;
                if (DEBUG) {
                    LOGGER.warn("[TREE-INDEX] category {} broke on getRecipeType: {}",
                            category.getClass().getName(), t.toString());
                }
                continue;
            }
            if (type == null || uid == null || uid.getPath().isEmpty()) {
                skippedCategories++;
                continue;
            }
            // Фильтры (ТЗ, пункт 4): топливо и информационные категории.
            String uidStr = uid.toString();
            if (uid.getPath().contains("fuel")) {
                skippedFuel++;
                continue;
            }
            if (uidStr.contains("info")) {
                skippedInfo++;
                continue;
            }

            List recipes;
            try {
                // IRecipeManager.createRecipeLookup(RecipeType).includeHidden().get()
                // — Stream<R>; для ванильных типов элементы RecipeHolder<R>,
                // для кастомных — объекты рецептов категории (Create/HBM).
                IRecipeLookup lookup = recipeManager.createRecipeLookup(type);
                recipes = lookup.includeHidden().get().toList();
            } catch (Throwable t) {
                skippedCategories++;
                if (DEBUG) {
                    LOGGER.warn("[TREE-INDEX] lookup failed for {}: {}", uidStr, t.toString());
                }
                continue;
            }

            for (Object recipeObj : recipes) {
                if (recipeObj == null || !seenRecipes.add(recipeObj)) {
                    continue;
                }
                try {
                    if (!indexRecipe(raw, type, recipeObj, indexedCounts)) {
                        skippedNoOutput++;
                    }
                } catch (Throwable t) {
                    errors++;
                    if (DEBUG) {
                        LOGGER.warn("[TREE-INDEX] recipe {} in {} failed: {}",
                                recipeObj.getClass().getName(), uidStr, t.toString());
                    }
                }
            }
        }
        if (DEBUG) {
            LOGGER.info("[TREE-INDEX] {} за {} мс: recipes by type: {}; skipped categories: {}"
                            + " (fuel: {}, info: {}), recipes без OUTPUT: {}, ошибок: {}",
                    index.values().stream().mapToInt(List::size).sum(),
                    System.currentTimeMillis() - started,
                    indexedCounts, skippedCategories, skippedFuel, skippedInfo,
                    skippedNoOutput /*recipes without OUTPUT*/, errors);
        }
    }

    /**
     * @return true — рецепт проиндексирован (есть хотя бы один OUTPUT-стек);
     *         false — пропущен (нет OUTPUT / поставщик недоступен для не-ванильного).
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private boolean indexRecipe(IRecipeCategory category, RecipeType<?> type, Object recipeObj,
                                Map<String, Integer> indexedCounts) {
        // ---- 1. Слоты JEI по ГРУППАМ (HeadlessLayoutBuilder), а НЕ через
        // IIngredientSupplier: поставщик JEI склеивает все слоты одной роли в ОДИН
        // плоский список и теряет границы слотов. Из-за этого HBM-пресс
        // (PressPage: page.input(48,6).items(stamps) — ВСЕ виды штампа в ОДНОМ
        // слоте) давал N «отдельных» INPUT-слотов — дерево строило отдельный
        // узел на каждый вид штампа. Теперь мы сами вызываем
        // category.setRecipe(builder, recipe, FocusGroup.EMPTY) (то же, что делает
        // JEI внутри IngredientSupplierHelper) и сохраняем слоты по отдельности:
        // один слот = один узел, а разные стеки слота — его alternatives (ПКМ/V).
        HeadlessLayoutBuilder layout = new HeadlessLayoutBuilder();
        boolean layoutOk = false;
        try {
            if (category.isHandled(recipeObj)) {
                ((IRecipeCategory) category).setRecipe(layout, recipeObj,
                        mezz.jei.library.focus.FocusGroup.EMPTY);
                layoutOk = true;
            }
        } catch (Throwable t) {
            if (DEBUG) {
                LOGGER.warn("[TREE-INDEX] setRecipe failed for {}: {}",
                        recipeObj.getClass().getName(), t.toString());
            }
        }
        // Резервный поставщик JEI (плоский список) — только если setRecipe не сработал.
        IIngredientSupplier supplier = null;
        if (!layoutOk) {
            try {
                supplier = recipeManager.getRecipeIngredients(category, recipeObj);
            } catch (Throwable t) {
                if (DEBUG) {
                    LOGGER.warn("[TREE-INDEX] getRecipeIngredients failed for {}: {}",
                            recipeObj.getClass().getName(), t.toString());
                }
            }
        }

        Recipe<?> vanilla = null;
        if (recipeObj instanceof RecipeHolder<?> holder) {
            vanilla = holder.value();
        } else if (recipeObj instanceof Recipe<?> r) {
            vanilla = r;
        }

        // ---- 2. Входы: ТОЛЬКО роль INPUT, по слотам (каждый слот — один узел,
        // стеки слота — alternatives) ----
        InputRead read = layoutOk ? readInputs(layout) : readInputs(supplier);
        List<Slot> inputs = read.slots();
        int inputSlotCount = read.slotCount();
        boolean unsupportedInputs = read.unsupported();

        // ВАНИЛЬНЫЕ входы — ТОЛЬКО если они реально непустые. Проверка
        // «recipeObj instanceof Recipe» НЕ означает «ванильный рецепт»: модовые
        // GenericRecipe из HBM/NTM-DE тоже implements Recipe (через свой backport
        // RecipeCompat), но их getIngredients() — пустой default-метод ванильного
        // Recipe. Раньше из-за этого ВСЕ HBM-рецепты (assembly_machine, anvil,
        // centrifuge, press, chemical_plant и т.д.) уходили «ванильным путём»,
        // получали 0 входов и отбрасывались (в логе: [TREE-INDEX] skip (no inputs):
        // com.hbm.inventory.recipes.*). Теперь источник истины — поставщик JEI
        // (INPUT-слоты, которые категория реально кладёт в layout), а ванильные
        // слоты берём лишь когда они есть — они сохраняют TagValue -> tagKey
        // (нужно Totals для агрегации по тегу руды; поставщик тегов не несёт).
        if (vanilla != null) {
            List<Slot> vanillaInputs = vanillaSlots(vanilla);
            if (!vanillaInputs.isEmpty()) {
                inputs = vanillaInputs;
                inputSlotCount = vanillaInputs.size();
                unsupportedInputs = false;
            }
        }

        // ---- 3. Выходы: ТОЛЬКО роль OUTPUT, по слотам (multi-output: Create
        // Mechanical Crafting, HBM — каждый выход отдельно) ----
        List<List<ItemStack>> outputSlots = layoutOk ? readOutputSlots(layout)
                : readOutputSlots(supplier);
        List<ItemStack> outputs = new ArrayList<>();
        for (List<ItemStack> slot : outputSlots) {
            outputs.addAll(slot);
        }

        // ---- 3b. РЕЗЕРВ ДЛЯ МОДОВЫХ РЕЦЕПТОВ (HBM/NTM-DE и подобных): если
        // getRecipeIngredients вернул пустой поставщик или только пустые слоты
        // (или рецепт вообще не отдал ни входов, ни выходов), извлекаем их
        // напрямую из публичных геттеров/полей объекта рецепта через reflection.
        // Срабатывает теперь для ЛЮБОГО рецепта (не только для не-Record), т.к.
        // HBM GenericRecipe тоже implements Recipe. ВАЖНО: в JEI 19.64.0.455 классов IRecipeWrapper/IIngredients/
        // IngredientsImpl УЖЕ НЕТ (сверено по jar: mezz/jei/api/ingredients содержит
        // только IIngredientSupplier/ITypedIngredient; IRecipeCategory имеет лишь
        // setRecipe(IRecipeLayoutBuilder, T, IFocusGroup)) — старое API удалено,
        // поэтому резерв сделан reflection-ом по реальным именам геттеров
        // (getIngredients/getResultItem/...), без жёстких ссылок на удалённые классы
        // и с полным catch Throwable на каждый вызов.
        if (outputs.isEmpty() && vanilla != null) {
            try {
                ItemStack result = vanilla.getResultItem(RegistryAccess.EMPTY);
                if (result != null && !result.isEmpty()) {
                    outputSlots = List.of(List.of(result.copy()));
                    outputs = List.of(result.copy());
                }
            } catch (Throwable ignore) {
                // Результат ванильного рецепта без провайдера реестра — не индексируем.
            }
        }

        if (inputs.isEmpty() || outputs.isEmpty()) {
            ReflectExtract extracted = reflectExtract(recipeObj);
            if (inputs.isEmpty() && !extracted.inputs().isEmpty()) {
                inputs = extracted.inputs();
                inputSlotCount = inputs.size();
                unsupportedInputs = false;
            }
            if (outputs.isEmpty() && !extracted.outputSlots().isEmpty()) {
                outputSlots = extracted.outputSlots();
                outputs = new ArrayList<>();
                for (List<ItemStack> slot : outputSlots) {
                    outputs.addAll(slot);
                }
            }
        }

        // Рецепт/категория без единого OUTPUT-стека не может быть целью дерева —
        // исключаем (покрывает и «только CATALYST»-категории, ТЗ пункт 4).
        if (outputs.isEmpty()) {
            return false;
        }

        // Рецепт БЕЗ единого INPUT-стека разворачивать не во что: такой кандидат
        // давал узел с рецептом, но без детей — узел не шёл ни в Totals, ни в
        // излишки («TOTAL: (пусто)» у HBM anvil-рецептов). Теперь такой рецепт
        // не индексируется: предмет становится листом («базовый материал») и
        // корректно попадает в Totals.
        if (inputs.isEmpty()) {
            if (DEBUG && REFLECT_LOG_SEEN.add(recipeObj.getClass())) {
                LOGGER.info("[TREE-INDEX] skip (no inputs): {}", recipeObj.getClass().getName());
            }
            return false;
        }

        // ---- 4. Тип рецепта и иконка ----
        CraftType craftType = craftTypeOf(vanilla);
        ResourceLocation typeUid = null;
        try {
            typeUid = type.getUid();
        } catch (Throwable ignore) {
        }
        @Nullable ItemStack catalystIcon = null;
        if (craftType == null) {
            craftType = CraftType.CUSTOM;
            catalystIcon = catalystOf(type); // IRecipeCatalystLookup.getItemStack()
        }

        // ---- 5. RecipeRef + RecipeSnapshot + индексация по КАЖДОМУ выходу ----
        ResourceLocation registryId = registryIdOf(category, recipeObj);
        // RecipeRef.of — ключ typeUid|registryId или typeUid|runtime/identityHash:
        // для кастомных категорий (Create/HBM) без registry-id ключ не схлопывается
        // в null/константу (ТЗ, пункт 4d).
        RecipeRef ref = RecipeRef.of(category, recipeObj, type, registryId);
        RecipeSnapshot snapshot = new RecipeSnapshot(ref, List.copyOf(inputs), inputSlotCount,
                unsupportedInputs, List.copyOf(outputs), List.copyOf(outputSlots));
        String sourceId = registryId != null ? registryId.toString() : "unknown";
        Component title;
        try {
            title = category.getTitle();
        } catch (Throwable t) {
            title = Component.literal(typeUid != null ? typeUid.toString() : "recipe");
        }

        String label = typeUid != null ? typeUid.toString() : "unknown";
        for (ItemStack out : outputs) {
            if (out == null || out.isEmpty()) {
                continue;
            }
            // recipeKey (ТЗ, пункт 4d): type|id/identityHash|outputItemId.
            String recipeKey = ref.key() + "|" + IngKey.of(out).id();
            Candidate candidate = new Candidate(craftType, snapshot, title, sourceId,
                    catalystIcon, recipeKey, out.copy());
            index.computeIfAbsent(IngKey.of(out), k -> new ArrayList<>()).add(candidate);
        }
        indexedCounts.merge(label, 1, Integer::sum);
        return true;
    }


    /**
     * Входы ИЗ СЛОТОВ (HeadlessLayoutBuilder): каждый INPUT-слот — один узел,
     * все предметы слота — alternatives (ПКМ/V). Слот без предметов (только
     * жидкость/пустой) пропускается, но учитывается в slotCount/unsupported.
     */
    private static InputRead readInputs(HeadlessLayoutBuilder layout) {
        List<Slot> slots = new ArrayList<>();
        int count = 0;
        boolean unsupported = false;
        for (HeadlessLayoutBuilder.SlotRec rec : layout.slots()) {
            if (rec.role != RecipeIngredientRole.INPUT) {
                continue;
            }
            count++;
            if (rec.items.isEmpty()) {
                unsupported = true; // жидкость/пустой слот — пропуск, не цикл
                continue;
            }
            List<ItemStack> stacks = new ArrayList<>();
            for (ItemStack s : rec.items) {
                if (s != null && !s.isEmpty()) {
                    stacks.add(s.copy());
                }
            }
            if (stacks.isEmpty()) {
                unsupported = true;
                continue;
            }
            slots.add(new Slot(canonicalOf(stacks), List.copyOf(stacks), null));
        }
        return new InputRead(slots, count, unsupported);
    }

    /**
     * Выходы ИЗ СЛОТОВ (HeadlessLayoutBuilder): один OUTPUT-слот — один список
     * вариантов выхода (обычно 1 стек; у HBM весовые выходы — несколько
     * вариантов того же слота).
     */
    private static List<List<ItemStack>> readOutputSlots(HeadlessLayoutBuilder layout) {
        List<List<ItemStack>> result = new ArrayList<>();
        for (HeadlessLayoutBuilder.SlotRec rec : layout.slots()) {
            if (rec.role != RecipeIngredientRole.OUTPUT) {
                continue;
            }
            List<ItemStack> stacks = new ArrayList<>();
            for (ItemStack s : rec.items) {
                if (s != null && !s.isEmpty()) {
                    stacks.add(s.copy());
                }
            }
            if (!stacks.isEmpty()) {
                result.add(List.copyOf(stacks));
            }
        }
        return result;
    }

    /** Результат чтения роли INPUT: слоты + общее число слотов + флаг «неподдерживаемые». */
    private record InputRead(List<Slot> slots, int slotCount, boolean unsupported) {}

    /**
     * Входы из поставщика JEI — ТОЛЬКО роль RecipeIngredientRole.INPUT (ТЗ, пункт 3):
     * CATALYST — другая роль и не читается, fuel-категории отсекаются при индексации,
     * getAllIngredients() без роли не используется — иначе выход рецепта попал бы
     * во входы и дал ложный цикл. Пустые/непредставимые ингредиенты (жидкости)
     * пропускаются, но помечаются флагом unsupported — это НЕ цикл.
     */
    private static InputRead readInputs(@Nullable IIngredientSupplier supplier) {
        if (supplier == null) {
            return new InputRead(List.of(), 0, false);
        }
        List<Slot> slots = new ArrayList<>();
        int count = 0;
        boolean unsupported = false;
        List<ITypedIngredient<?>> typed;
        try {
            typed = supplier.getIngredients(RecipeIngredientRole.INPUT);
        } catch (Throwable t) {
            return new InputRead(List.of(), 0, true);
        }
        for (ITypedIngredient<?> ingredient : typed) {
            count++;
            if (ingredient == null) {
                unsupported = true;
                continue;
            }
            ItemStack stack = ingredient.getItemStack().orElse(null);
            if (stack == null || stack.isEmpty()) {
                unsupported = true; // жидкость/пустой слот — пропуск, не цикл
                continue;
            }
            slots.add(new Slot(stack.copy(), List.of(stack.copy()), null));
        }
        return new InputRead(slots, count, unsupported);
    }

    /**
     * Выходы из поставщика JEI — ТОЛЬКО роль RecipeIngredientRole.OUTPUT, по слотам.
     * Multi-output рецепты (Create Mechanical Crafting, машины HBM) сохраняются
     * послотово — для сопоставления цели с выходом и учёта количества именно
     * этого выхода (ТЗ, пункт 3).
     */
    private static List<List<ItemStack>> readOutputSlots(@Nullable IIngredientSupplier supplier) {
        List<List<ItemStack>> result = new ArrayList<>();
        if (supplier == null) {
            return result;
        }
        List<ITypedIngredient<?>> typed;
        try {
            typed = supplier.getIngredients(RecipeIngredientRole.OUTPUT);
        } catch (Throwable t) {
            return result;
        }
        for (ITypedIngredient<?> ingredient : typed) {
            if (ingredient == null) {
                continue;
            }
            ItemStack stack = ingredient.getItemStack().orElse(null);
            if (stack != null && !stack.isEmpty()) {
                result.add(List.of(stack.copy()));
            }
        }
        return result;
    }

    // ---------- резервное reflection-извлечение (модовые рецепты HBM/NTM-CE) ----------

    /** Имена геттеров входов (в порядке приоритета) — только публичные методы без аргументов. */
    private static final String[] INPUT_GETTERS = {
            "getIngredients", "getInputs", "getInput", "getInputStacks", "getIngredientStacks",
            "input", "inputs", "inputItem", "inputItems"};
    /** Классы, уже залогированные (один раз на класс, чтобы не спамить лог). */
    private static final Set<Class<?>> REFLECT_LOG_SEEN = Collections.synchronizedSet(new HashSet<>());
    /** Имена геттеров выходов (в порядке приоритета). */
    private static final String[] OUTPUT_GETTERS = {
            "getResultItem", "getOutput", "getOutputs", "getResult", "getResults", "getPrimaryOutput",
            "output", "outputs", "outputItem", "outputItems", "stack", "display", "getStack"};

    /** Результат reflection-извлечения: входы (слоты) + выходы (по слотам). */
    private record ReflectExtract(List<Slot> inputs, List<List<ItemStack>> outputSlots) {}

    /**
     * Резерв для модовых рецептов, чьи категории не регистрируют INPUT/OUTPUT-слоты
     * через IRecipeLayoutBuilder (старая схема HBM/NTM-CE):getRecipeIngredients
     * возвращает пустой поставщик. В JEI 19.64.0.455 старых классов IRecipeWrapper/
     * IIngredients/IngredientsImpl БОЛЬШЕ НЕТ (сверено по jar), поэтому извлечение
     * идёт reflection-ом по реальным именам публичный геттеров объекта рецепта.
     * Каждый вызов обёрнут в try/catch Throwable — падающий/отсутствующий геттер
     * просто пропускается; НИКАКИХ выдуманных сигнатур: только имена методов и
     * ванильные типы (Ingredient/ItemStack), которые точно есть в classpath.
     */
    private static ReflectExtract reflectExtract(Object recipe) {
        List<Slot> inputs = new ArrayList<>();
        List<List<ItemStack>> outputSlots = new ArrayList<>();
        for (String name : INPUT_GETTERS) {
            Object res = invokeNoArg(recipe, name);
            if (res != null) {
                collectIngredients(res, inputs, 0);
                if (!inputs.isEmpty()) {
                    break;
                }
            }
        }
        for (String name : OUTPUT_GETTERS) {
            Object res = invokeNoArg(recipe, name);
            if (res != null) {
                collectOutputs(res, outputSlots, 0);
                if (!outputSlots.isEmpty()) {
                    break;
                }
            }
        }
        if (DEBUG && !inputs.isEmpty() && REFLECT_LOG_SEEN.add(recipe.getClass())) {
            LOGGER.info("[TREE-INDEX] reflection fallback for {}: inputs={}, outputs={}",
                    recipe.getClass().getName(), inputs.size(), outputSlots.size());
        }
        return new ReflectExtract(inputs, outputSlots);
    }

    /**
     * Вызвать публичный метод без аргументов (getMethods: класс + суперклассы +
     * интерфейсы); если метода нет — прочитать ПУБЛИЧНОЕ поле с тем же именем
     * (у HBM GenericRecipe входы/выходы лежат в полях inputItem/outputItem, а
     * геттеры есть не для всех классов). Только публичные члены: приватные поля
     * чужих модов не трогаем (setAccessible на них может быть запрещён).
     */
    @Nullable
    private static Object invokeNoArg(Object target, String name) {
        try {
            for (java.lang.reflect.Method m : target.getClass().getMethods()) {
                if (m.getParameterCount() == 0 && m.getName().equals(name)
                        && m.getReturnType() != void.class) {
                    m.setAccessible(true);
                    return m.invoke(target);
                }
            }
        } catch (Throwable t) {
            if (DEBUG) {
                LOGGER.warn("[TREE-INDEX] reflective {}.{} failed: {}",
                        target.getClass().getName(), name, t.toString());
            }
        }
        try {
            java.lang.reflect.Field f = target.getClass().getField(name);
            return f.get(target);
        } catch (Throwable ignore) {
            return null;
        }
    }

    /** Собрать входы из результата геттера: Ingredient / ItemStack / вложенные списки. */
    private static void collectIngredients(Object value, List<Slot> out, int depth) {
        if (value == null || depth > 4) {
            return;
        }
        if (value instanceof Ingredient ingredient) {
            addIngredientSlot(ingredient, out);
            return;
        }
        if (value instanceof ItemStack stack) {
            if (!stack.isEmpty()) {
                out.add(new Slot(stack.copy(), List.of(stack.copy()), null));
            }
            return;
        }
        if (value instanceof Object[] arr) {
            for (Object el : arr) {
                collectIngredients(el, out, depth + 1);
            }
            return;
        }
        if (value instanceof Iterable<?> it) {
            for (Object el : it) {
                if (depth >= 2 && el instanceof Iterable) {
                    continue; // вложенные списки глубже двух уровней не разворачиваем
                }
                collectIngredients(el, out, depth + 1);
            }
            return;
        }
        // Рекорды вида HBM CountIngredient: ingredient() -> Ingredient + count() -> int.
        // Количество кладём в count канонического стека слота (группировка детей
        // в expand() умножает на count стека, а не на «1 за слот»).
        Object innerIngredient = invokeNoArg(value, "ingredient");
        if (innerIngredient instanceof Ingredient ingredient) {
            int count = 1;
            Object cnt = invokeNoArg(value, "count");
            if (cnt instanceof Integer i && i > 1) {
                count = Math.min(i, 64);
            }
            addIngredientSlot(ingredient, count, out);
            return;
        }
        // Элементы HBM WeightedList: Weighted.value() -> ItemStack.
        Object weightedValue = invokeNoArg(value, "value");
        if (weightedValue != null && weightedValue != value) {
            collectIngredients(weightedValue, out, depth + 1);
        }
    }

    /** Собрать один входной слот из ванильного Ingredient (тег сохраняется — tagKey). */
    private static void addIngredientSlot(Ingredient ingredient, List<Slot> out) {
        addIngredientSlot(ingredient, 1, out);
    }

    /** То же, но с количеством: count кладётся в каждый стек слота (HBM CountIngredient). */
    private static void addIngredientSlot(Ingredient ingredient, int count, List<Slot> out) {
        ItemStack[] items = ingredient.getItems();
        if (items == null || items.length == 0) {
            return;
        }
        int n = Math.max(1, count);
        List<ItemStack> stacks = new ArrayList<>();
        for (ItemStack s : items) {
            if (s != null && !s.isEmpty()) {
                ItemStack copy = s.copy();
                copy.setCount(n);
                stacks.add(copy);
            }
        }
        if (stacks.isEmpty()) {
            return;
        }
        out.add(new Slot(canonicalOf(stacks), List.copyOf(stacks), tagOf(ingredient)));
    }

    /** Собрать выходы из результата геттера: ItemStack / коллекция ItemStack (multi-output). */
    private static void collectOutputs(Object value, List<List<ItemStack>> out, int depth) {
        if (value == null || depth > 4) {
            return;
        }
        if (value instanceof ItemStack stack) {
            if (!stack.isEmpty()) {
                out.add(List.of(stack.copy()));
            }
            return;
        }
        if (value instanceof Object[] arr) {
            for (Object el : arr) {
                collectOutputs(el, out, depth + 1);
            }
            return;
        }
        if (value instanceof Iterable<?> it) {
            for (Object el : it) {
                collectOutputs(el, out, depth + 1);
            }
            return;
        }
        // Рекорды-выходы (HBM AnvilOutput и подобные): stack()/output()/result() -> ItemStack.
        for (String name : new String[]{"stack", "output", "result", "get"}) {
            Object inner = invokeNoArg(value, name);
            if (inner instanceof ItemStack s && !s.isEmpty()) {
                out.add(List.of(s.copy()));
                return;
            }
        }
        // HBM WeightedList<ItemStack>: unwrap() -> List<Weighted<ItemStack>>, у Weighted — value().
        Object unwrapped = invokeNoArg(value, "unwrap");
        if (unwrapped != null && unwrapped != value) {
            collectOutputs(unwrapped, out, depth + 1);
            return;
        }
        Object weightedValue = invokeNoArg(value, "value");
        if (weightedValue != null && weightedValue != value) {
            collectOutputs(weightedValue, out, depth + 1);
        }
    }

    /** Входы ванильного рецепта: Ingredient.getItems() + TagValue -> tagKey (как раньше). */
    private static List<Slot> vanillaSlots(Recipe<?> recipe) {
        List<Slot> slots = new ArrayList<>();
        List<Ingredient> ingredients = recipe.getIngredients();
        if (ingredients == null) {
            return slots;
        }
        for (Ingredient ingredient : ingredients) {
            if (ingredient == null) {
                continue;
            }
            ItemStack[] items = ingredient.getItems();
            if (items == null || items.length == 0) {
                continue;
            }
            List<ItemStack> stacks = new ArrayList<>();
            for (ItemStack s : items) {
                if (s != null && !s.isEmpty()) {
                    stacks.add(s.copy());
                }
            }
            if (stacks.isEmpty()) {
                continue;
            }
            slots.add(new Slot(canonicalOf(stacks), List.copyOf(stacks), tagOf(ingredient)));
        }
        return slots;
    }

    /** CraftType ванильного рецепта по классу; null — если рецепт не ванильный (=> CUSTOM). */
    @Nullable
    private static CraftType craftTypeOf(@Nullable Recipe<?> recipe) {
        if (recipe instanceof CraftingRecipe) {
            return CraftType.CRAFTING;
        }
        if (recipe instanceof SmeltingRecipe) {
            return CraftType.SMELTING;
        }
        if (recipe instanceof BlastingRecipe) {
            return CraftType.BLASTING;
        }
        if (recipe instanceof SmokingRecipe) {
            return CraftType.SMOKING;
        }
        if (recipe instanceof CampfireCookingRecipe) {
            return CraftType.CAMPFIRE;
        }
        return null;
    }

    /** Первый катализатор типа рецепта — иконка узла для кастомных категорий (Create/HBM). */
    @Nullable
    private ItemStack catalystOf(RecipeType<?> type) {
        try {
            // IRecipeManager.createRecipeCatalystLookup(RecipeType<?>) — JAR;
            // IRecipeCatalystLookup.includeHidden().getItemStack() -> Stream<ItemStack> (since 11.1.1).
            return recipeManager.createRecipeCatalystLookup(type).includeHidden()
                    .getItemStack()
                    .filter(s -> s != null && !s.isEmpty())
                    .findFirst()
                    .orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Nullable
    private static ResourceLocation registryIdOf(IRecipeCategory category, Object recipe) {
        try {
            // IRecipeCategory.getSourceRecipeIds(T) — since 19.64.0; getRegistryName(T) — since 9.3.0.
            List<ResourceLocation> ids = category.getSourceRecipeIds(recipe);
            if (ids != null && !ids.isEmpty()) {
                return ids.get(0);
            }
            return category.getRegistryName(recipe);
        } catch (Throwable ignore) {
            // Некоторые категории бросают на синтетических рецептах — id не критичен.
            return null;
        }
    }

    /**
     * Тег ингредиента, если он задан через тег: Ingredient.Value[] содержит
     * Ingredient.TagValue (record с методом tag(), возвращающим TagKey<Item>) —
     * структура подтверждена по merged-jar NeoForge 21.1.238. Иначе null.
     */
    @Nullable
    private static TagKey<Item> tagOf(Ingredient ingredient) {
        try {
            for (Ingredient.Value v : ingredient.getValues()) {
                if (v instanceof Ingredient.TagValue tagValue) {
                    return tagValue.tag();
                }
            }
        } catch (Throwable ignore) {
            // Модовые Ingredient.Value без TagValue — не тег.
        }
        return null;
    }

    /**
     * Канонический стек для слота с несколькими вариантами (тег): первый стек из
     * namespace minecraft, иначе первый непустой. Остальные варианты живут в alternatives.
     */
    private static ItemStack canonicalOf(List<ItemStack> stacks) {
        ItemStack firstNonVanilla = null;
        for (ItemStack s : stacks) {
            if (s.isEmpty()) {
                continue;
            }
            if (BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("minecraft")) {
                return s;
            }
            if (firstNonVanilla == null) {
                firstNonVanilla = s;
            }
        }
        return firstNonVanilla != null ? firstNonVanilla : stacks.get(0);
    }

    // ---------- рекурсивное построение дерева ----------

    /**
     * Узел = один шаг рецепта: выход + required; входы рецепта — дочерние узлы
     * следующего уровня. Лист (нет рецепта) добавляется в Totals один раз,
     * с множителем по всей цепочке.
     *
     * Циклы (ТЗ, пункт 4) — ДВА точечных детектора, оба только по текущей ветке:
     *  1) recipePath — множество recipeKey ветки: тот же рецепт на ветке — цикл
     *     (ловит X -> X и повторы конкретного рецепта);
     *  2) itemPath — множество IngKey предков (включая сам узел): если ХОТЯ БЫ один
     *     вход кандидата — предок или сам узел, то кандидат замыкает петлю
     *     (A требует X, X требует A). Без него машины HBM с «переработкой»
     *     (shredder/centrifuge/arc furnace: вагон -> порошок -> кучка -> порошок -> ...)
     *     давали бесконечные цепочки до MAX_DEPTH/MAX_NODES (1200 узлов).
     * Кандидат, цикличный по ЛЮБОМУ из двух, ПРОПУСКАЕТСЯ; «Циклическим крафтом»
     * узел помечается лишь если ВСЕ кандидаты цикличны (плавка руды для слитка —
     * валидный рецепт, даже когда слиток↔блок железа образует петлю).
     * Проверка O(1), без обходов графа.
     */
    private CraftNode expand(IngKey key, long required, Slot slot, Set<String> recipePath,
                             Set<IngKey> itemPath,
                             int depth, Totals totals,
                             Map<IngKey, Integer> recipeOverrides, Map<IngKey, Integer> stackOverrides,
                             Set<IngKey> rawMarks, CraftNode parent, int[] nodeBudget) {
        CraftNode node = new CraftNode(key, displayStackFor(key));
        node.required = required;
        node.parent = parent;
        node.depth = depth;

        // Вариант ПРЕДМЕТА (тег): показываем один канонический стак, остальные —
        // в node.alternatives; выбранный ПКМ-циклированием меняет и фактический ключ
        // узла (дерево пересобирается под выбранный предмет).
        if (slot != null && slot.alternatives() != null && !slot.alternatives().isEmpty()) {
            node.alternatives = slot.alternatives();
            node.tagKey = slot.tagKey();
            int sel = clamp(stackOverrides.getOrDefault(key, 0), node.alternatives.size());
            ItemStack chosenStack = node.alternatives.get(sel);
            if (chosenStack != null && !chosenStack.isEmpty()) {
                node.display = chosenStack.copy();
                IngKey selKey = IngKey.of(chosenStack);
                if (!selKey.equals(node.key)) {
                    node.key = selKey;
                }
            }
            // Тег: если для выбранного варианта рецепта нет, ищем рецепт по ЛЮБОМУ
            // другому элементу тега.
            if (node.tagKey != null && index.get(node.key) == null) {
                for (ItemStack alt : node.alternatives) {
                    if (alt == null || alt.isEmpty()) {
                        continue;
                    }
                    IngKey altKey = IngKey.of(alt);
                    if (altKey.equals(node.key) || index.get(altKey) == null) {
                        continue;
                    }
                    node.key = altKey;
                    node.display = alt.copy();
                    break;
                }
            }
        }

        // «Основной» (сырьевой) узел: предмет помечен пользователем (Shift+ПКМ) —
        // рецепт НЕ ищется, дети НЕ создаются; узел — базовый материал (лист), его
        // количество попадает в Totals как есть. Работает на любом уровне: если
        // помечен промежуточный предмет (например, «Дубовые доски»), в «Итого к
        // добыче» попадут сами доски, а не брёвна. Проверяем И исходный ключ, И
        // ключ после разрешения варианта тега/предмета.
        if (rawMarks != null && !rawMarks.isEmpty()
                && (rawMarks.contains(key) || rawMarks.contains(node.key))) {
            node.isRaw = true;
            addBaseNode(node, totals, required);
            return node;
        }

        // a) Лимит глубины (ТЗ, пункт 4a) -> базовый материал (НЕ цикл).
        if (depth >= MAX_DEPTH) {
            addBaseNode(node, totals, required);
            return node;
        }

        // c) Рецепта нет -> «Базовый материал»/«Нет рецепта» (НЕ цикл).
        List<Candidate> alts = index.get(node.key);
        if (alts == null || alts.isEmpty()) {
            addBaseNode(node, totals, required);
            return node;
        }

        // ВАЖНО: здесь БОЛЬШЕ нет проверки «предмет уже в path ветки» — она давала
        // ложный «Циклический крафт» (слиток -> блок железа -> слиток: у слитка
        // есть нецикличный кандидат «плавка руды», но узел убивался целиком).
        // Циклы ловятся ТОЧЕЧНО ниже — по recipeKey конкретного кандидата.
        // Завершение рекурсии гарантируют: (1) recipeKey в path не повторяются на
        // ветке, (2) MAX_DEPTH, (3) бюджет узлов MAX_NODES.

        // Приоритет (JEI Plus Plus «preferredRecipe»): ванильные крафт/плавка прежде
        // кастомных категорий; порядок стабилен, альтернативы сохраняются для ПКМ.
        List<Candidate> ordered = prioritize(alts);
        node.recipeAlternatives = ordered;

        int start = recipeOverrides.containsKey(node.key)
                ? clamp(recipeOverrides.get(node.key), ordered.size()) : 0;
        Candidate chosen = null;
        int chosenIdx = -1;
        for (int i = 0; i < ordered.size(); i++) {
            int idx = (start + i) % ordered.size();
            Candidate c = ordered.get(idx);
            // e) Кандидат циклический: либо этот рецепт уже на ветке (recipeKey),
            // либо его вход — предмет-предок/сам узел (замкнутая петля) — берём
            // следующий вариант (остальные альтернативы сохраняются для ПКМ).
            if (!recipePath.contains(c.recipeKey()) && !closesItemLoop(c, node.key, itemPath)) {
                chosen = c;
                chosenIdx = idx;
                break;
            }
        }
        if (chosen == null) {
            // Все варианты рецепта циклические -> «Циклический крафт» у этого узла.
            node.cycle = true;
            addBaseNode(node, totals, required);
            return node;
        }
        node.chosen = chosen;
        node.chosenIndex = chosenIdx;
        node.craftType = chosen.type();
        node.customIcon = chosen.catalystIcon();
        // Поля RecipeRef на узле (ТЗ, пункт 3) — для Shift+ЛКМ и отладки.
        node.category = chosen.ref().category();
        node.recipe = chosen.ref().recipe();
        node.recipeId = chosen.ref().id();
        node.outputs = List.copyOf(chosen.outputs());

        // Выход, соответствующий этому узлу (multi-output: берём именно свой стек
        // и его количество — например, один из двух выходов Mechanical Crafting).
        ItemStack matched = matchOutput(chosen.outputs(), node.key);
        if (matched == null || matched.isEmpty()) {
            matched = chosen.output();
        }
        node.outputStack = matched;

        long outAmt = Math.max(1, matched.getCount());
        long crafts = (required + outAmt - 1) / outAmt;
        node.crafts = crafts;
        node.leftover = crafts * outAmt - required;
        if (node.leftover > 0) {
            totals.addSurplus(node.key.id(), node.leftover);
        }

        // f) Ключи в path ДО построения детей; после построения — снимаются
        // (ветка закрыта, ключ снова доступен для других ветвей).
        recipePath.add(chosen.recipeKey());
        itemPath.add(node.key);
        // Дочерние узлы: входы выбранного рецепта, сгруппированные по каноническому
        // предмету (несколько одинаковых слотов = один узел с суммарным количеством).
        Map<IngKey, Slot> firstSlot = new LinkedHashMap<>();
        Map<IngKey, Integer> slotCount = new LinkedHashMap<>();
        for (Slot s : chosen.inputs()) {
            IngKey ik = IngKey.of(s.canonical());
            firstSlot.putIfAbsent(ik, s);
            // Количество берём из стека слота: у ванильных ингредиентов это 1,
            // у HBM CountIngredient (и поставщика JEI) count лежит в самом стеке.
            slotCount.merge(ik, Math.max(1, s.canonical().getCount()), Integer::sum);
        }
        List<CraftNode> children = new ArrayList<>();
        for (Map.Entry<IngKey, Slot> e : firstSlot.entrySet()) {
            if (nodeBudget[0] <= 0) {
                break; // бюджет узлов исчерпан (страховка от патологических графов)
            }
            nodeBudget[0]--;
            long need = (long) slotCount.get(e.getKey()) * crafts;
            children.add(expand(e.getKey(), need, e.getValue(), recipePath, itemPath,
                    depth + 1, totals, recipeOverrides, stackOverrides, rawMarks, node, nodeBudget));
        }
        recipePath.remove(chosen.recipeKey());
        itemPath.remove(node.key);
        node.children = List.copyOf(children);
        return node;
    }

    /**
     * Индекс кандидата для предмета {@code key}, соответствующего рецепту, из которого
     * ОТКРЫТО дерево (категория JEI + объект рецепта из IRecipeLayoutDrawable — то, что
     * игрок видел на экране JEI, когда нажал кнопку дерева).
     *
     * Возвращается индекс в ТОМ ЖЕ порядке, что и {@code node.recipeAlternatives}
     * (после prioritize), чтобы его можно было положить в recipeOverrides[node.key] и
     * корень дерева показал ИМЕННО выбранный рецепт, а не первый по приоритету.
     * Сопоставление: (1) тот же объект рецепта (identity/equals); (2) тот же id
     * рецепта (+ uid типа категории, если категория дала id). Иначе null — берётся
     * вариант по умолчанию.
     */
    @Nullable
    public Integer indexOfCandidate(IngKey key, @Nullable IRecipeCategory<?> category,
                                    @Nullable Object recipe) {
        ensureIndexed();
        if (recipe == null) {
            return null;
        }
        List<Candidate> alts = index.get(key);
        if (alts == null || alts.isEmpty()) {
            return null;
        }
        List<Candidate> ordered = prioritize(alts);
        // 1) Точный объект рецепта (для HBM/Create это тот же экземпляр строки, что в JEI).
        for (int i = 0; i < ordered.size(); i++) {
            Object r = ordered.get(i).ref().recipe();
            if (r == recipe || (r != null && r.equals(recipe))) {
                return i;
            }
        }
        // 2) По registry-id рецепта и типу категории (если объекты почему-то разные).
        String wantType = null;
        ResourceLocation wantId = null;
        try {
            RecipeType<?> t = category == null ? null : category.getRecipeType();
            ResourceLocation uid = t == null ? null : t.getUid();
            wantType = uid == null ? null : uid.toString();
            if (category != null) {
                wantId = registryIdOf(category, recipe);
            }
        } catch (Throwable ignore) {
            // нет категории/id — останется только сопоставление по объекту
        }
        if (wantId != null) {
            for (int i = 0; i < ordered.size(); i++) {
                Candidate c = ordered.get(i);
                if (!wantId.equals(c.ref().id())) {
                    continue;
                }
                if (wantType != null) {
                    ResourceLocation uid = c.ref().type() == null ? null : c.ref().type().getUid();
                    if (uid != null && !wantType.equals(uid.toString())) {
                        continue;
                    }
                }
                return i;
            }
        }
        return null;
    }

    /**
     * Стабильный раздел: ванильные типы прежде CUSTOM; внутри ванильных —
     * «сырьевые» переплавки (SMELTING/BLASTING/SMOKING/CAMPFIRE) прежде CRAFTING:
     * для «Железного слитка» так первым выбирается плавка руды, а не крафт
     * «блок железа -> слиток» (который затем вёл бы ветку к ложному циклу).
     * Порядок внутри рангов сохраняется (стабильность для ПКМ-циклирования).
     */
    private static List<Candidate> prioritize(List<Candidate> alts) {
        if (alts.size() < 2) {
            return alts;
        }
        List<Candidate> smeltingFirst = new ArrayList<>(alts.size());
        List<Candidate> crafting = null;
        List<Candidate> custom = null;
        for (Candidate c : alts) {
            switch (c.type()) {
                case CUSTOM -> {
                    if (custom == null) {
                        custom = new ArrayList<>();
                    }
                    custom.add(c);
                }
                case CRAFTING -> {
                    if (crafting == null) {
                        crafting = new ArrayList<>();
                    }
                    crafting.add(c);
                }
                default -> smeltingFirst.add(c);
            }
        }
        if (crafting != null) {
            smeltingFirst.addAll(crafting);
        }
        if (custom != null) {
            smeltingFirst.addAll(custom);
        }
        // Внутри одного ранга — ванильные рецепты (namespace minecraft) прежде
        // модовых: иначе для «Ведра» первой оказывалась hbm:bucket_from_steel,
        // а не ванильный minecraft:bucket (оба — CRAFTING). Порядок остальных
        // сохраняется (стабильно, для ПКМ-циклирования).
        List<Candidate> vanillaFirst = new ArrayList<>(smeltingFirst.size());
        for (Candidate c : smeltingFirst) {
            if (isVanillaRecipe(c)) {
                vanillaFirst.add(c);
            }
        }
        for (Candidate c : smeltingFirst) {
            if (!isVanillaRecipe(c)) {
                vanillaFirst.add(c);
            }
        }
        return vanillaFirst;
    }

    /** True, если id рецепта — в namespace minecraft (ванильный рецепт). */
    private static boolean isVanillaRecipe(Candidate c) {
        return c.sourceId() != null && c.sourceId().startsWith("minecraft:");
    }

    /**
     * Замыкает ли кандидат петлю по предметам: хотя бы один его вход — сам узел
     * или один из предков по ветке. Предок A значит «A крафтится через ... X»
     * (цепочка вниз от корня), поэтому вход A у рецепта X даёт цикл A -> ... -> X -> A.
     */
    private static boolean closesItemLoop(Candidate c, IngKey nodeKey, Set<IngKey> itemPath) {
        for (Slot s : c.inputs()) {
            IngKey ik = IngKey.of(s.canonical());
            if (ik.equals(nodeKey) || itemPath.contains(ik)) {
                return true;
            }
        }
        return false;
    }

    /** Выход кандидата, совпадающий с ключом узла (для multi-output рецептов). */
    @Nullable
    private static ItemStack matchOutput(List<ItemStack> outputs, IngKey key) {
        for (ItemStack o : outputs) {
            if (o != null && !o.isEmpty() && IngKey.of(o).equals(key)) {
                return o;
            }
        }
        return null;
    }

    private static int clamp(int value, int size) {
        return Math.max(0, Math.min(value, size - 1));
    }

    /**
     * Динамический пересчёт Totals/Surplus по текущим отметкам «Сделано» (node.done).
     * Узел с done == true пропускается ЦЕЛИКОМ: сам предмет и всё его поддерево
     * не попадают ни в «Итого к добыче», ни в «Излишки».
     */
    public static void recalculateTotals(CraftNode root, Totals totals) {
        totals.clear();
        recalcNode(root, totals);
    }

    private static void recalcNode(CraftNode node, Totals totals) {
        if (node == null || node.done) {
            return;
        }
        // «Основной» (сырьевой) узел — базовый материал: количество в Totals как есть,
        // поддерево (у raw-узлов его нет) не обходится. Галочка done имеет приоритет
        // (проверена выше): выполненный узел исключается ЦЕЛИКОМ.
        if (node.isRaw || node.isLeaf()) {
            addBaseNode(node, totals, node.required);
            return;
        }
        if (node.leftover > 0) {
            totals.addSurplus(node.key.id(), node.leftover);
        }
        for (CraftNode c : node.children) {
            recalcNode(c, totals);
        }
    }

    private static void addBaseNode(CraftNode node, Totals totals, long required) {
        if (node.tagKey != null) {
            ResourceLocation tagId = node.tagKey.location();
            totals.addBase(tagId, required, node.display.copy(),
                    node.display.getHoverName());
            return;
        }
        totals.addBase(node.key.id(), required);
    }

    // ---------- отладка в консоль ----------

    /** Печатает дерево и Total Cost в лог (проверка Бочки / Железной руды и т.п.). */
    public static void dumpTree(CraftNode root, Totals totals, ItemStack target) {
        if (!DEBUG) {
            return;
        }
        LOGGER.info("[TREE] ===== Дерево крафта: {} =====", target.getHoverName().getString());
        dumpNode(root, "");
        LOGGER.info("[TREE] ----- Итого к добыче (только листья, агрегация по Item) -----");
        if (totals.base.isEmpty()) {
            LOGGER.info("[TREE] TOTAL: (пусто)");
        }
        for (Map.Entry<ResourceLocation, Long> e : totals.base.entrySet()) {
            LOGGER.info("[TREE] TOTAL: {} x{}", e.getKey(), e.getValue());
        }
        if (!totals.surplus.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            totals.surplus.forEach((k, v) -> sb.append(k).append(" x").append(v).append("  "));
            LOGGER.info("[TREE] Излишки: {}", sb.toString().trim());
        }
        LOGGER.info("[TREE] ===== конец =====");
    }

    private static void dumpNode(CraftNode node, String indent) {
        StringBuilder line = new StringBuilder(indent)
                .append(node.display.getHoverName().getString())
                .append(" x").append(node.required);
        if (node.isCycle()) {
            line.append(" [ЦИКЛ -> базовый материал, добыть]");
        } else if (node.isLeaf()) {
            line.append(" [базовый материал]");
        } else {
            ResourceLocation typeUid = node.chosen != null && node.chosen.ref().type() != null
                    ? node.chosen.ref().type().getUid() : null;
            line.append(" (").append(typeUid != null ? typeUid : node.craftType)
                    .append(" ").append(node.chosen.sourceId())
                    .append(", скрафтить раз: ").append(node.crafts).append(")");
            if (node.alternatives.size() > 1) {
                line.append(" [вариантов предмета: ").append(node.alternatives.size()).append("]");
            }
            if (node.recipeAlternatives.size() > 1) {
                line.append(" [вариантов рецепта: ").append(node.recipeAlternatives.size()).append("]");
            }
        }
        LOGGER.info("[TREE] {}", line);
        for (CraftNode c : node.children) {
            dumpNode(c, indent + "  ");
        }
    }

    // ---------- утилиты ----------

    /** Represent-стек для отрисовки узла по ключу (без NBT — только id). */
    private static ItemStack displayStackFor(IngKey key) {
        Item item = BuiltInRegistries.ITEM.get(key.id());
        if (item == Items.AIR) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(item, 1);
    }
}
