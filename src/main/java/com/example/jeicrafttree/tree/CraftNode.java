package com.example.jeicrafttree.tree;

import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Узел дерева крафта: один шаг рецепта (выход + количество), входы которого —
 * дочерние узлы следующего уровня. Лист (базовый материал) — узел без рецепта;
 * только такие узлы попадают в Totals.
 */
public class CraftNode {

    /** Ключ группировки от родителя (канонический предмет слота). */
    public final IngKey groupKey;
    /** Фактический ключ узла: может отличаться от groupKey, если выбран
     *  другой вариант предмета из тега (ПКМ-циклирование). */
    public IngKey key;
    /** Отображаемый стек (выбранный вариант предмета + количество). */
    public ItemStack display;
    public long required;               // сколько этого ингредиента требуется на этом уровне
    public CraftTreeBuilder.Candidate chosen;   // null => лист (базовый материал)
    public CraftTreeBuilder.CraftType craftType; // тип рецепта выбранного шага (иконка узла)
    public ItemStack outputStack;
    /** Варианты ПРЕДМЕТА в этом слоте (тег развёрнут в список ItemStack): ПКМ переключает. */
    public List<ItemStack> alternatives = List.of();
    /** Тег ингредиента, если слот рецепта задан через тег (Ingredient.Value.TagValue); иначе null.
     *  Для таких узлов Totals агрегирует по тегу ЦЕЛИКОМ, а не по конкретному предмету. */
    @Nullable
    public TagKey<Item> tagKey;
    /** Отметка «Сделано» (заполняет CraftTreeScreen из FavoriteTreeStorage при рендере). */
    public boolean done;
    /** «Основной» (сырьевой) узел: пользователь пометил предмет как базовый материал
     *  (Shift+ПКМ). Для таких узлов рецепт НЕ ищется и дети НЕ создаются — количество
     *  попадает в Totals/Surplus как есть. Сохраняется в FavoriteTreeStorage. */
    public boolean isRaw = false;
    /** Варианты РЕЦЕПТА для этого предмета (>1 => ПКМ переключает, если нет вариантов предмета). */
    public List<CraftTreeBuilder.Candidate> recipeAlternatives = List.of();
    public CraftNode parent;
    public List<CraftNode> children = List.of();
    public boolean expanded = true;
    public boolean cycle;               // обнаружен цикл по пути (защита от бесконечной рекурсии)
    public int depth;
    public long crafts;                 // сколько раз скрафтить выбранный рецепт
    public long leftover;               // излишек выхода этого шага
    /** Индекс выбранного рецепта в recipeAlternatives (старт для ПКМ-циклирования). */
    public int chosenIndex = -1;

    // ---- Ссылка на выбранный рецепт JEI (ТЗ, пункт 3; заполняется из chosen.ref()) ----
    /** Категория JEI, к которой принадлежит выбранный рецепт (null — только у листьев). */
    @Nullable
    public IRecipeCategory<?> category;
    /** Объект рецепта в Representation JEI (RecipeHolder для ванильных категорий,
     *  собственный класс рецепта для кастомных категорий Create/HBM). */
    @Nullable
    public Object recipe;
    /** Id рецепта в реестре (getSourceRecipeIds/getRegistryName), если категория дала его. */
    @Nullable
    public ResourceLocation recipeId;
    /** ВСЕ выходы выбранного рецепта (роль OUTPUT). Для multi-output рецептов
     *  (Create Mechanical Crafting, машины HBM) список может содержать несколько стеков. */
    public List<ItemStack> outputs = List.of();
    /** Иконка-катализатор категории (для CraftType.CUSTOM): первый catalyst
     *  IRecipeCatalystLookup или null, если у категории нет катализаторов. */
    @Nullable
    public ItemStack customIcon;

    // Layout (мировые координаты левого-верхнего угла, вычисляет CraftTreeScreen)
    public float x, y;
    public int subtreeSlots;
    /** ИТОГОВЫЕ экранные координаты (с учётом camX/camY и scale), обновляются в рендере.
     *  Хит-тест кликов использует ровно их — hit-тест всегда совпадает с рендером. */
    public float screenX, screenY;

    public CraftNode(IngKey key, ItemStack display) {
        this.groupKey = key;
        this.key = key;
        this.display = display;
    }

    public boolean isLeaf() {
        return chosen == null;
    }

    public boolean isCycle() {
        return cycle;
    }
}
