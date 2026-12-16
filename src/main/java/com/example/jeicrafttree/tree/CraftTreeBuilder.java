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
 * Защита от циклов: Set ключей на текущем пути + leadsToPathCycle + лимит глубины.
 */
public class CraftTreeBuilder {

    public static final Logger LOGGER = LogManager.getLogger("jeicrafttree");

    /** Отладочный дамп дерева/индекса в лог: -Djeicrafttree.debug=true. В релизе — тишина. */
    public static final boolean DEBUG = Boolean.getBoolean("jeicrafttree.debug");

    private static final int MAX_DEPTH = 48;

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
     * Кандидат рецепта для выхода (ТЗ, пункт 1): тип, unified-ссылка RecipeRef
     * (категория + объект рецепта + RecipeType + id), входы, ВСЕ выходы,
     * канонический выход, заголовок категории, sourceId и иконка-катализатор
     * для кастомных категорий.
     */
    public record Candidate(
            CraftType type,
            RecipeRef ref,
            List<Slot> inputs,
            List<ItemStack> outputs,
            ItemStack output,
            Component title,
            String sourceId,
            @Nullable ItemStack catalystIcon) {}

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
     */
    public CraftNode build(ItemStack target, Totals totals,
                           Map<IngKey, Integer> recipeOverrides, Map<IngKey, Integer> stackOverrides) {
        ensureIndexed();
        totals.clear();
        IngKey rootKey = IngKey.of(target);
        Slot rootSlot = new Slot(target.copy(), List.of(target.copy()), null);
        return expand(rootKey, Math.max(1, target.getCount()), rootSlot,
                new HashSet<>(), 0, totals, recipeOverrides, stackOverrides, null);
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
        // ---- 1. Выходы: IIngredientSupplier.getIngredients(OUTPUT) (ТЗ, пункт 1) ----
        // getRecipeIngredients(IRecipeCategory<T>, T) — since 19.9.0; внутри вызывает
        // category.setRecipe(builder, recipe, FocusGroup.EMPTY) — работает для ЛЮБОЙ категории.
        IIngredientSupplier supplier = null;
        try {
            supplier = recipeManager.getRecipeIngredients(category, recipeObj);
        } catch (Throwable t) {
            // Поставщик не нужен, если рецепт ванильный (output возьмём из Recipe).
            if (!(recipeObj instanceof RecipeHolder)) {
                return false;
            }
        }

        List<ItemStack> outputs = supplierOutputs(supplier);
        Recipe<?> vanilla = null;
        if (recipeObj instanceof RecipeHolder<?> holder) {
            vanilla = holder.value();
        } else if (recipeObj instanceof Recipe<?> r) {
            vanilla = r;
        }
        if (outputs.isEmpty() && vanilla != null) {
            try {
                ItemStack result = vanilla.getResultItem(RegistryAccess.EMPTY);
                if (result != null && !result.isEmpty()) {
                    outputs = List.of(result.copy());
                }
            } catch (Throwable ignore) {
                // Результат ванильного рецепта без провайдера реестра — не индексируем.
            }
        }
        // Рецепт/категория без OUTPUT-стекa не может быть целью дерева — исключаем
        // (покрывает и «только CATALYST»-категории, ТЗ пункт 4).
        if (outputs.isEmpty()) {
            return false;
        }

        // ---- 2. Входы ----
        List<Slot> inputs;
        if (vanilla != null) {
            // Ванильный путь: recipe.getIngredients() сохраняет TagValue -> tagKey
            // (нужно Totals для агрегации по тегу руды; поставщик тегов не несёт).
            inputs = vanillaSlots(vanilla);
        } else {
            inputs = supplierInputs(supplier);
        }

        // ---- 3. Тип рецепта и иконка ----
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

        // ---- 4. RecipeRef + индексация по КАЖДОМУ выходу ----
        ResourceLocation registryId = registryIdOf(category, recipeObj);
        RecipeRef ref = new RecipeRef(category, recipeObj, type, registryId);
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
            Candidate candidate = new Candidate(craftType, ref, inputs, outputs,
                    out.copy(), title, sourceId, catalystIcon);
            index.computeIfAbsent(IngKey.of(out), k -> new ArrayList<>()).add(candidate);
        }
        indexedCounts.merge(label, 1, Integer::sum);
        return true;
    }

    /** OUTPUT-стеки поставщика JEI (пустые/не-ItemStack отбрасываются). */
    private static List<ItemStack> supplierOutputs(@Nullable IIngredientSupplier supplier) {
        List<ItemStack> result = new ArrayList<>();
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
            ItemStack stack = ingredient == null ? null : ingredient.getItemStack().orElse(null);
            if (stack != null && !stack.isEmpty()) {
                result.add(stack.copy());
            }
        }
        return result;
    }

    /** INPUT-стеки поставщика JEI (кастомные категории: Create, HBM). CATALYST — другая роль, отсечён. */
    private static List<Slot> supplierInputs(@Nullable IIngredientSupplier supplier) {
        List<Slot> slots = new ArrayList<>();
        if (supplier == null) {
            return slots;
        }
        List<ITypedIngredient<?>> typed;
        try {
            typed = supplier.getIngredients(RecipeIngredientRole.INPUT);
        } catch (Throwable t) {
            return slots;
        }
        for (ITypedIngredient<?> ingredient : typed) {
            ItemStack stack = ingredient == null ? null : ingredient.getItemStack().orElse(null);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            slots.add(new Slot(stack.copy(), List.of(stack.copy()), null));
        }
        return slots;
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
     */
    private CraftNode expand(IngKey key, long required, Slot slot, Set<IngKey> path, int depth,
                             Totals totals, Map<IngKey, Integer> recipeOverrides,
                             Map<IngKey, Integer> stackOverrides, CraftNode parent) {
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

        if (depth >= MAX_DEPTH) {
            node.cycle = true;
            addBaseNode(node, totals, required);
            return node;
        }

        List<Candidate> alts = index.get(node.key);
        if (alts == null || alts.isEmpty() || path.contains(node.key)) {
            // ЛИСТ: рецепта нет, либо ключ уже посещён на текущей ветке (цикл).
            node.cycle = path.contains(node.key);
            addBaseNode(node, totals, required);
            return node;
        }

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
            if (!leadsToPathCycle(ordered.get(idx), path, node.key)) {
                chosen = ordered.get(idx);
                chosenIdx = idx;
                break;
            }
        }
        if (chosen == null) {
            // Все варианты рецепта циклические -> предмет помечаем как базовый материал.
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

        // Дочерние узлы: входы выбранного рецепта, сгруппированные по каноническому
        // предмету (несколько одинаковых слотов = один узел с суммарным количеством).
        path.add(node.key);
        Map<IngKey, Slot> firstSlot = new LinkedHashMap<>();
        Map<IngKey, Integer> slotCount = new LinkedHashMap<>();
        for (Slot s : chosen.inputs()) {
            IngKey ik = IngKey.of(s.canonical());
            firstSlot.putIfAbsent(ik, s);
            slotCount.merge(ik, 1, Integer::sum);
        }
        List<CraftNode> children = new ArrayList<>();
        for (Map.Entry<IngKey, Slot> e : firstSlot.entrySet()) {
            long need = (long) slotCount.get(e.getKey()) * crafts;
            children.add(expand(e.getKey(), need, e.getValue(), path, depth + 1, totals,
                    recipeOverrides, stackOverrides, node));
        }
        path.remove(node.key);
        node.children = List.copyOf(children);
        return node;
    }

    /** Стабильный раздел: ванильные типы (CRAFTING/SMELTING/...) прежде CUSTOM. */
    private static List<Candidate> prioritize(List<Candidate> alts) {
        if (alts.size() < 2) {
            return alts;
        }
        List<Candidate> vanillaFirst = new ArrayList<>(alts.size());
        List<Candidate> custom = null;
        for (Candidate c : alts) {
            if (c.type() == CraftType.CUSTOM) {
                if (custom == null) {
                    custom = new ArrayList<>();
                }
                custom.add(c);
            } else {
                vanillaFirst.add(c);
            }
        }
        if (custom != null) {
            vanillaFirst.addAll(custom);
        }
        return vanillaFirst;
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
        if (node.isLeaf()) {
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

    /**
     * Ведёт ли рецепт своим выходом или входами к предмету, уже посещённому на текущем
     * пути? Обход графа от входов кандидата с visited-сетом; при достижении любого
     * члена path кандидат циклический и исключается (берётся следующий вариант).
     */
    private boolean leadsToPathCycle(Candidate candidate, Set<IngKey> path, IngKey self) {
        if (path.contains(IngKey.of(candidate.output()))) {
            return true;
        }
        Set<IngKey> blocked = new HashSet<>(path);
        blocked.add(self);
        Set<IngKey> visited = new HashSet<>();
        List<IngKey> frontier = new ArrayList<>();
        for (Slot s : candidate.inputs()) {
            frontier.add(IngKey.of(s.canonical()));
        }
        while (!frontier.isEmpty()) {
            IngKey k = frontier.remove(frontier.size() - 1);
            if (blocked.contains(k)) {
                return true;
            }
            if (!visited.add(k)) {
                continue;
            }
            List<Candidate> producing = index.get(k);
            if (producing == null) {
                continue;
            }
            for (Candidate r : producing) {
                for (Slot s : r.inputs()) {
                    frontier.add(IngKey.of(s.canonical()));
                }
            }
            if (visited.size() > 512) {
                return true; // страховка от гигантских графов модов
            }
        }
        return false;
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
