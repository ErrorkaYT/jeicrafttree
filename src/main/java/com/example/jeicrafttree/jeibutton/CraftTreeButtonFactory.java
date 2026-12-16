package com.example.jeicrafttree.jeibutton;

import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.gui.buttons.IIconButtonController;
import mezz.jei.api.recipe.advanced.IRecipeButtonControllerFactory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Фабрика кнопки дерева рецептов. Вызывается JEI для каждого создаваемого
 * IRecipeLayoutDrawable (RecipeLayoutWithButtons.create, строки 52–56:
 * «for (IRecipeButtonControllerFactory f : factories) { controller = f.createButtonController(layout);
 * if (controller != null) buttons.add(new IconButton(controller)) }»). Подтверждено
 * по исходникам JEI 19.64.0.455 (mezz/jei/gui/recipes/RecipeLayoutWithButtons.java).
 *
 * Сам интерфейс IRecipeButtonControllerFactory — since 19.27.0
 * (mezz/jei/api/recipe/advanced/IRecipeButtonControllerFactory.java),
 * у нас JEI 19.64.0.455 — API доступен.
 */
public final class CraftTreeButtonFactory implements IRecipeButtonControllerFactory {

    /**
     * Готовый IDrawable иконки: IGuiHelper.createDrawable(ResourceLocation, u, v, w, h)
     * — публичный API JEI (mezz/jei/api/helpers/IGuiHelper.java): рисует область
     * текстуры без ITEM-рендеринга. Кнопка JEI — 16x16, logo_icon.png — 16x16.
     */
    private final IDrawable icon;

    /**
     * icon = null: IGuiHelper.createDrawable(ResourceLocation,...) на этом билде даёт
     * чёрный квадрат (текстура не подхватывается). InternalIconButton по умолчанию
     * ставит DrawableBlank.EMPTY (проверено javap по JAR), а сам логотип
     * CraftTreeButtonController рисует вручную в drawExtras (g.blit) — ПОВЕРХ кнопки.
     */
    public CraftTreeButtonFactory(IGuiHelper guiHelper) {
        this.icon = null;
    }

    @Nullable
    @Override
    public <T> IIconButtonController createButtonController(IRecipeLayoutDrawable<T> recipeLayoutDrawable) {
        Object recipe = recipeLayoutDrawable.getRecipe();
        ItemStack result = CraftTreeButtonController.resultOf(recipe);
        if (DEBUG) {
            LOGGER.debug("createButtonController: recipe={} result={}",
                    recipe == null ? "null" : recipe.getClass().getName(),
                    result == null ? "null" : result.getDisplayName().getString());
        }
        // Показываем кнопку только если у рецепта есть результат-предмет.
        if (result == null || result.isEmpty()) {
            return null;
        }
        return new CraftTreeButtonController(recipeLayoutDrawable, icon);
    }

    /** Отладка: -Djeicrafttree.debug=true. */
    private static final boolean DEBUG = Boolean.getBoolean("jeicrafttree.debug");

    private static final org.apache.logging.log4j.Logger LOGGER =
            org.apache.logging.log4j.LogManager.getLogger("jeicrafttree");
}
