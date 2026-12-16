package com.example.jeicrafttree.jeibutton;

import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.gui.buttons.IIconButtonController;
import mezz.jei.api.recipe.advanced.IRecipeButtonControllerFactory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Фабрика кнопки дерева рецептов. Вызывается JEI для каждого создаваемого
 * IRecipeLayoutDrawable (RecipeLayoutWithButtons.create: для каждого
 * IRecipeButtonControllerFactory -> createButtonController(layout) -> IconButton).
 * Подтверждено по исходникам JEI 19.64.0.455 (mezz/jei/gui/recipes/
 * RecipeLayoutWithButtons.java; IRecipeButtonControllerFactory since 19.27.0).
 *
 * ТЗ (пункт 2): целевой ItemStack БОЛЬШЕ не берётся только из
 * layout.getRecipe() через reflection-getResultItem — у рецептов HBM/Create
 * он пуст или не соответствует реальным выходам, из-за чего кнопка не
 * создавалась. Теперь цель извлекается из СЛОТОВ layout:
 *   IRecipeLayoutDrawable.getRecipeSlotsView() (IRecipeLayoutDrawable.java:135,
 *   since 11.5.0) -> IRecipeSlotsView.getSlotViews() (ВНИМАНИЕ: метод называется
 *   getSlotViews(), не getSlots() — сверено с mezz/jei/api/gui/ingredient/
 *   IRecipeSlotsView.java) -> фильтр slot.getRole() == RecipeIngredientRole.OUTPUT
 *   -> slot.getItemStacks() (все варианты стека, since 11.1.1) /
 *      slot.getDisplayedItemStack().
 * Если OUTPUT-слотов нет — fallback на старый resultOf(getRecipe()), и только
 * если и он пуст — кнопка не показывается (return null).
 */
public final class CraftTreeButtonFactory implements IRecipeButtonControllerFactory {

    /**
     * icon = null: IGuiHelper.createDrawable(ResourceLocation,...) на этом билде даёт
     * чёрный квадрат (текстура не подхватывается). InternalIconButton по умолчанию
     * ставит DrawableBlank.EMPTY (проверено javap по JAR), а сам логотип
     * CraftTreeButtonController рисует вручную в drawExtras (g.blit) — ПОВЕРХ кнопки.
     */
    public CraftTreeButtonFactory(IGuiHelper guiHelper) {
        this.icon = null;
    }

    /** Готовый IDrawable иконки (см. конструктор). */
    private final IDrawable icon;

    @Nullable
    @Override
    public <T> IIconButtonController createButtonController(IRecipeLayoutDrawable<T> recipeLayoutDrawable) {
        // 1) Основной путь: OUTPUT-слоты layout (работает для ЛЮБЫХ категорий JEI —
        //    и ванильных, и Create, и HBM: слоты заполняет сама категория в setRecipe).
        List<ItemStack> outputs = CraftTreeButtonController.outputStacksOf(recipeLayoutDrawable);
        if (outputs.isEmpty()) {
            // 2) Fallback: результат рецепта (ванильный Recipe.getResultItem / reflection).
            ItemStack result = CraftTreeButtonController.resultOf(recipeLayoutDrawable.getRecipe());
            if (result == null || result.isEmpty()) {
                if (DEBUG) {
                    LOGGER.debug("createButtonController: no OUTPUT slots and no result for recipe {}",
                            recipeLayoutDrawable.getRecipe() == null ? "null"
                                    : recipeLayoutDrawable.getRecipe().getClass().getName());
                }
                return null; // ни выходов, ни результата — кнопку не показываем
            }
            outputs = List.of(result);
        }
        if (DEBUG) {
            LOGGER.debug("createButtonController: recipe={} outputs={}",
                    recipeLayoutDrawable.getRecipe() == null ? "null"
                            : recipeLayoutDrawable.getRecipe().getClass().getName(),
                    outputs.stream().map(ItemStack::getDisplayName).toList());
        }
        return new CraftTreeButtonController(recipeLayoutDrawable, icon, outputs);
    }

    /** Отладка: -Djeicrafttree.debug=true. */
    private static final boolean DEBUG = Boolean.getBoolean("jeicrafttree.debug");

    private static final org.apache.logging.log4j.Logger LOGGER =
            org.apache.logging.log4j.LogManager.getLogger("jeicrafttree");
}
