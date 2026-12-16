package com.example.jeicrafttree.tree;

import mezz.jei.api.recipe.IRecipeCategoriesLookup;
import mezz.jei.api.recipe.IRecipeLookup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Рекурсивный построитель дерева крафта поверх публичного JEI-рантайма.
 *
 * Источники рецептов (подтверждено по JAR/исходникам jei-1.21.1-neoforge-19.64.0.455):
 *  - IJeiRuntime.getRecipeManager();
 *  - IRecipeManager.createRecipeCategoryLookup() -> IRecipeCategoriesLookup.get();
 *  - IRecipeManager.createRecipeLookup(RecipeType) -> IRecipeLookup.get();
 *  - IRecipeCategory.getRecipeType().getUid() — id типа рецепта (RecipeType.getUid());
 *  - IRecipeCategory.getSourceRecipeIds(T) — id рецепта в реестре.
 *
 * ТЗ, пункт 1: индексируются ТОЛЬКО ванильные типы рецептов
 * minecraft:crafting / smelting / blasting / smoking / campfire_cooking.
 * Категория топлива JEI (RecipeTypes.FUELING = "minecraft:fuel", FurnaceFuelCategory)
 * отсекается фильтром по uid. У рецептов плавки (AbstractCookingRecipe) берётся
 * единственный вход-ингредиент из vanilla Recipe.getIngredients() — топливо в рецепте
 * не хранится и не учитывается.
 *
 * ТЗ, пункт 2: входы одного слота vanilla Recipe (Ingredient.getItems()) могут
 * содержать несколько стеков (тег). Выбирается ОДИН канонический стек (предпочтительно
 * namespace minecraft), полный список хранится в Slot.alternatives -> CraftNode.alternatives.
 *
 * ТЗ, пункт 3: expand() рекурсивно строит уровни; в Totals попадают только листья.
 * Защита от циклов: Set ключей на текущем пути + лимит глубины.
 */
public class CraftTreeBuilder {

    public static final Logger LOGGER = LogManager.getLogger("jeicrafttree");

    /** Отладочный дамп дерева/индекса в лог: -Djeicrafttree.debug=true. В релизе — тишина. */
    public static final boolean DEBUG = Boolean.getBoolean("jeicrafttree.debug");

    private static final int MAX_DEPTH = 48;

    /** Тип рецепта: определяет иконку узла (сетка крафта / печь / коптильня / костёр). */
    public enum CraftType { CRAFTING, SMELTING, BLASTING, SMOKING, CAMPFIRE }

    /** Разрешённые uid типов рецептов (ТЗ, пункт 1). Топливо и модовые категории исключены. */
    private static final Set<ResourceLocation> ALLOWED_TYPE_UIDS = Set.of(
            ResourceLocation.fromNamespaceAndPath("minecraft", "crafting"),
            ResourceLocation.fromNamespaceAndPath("minecraft", "smelting"),
            ResourceLocation.fromNamespaceAndPath("minecraft", "blasting"),
            ResourceLocation.fromNamespaceAndPath("minecraft", "smoking"),
            ResourceLocation.fromNamespaceAndPath("minecraft", "campfire_cooking"));

    /**
     * Один входной слот рецепта: канонический стек + ВСЕ альтернативы (тег, развёрнутый
     * в List&lt;ItemStack&gt;) + тег, если ингредиент задан через тег (иначе null).
     * Аналог «getItemStacks()» из EMI — здесь Ingredient.getItems().
     */
    public record Slot(ItemStack canonical, List<ItemStack> alternatives,
                       @Nullable net.minecraft.tags.TagKey<net.minecraft.world.item.Item> tagKey) {}

    /**
     * Кандидат рецепта для выхода: тип, категория и рецепт JEI, holder (RecipeHolder —
     * им JEI оперирует в IRecipesGui.showRecipes), входы, выход.
     */
    public record Candidate(
            CraftType type,
            IRecipeCategory<?> category,
            Recipe<?> recipe,
            RecipeHolder<?> holder,
            List<Slot> inputs,
            ItemStack output,
            Component title,
            String sourceId) {}

