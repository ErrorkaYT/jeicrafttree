package com.example.jeicrafttree.tree;

import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

/**
 * Единая ссылка на рецепт JEI (ТЗ, пункт 1): категория + сам объект рецепта +
 * тип рецепта + id в реестре.
 *
 * Почему Object, а не дженерик T: JEI хранит рецепты типов по-разному —
 * ванильные категории оперируют RecipeHolder<R> (mezz/jei/api/recipe/RecipeType.java:
 * createFromVanilla возвращает RecipeType<RecipeHolder<R>>), а кастомные категории
 * модов (Create, HBM) — собственными классами рецептов. IRecipeManager.getRecipeIngredients
 * (IRecipeCategory<T>, T) принимает любой T, поэтому храним рецепт как Object и
 * отдаём его обратно в showRecipes(IRecipeCategory<T>, List<T>, ...) с тем же
 * объектом — этого достаточно для любого типа.
 *
 * Все поля кроме id гарантированно не-null (id — null, если категория не смогла
 * дать registry-name рецепта).
 */
public record RecipeRef(
        IRecipeCategory<?> category,
        Object recipe,
        RecipeType<?> type,
        @Nullable ResourceLocation id) {

    /** True, если рецепт — ванильный RecipeHolder (значит, внутри лежит vanilla Recipe). */
    public boolean isVanillaHolder() {
        return recipe instanceof RecipeHolder<?>;
    }

    /** Ванильный Recipe, если рецепт ванильный (holder.value() или сам Recipe), иначе null. */
    @Nullable
    public Recipe<?> vanillaRecipe() {
        if (recipe instanceof RecipeHolder<?> holder) {
            return holder.value();
        }
        if (recipe instanceof Recipe<?> r) {
            return r;
        }
        return null;
    }
}