    private final IRecipeManager recipeManager;
    /** индекс: предмет-выход -> все рецепты-кандидаты (строится один раз). */
    private final Map<IngKey, List<Candidate>> index = new HashMap<>();
    private boolean indexed = false;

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

    // ---------- индексация рецептов ----------

    private void ensureIndexed() {
        if (indexed) {
            return;
        }
        indexed = true;
        Map<String, Integer> indexedCounts = new TreeMap<>();
        int skippedCategories = 0;
        boolean skippedFuel = false;

        // IRecipeManager.createRecipeCategoryLookup() — подтверждено в JAR.
        IRecipeCategoriesLookup categories = recipeManager.createRecipeCategoryLookup();
        for (IRecipeCategory<?> category : categories.get().toList()) {
            IRecipeCategory raw = (IRecipeCategory) category;
            // RecipeType.getUid() — публичный API JEI; для ванильных типов равен uid
            // ванильного RecipeType (minecraft:crafting, minecraft:smelting, ...).
            // Всё остальное (в т.ч. JEI-топливо minecraft:fuel) пропускается.
            ResourceLocation uid = raw.getRecipeType().getUid();
            if (!ALLOWED_TYPE_UIDS.contains(uid)) {
                skippedCategories++;
                if (uid.getPath().contains("fuel")) {
                    skippedFuel = true;
                }
                continue;
            }
            // IRecipeManager.createRecipeLookup(RecipeType) — подтверждено в JAR.
            // Для ванильных категорий элементы — RecipeHolder<R>.
            IRecipeLookup lookup = recipeManager.createRecipeLookup(raw.getRecipeType());
            for (Object recipe : lookup.get().toList()) {
                indexRecipe(raw, recipe, indexedCounts);
            }
        }
        if (DEBUG) {
            LOGGER.info("[TREE-INDEX] recipes indexed per type: {}; skipped other categories: {}"
                    + " (включая топливо: {})",
                    indexedCounts, skippedCategories, skippedFuel);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void indexRecipe(IRecipeCategory<?> category, Object recipeObj,
                             Map<String, Integer> indexedCounts) {
        if (!(recipeObj instanceof RecipeHolder<?> holder)) {
            return;
        }
        Recipe<?> recipe = holder.value();
        CraftType type;
        if (recipe instanceof CraftingRecipe) {
            type = CraftType.CRAFTING;
        } else if (recipe instanceof SmeltingRecipe) {
            type = CraftType.SMELTING;
        } else if (recipe instanceof BlastingRecipe) {
            type = CraftType.BLASTING;
        } else if (recipe instanceof SmokingRecipe) {
            type = CraftType.SMOKING;
        } else if (recipe instanceof CampfireCookingRecipe) {
            type = CraftType.CAMPFIRE;
        } else {
            return; // не ванильный рецепт допустимого типа — пропускаем
        }

        ItemStack output;
        try {
            output = recipe.getResultItem(RegistryAccess.EMPTY);
        } catch (Throwable t) {
            return;
        }
        if (output == null || output.isEmpty()) {
            return;
        }

        // Входы берём из самого рецепта (Recipe.getIngredients()), а не из JEI-поставщика:
        // только так видна структура слотов и список альтернатив тега (Ingredient.getItems()).
        // У AbstractCookingRecipe (плавка) список входов = РОВНО один вход-материал:
        // топливо в Recipe не входит, а JEI-категория топлива отсечена фильтром uid выше.
        List<Slot> slots = new ArrayList<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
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

        String sourceId = sourceIdOf(category, recipeObj);
        Component title;
        try {
            title = category.getTitle();
        } catch (Throwable t) {
            title = Component.literal(uidLabel(type));
        }

        Candidate candidate = new Candidate(type, category, recipe, holder, slots, output.copy(), title, sourceId);
        index.computeIfAbsent(IngKey.of(output), k -> new ArrayList<>()).add(candidate);
        indexedCounts.merge(uidLabel(type), 1, Integer::sum);
    }

    private static String uidLabel(CraftType type) {
        return switch (type) {
            case CRAFTING -> "minecraft:crafting";
            case SMELTING -> "minecraft:smelting";
            case BLASTING -> "minecraft:blasting";
            case SMOKING -> "minecraft:smoking";
            case CAMPFIRE -> "minecraft:campfire_cooking";
        };
    }

    /**
     * Тег ингредиента, если он задан через тег: Ingredient.Value[] содержит
     * Ingredient.TagValue (record с методом tag(), возвращающим TagKey<Item>) —
     * структура подтверждена по merged-jar NeoForge 21.1.238. Иначе null.
     */
    @Nullable
    private static net.minecraft.tags.TagKey<net.minecraft.world.item.Item> tagOf(Ingredient ingredient) {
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

    @SuppressWarnings({"unchecked", "rawtypes"})
    private String sourceIdOf(IRecipeCategory<?> category, Object recipe) {
        try {
            IRecipeCategory raw = (IRecipeCategory) category;
            // IRecipeCategory.getSourceRecipeIds(T) — default-метод, подтверждён в JAR.
            List<ResourceLocation> ids = raw.getSourceRecipeIds(recipe);
            if (ids != null && !ids.isEmpty()) {
                return ids.get(0).toString();
            }
            ResourceLocation rn = raw.getRegistryName(recipe);
            if (rn != null) {
                return rn.toString();
            }
        } catch (Throwable ignore) {
            // Некоторые категории JEI бросают на незарегистрированных рецептах; fallback ниже.
        }
        return "unknown";
    }

    // ---------- рекурсивное построение дерева ----------

    /**
     * Узел = один шаг рецепта: выход + required; входы рецепта — дочерние узлы
     * следующего уровня (не плоский список). Лист (нет рецепта) добавляется в Totals
     * один раз, с множителем по всей цепочке (например, самородки x108, а не x27/x3).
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
        // узла (дерево пересобирается под выбранный предмет). tagKey хранится на узле —
        // Totals для таких листьев агрегирует по тегу ЦЕЛИКОМ, а не по deepslate-предмету.
        if (slot != null && slot.alternatives() != null && !slot.alternatives().isEmpty()) {
            node.alternatives = slot.alternatives();
            node.tagKey = slot.tagKey();
            int sel = clamp(stackOverrides.getOrDefault(key, 0), node.alternatives.size());
            ItemStack chosenStack = node.alternatives.get(sel);
            if (chosenStack != null && !chosenStack.isEmpty()) {
                node.display = chosenStack.copy();
                IngKey selKey = IngKey.of(chosenStack);
                if (!selKey.equals(node.key)) {
                    node.key = selKey; // рецептура ищется уже для выбранного предмета
                }
            }
            // Тег: если для выбранного варианта рецепта нет, ищем рецепт по ЛЮБОМУ
            // другому элементу тега (а не только по конкретному предмету-канонике).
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

        // Лимит глубины: защита от взрыва. Предмет всё равно базовый материал -> в Totals.
        if (depth >= MAX_DEPTH) {
            node.cycle = true;
            addBaseNode(node, totals, required);
            return node;
        }

        List<Candidate> alts = index.get(node.key);
        if (alts == null || alts.isEmpty() || path.contains(node.key)) {
            // ЛИСТ: рецепта нет, либо ключ уже посещён на текущей ветке (цикл).
            // Базовый материал «добыть» — ОБЯЗАТЕЛЬНО в Totals с полным множителем.
            node.cycle = path.contains(node.key);
            addBaseNode(node, totals, required);
            return node;
        }

        node.recipeAlternatives = alts;
        // Выбор рецепта: старт с явного выбора пользователя (ПКМ), иначе 0. Кандидат,
        // который своим выходом/входами ведёт к уже посещённому предку текущей ветки
        // (слиток -> блок -> слиток), ИСКЛЮЧАЕТСЯ: берём следующий вариант (плавку руды).
        int start = recipeOverrides.containsKey(node.key)
                ? clamp(recipeOverrides.get(node.key), alts.size()) : 0;
        Candidate chosen = null;
        int chosenIdx = -1;
        for (int i = 0; i < alts.size(); i++) {
            int idx = (start + i) % alts.size();
            if (!leadsToPathCycle(alts.get(idx), path, node.key)) {
                chosen = alts.get(idx);
                chosenIdx = idx;
                break;
            }
        }
        if (chosen == null) {
            // Все варианты рецепта циклические -> предмет помечаем как базовый материал
            // («добыть») и ОБЯЗАТЕЛЬНО кладём в Totals с полным множителем.
            node.cycle = true;
            addBaseNode(node, totals, required);
            return node;
        }
        node.chosen = chosen;
        node.chosenIndex = chosenIdx;
        node.craftType = chosen.type();
        node.outputStack = chosen.output();

        long outAmt = Math.max(1, chosen.output().getCount());
        long crafts = (required + outAmt - 1) / outAmt; // ceil(required / outAmt)
        node.crafts = crafts;
        node.leftover = crafts * outAmt - required;
        if (node.leftover > 0) {
            totals.addSurplus(node.key.id(), node.leftover);
        }

        // Дочерние узлы: входы выбранного рецепта, сгруппированные по каноническому
        // предмету (несколько одинаковых слотов = один узел с суммарным количеством,
        // как в референсе EMI: «Бочка -> доски x6 -> брёвна -> ... пока не базовый ресурс»).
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

    private static int clamp(int value, int size) {
        return Math.max(0, Math.min(value, size - 1));
    }

    /**
     * Добавление листа в Totals. Если ингредиент узла задан через ТЕГ (node.tagKey != null),
     * ключом строки берётся TagKey.location() (например c:ores/iron) — строка агрегируется
     * по тегу ЦЕЛИКОМ и не привязана к конкретному предмету (deepslate iron ore и т.п.).
     * Иконка-представитель и имя хранятся в Totals.meta.
     */
    /**
     * Динамический пересчёт Totals/Surplus по текущим отметкам «Сделано» (node.done).
     * Вызывается при клике по чекбоксу узла и при восстановлении сохранённых
     * отметок — дерево НЕ перестраивается:
     *  - узел с done == true пропускается ЦЕЛИКОМ: сам предмет и всё его поддерево
     *    (всё, что нужно для создания этого предмета) не попадают ни в «Итого к добыче»
     *    (base), ни в «Излишки» (surplus);
     *  - лист (базовый материал, включая циклические узлы) добавляется через
     *    addBaseNode с node.required — в required уже накоплен множитель по всей
     *    цепочке (нужно = slotCount * crafts на каждом уровне), поэтому пересчёт
     *    корректен без перестройки;
     *  - крафт-узел добавляет свой leftover в surplus и рекурсивно обходит детей.
     * Totals заполняется ЗАНОВО (totals.clear()) — старые строки (в т.ч. meta) удаляются.
     */
    public static void recalculateTotals(CraftNode root, Totals totals) {
        totals.clear();
        recalcNode(root, totals);
    }

    private static void recalcNode(CraftNode node, Totals totals) {
        if (node == null || node.done) {
            // «Сделано»: поддерево целиком исключается из итогов и излишков.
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
     * пути (предкам текущей ветки)? Обход графа «предмет -> рецепты, дающие этот предмет
     * -> их входы» от входов кандидата с visited-сетом: если достижим любой член path,
     * кандидат циклический и должен быть исключён (взят следующий вариант рецепта).
     */
    private boolean leadsToPathCycle(Candidate candidate, Set<IngKey> path, IngKey self) {
        // Прямой выход — только относительно ПРЕДКОВ (output == self это нормальный рецепт).
        if (path.contains(IngKey.of(candidate.output()))) {
            return true;
        }
        // Для обхода от входов блокируем предков + сам узел: рецепт «слиток <- блок», у которого
        // блок получается обратно из слитков (вход = self), — это цикл через текущий узел
        // (слиток -> блок -> слиток): такой кандидат исключаем, берём следующий (плавку руды).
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
                return true; // страховка от гигантских графов модов: считаем циклическим
            }
        }
        return false;
    }

    // ---------- отладка в консоль ----------

    /** Печатает дерево и Total Cost в лог (проверка Бочки / Железной руды и т.п.). */
    public static void dumpTree(CraftNode root, Totals totals, ItemStack target) {
        if (!DEBUG) {
            return; // в релизе дамп не печатаем — мод молчит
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
            line.append(" (").append(uidLabel(node.craftType)).append(" ")
                    .append(node.chosen.sourceId()).append(", скрафтить раз: ").append(node.crafts).append(")");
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
