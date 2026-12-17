package com.example.jeicrafttree.tree;

import mezz.jei.api.gui.builder.IIngredientAcceptor;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotRichTooltipCallback;
import mezz.jei.api.gui.ingredient.IRecipeSlotTooltipCallback;
import mezz.jei.api.gui.placement.HorizontalAlignment;
import mezz.jei.api.gui.placement.VerticalAlignment;
import mezz.jei.api.gui.widgets.ISlottedWidgetFactory;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Минимальный «безголовый» {@link IRecipeLayoutBuilder}: вызывает
 * {@code category.setRecipe(builder, recipe, FocusGroup.EMPTY)} и СОХРАНЯЕТ
 * ГРУППИРОВКУ ПО СЛОТАМ (в отличие от IIngredientSupplier из JEI, который
 * склеивает все слоты роли в один плоский список и теряет границы слотов).
 *
 * Зачем: у HBM пресс-рецепт кладёт в ОДИН INPUT-слот ВСЕ виды штампа
 * (PressPage: page.input(48,6).items(stamps) — каменный/железный/стальной/...),
 * а flat-список поставщика давал N «отдельных слотов» — дерево строило
 * ОТДЕЛЬНЫЙ узел на каждый вид штампа и требовало скрафтить все сразу.
 * С группировкой это один узел, а виды штампа — его alternatives (ПКМ / V).
 *
 * Живёт только для индексации (setRecipe в нашем билдере — чистый сбор данных,
 * позиции/фоны/рендеры игнорируются).
 */
final class HeadlessLayoutBuilder implements IRecipeLayoutBuilder {

    /** Один слот: роль + все добавленные в него стеклы + флаг «есть не-предмет» (жидкость/пустой). */
    static final class SlotRec {
        final RecipeIngredientRole role;
        final List<ItemStack> items = new ArrayList<>();
        boolean hasNonItem;

        SlotRec(RecipeIngredientRole role) {
            this.role = role;
        }
    }

    private final List<SlotRec> slots = new ArrayList<>();

    List<SlotRec> slots() {
        return slots;
    }

    @Override
    public IRecipeSlotBuilder addSlot(RecipeIngredientRole role) {
        SlotRec rec = new SlotRec(role);
        slots.add(rec);
        return new Slot(rec);
    }

    @Override
    @SuppressWarnings("removal")
    public IRecipeSlotBuilder addSlotToWidget(RecipeIngredientRole role,
                                              ISlottedWidgetFactory<?> widgetFactory) {
        return addSlot(role);
    }

    @Override
    public IIngredientAcceptor<?> addInvisibleIngredients(RecipeIngredientRole role) {
        return addSlot(role);
    }

    @Override
    public void moveRecipeTransferButton(int posX, int posY) {
    }

    @Override
    public void setShapeless() {
    }

    @Override
    public void setShapeless(int posX, int posY) {
    }

    @Override
    public void createFocusLink(IIngredientAcceptor<?>... linked) {
    }

    @Override
    public void createFocusLink(Collection<? extends IIngredientAcceptor<?>> linked) {
    }

    /** Слот-рекордер: всё, кроме добавления ингредиентов — no-op (возврат this). */
    private static final class Slot implements IRecipeSlotBuilder {
        private final SlotRec rec;

        Slot(SlotRec rec) {
            this.rec = rec;
        }

        private void addStack(@Nullable ItemStack stack) {
            if (stack == null) {
                rec.hasNonItem = true;
                return;
            }
            if (stack.isEmpty()) {
                rec.hasNonItem = true;
                return;
            }
            rec.items.add(stack.copy());
        }

        private void addTyped(@Nullable ITypedIngredient<?> typed) {
            if (typed == null) {
                rec.hasNonItem = true;
                return;
            }
            Object ing = typed.getIngredient();
            if (ing instanceof ItemStack stack) {
                addStack(stack);
            } else {
                rec.hasNonItem = true; // жидкость/иной тип — не предмет
            }
        }

        @Override
        public <I> IRecipeSlotBuilder addIngredients(IIngredientType<I> ingredientType,
                                                     List<@Nullable I> ingredients) {
            if (ingredients == null) {
                return this;
            }
            if (VanillaTypes.ITEM_STACK.equals(ingredientType)) {
                for (I ing : ingredients) {
                    addStack((ItemStack) ing);
                }
            } else {
                rec.hasNonItem = true;
            }
            return this;
        }

        @Override
        public <I> IRecipeSlotBuilder addIngredient(IIngredientType<I> ingredientType, I ingredient) {
            if (VanillaTypes.ITEM_STACK.equals(ingredientType)) {
                addStack((ItemStack) ingredient);
            } else {
                rec.hasNonItem = true;
            }
            return this;
        }

        @Override
        public IRecipeSlotBuilder addIngredientsUnsafe(List<?> ingredients) {
            if (ingredients != null) {
                for (Object ing : ingredients) {
                    if (ing instanceof ItemStack stack) {
                        addStack(stack);
                    } else if (ing != null) {
                        rec.hasNonItem = true;
                    }
                }
            }
            return this;
        }

        @Override
        public IRecipeSlotBuilder addTypedIngredients(List<ITypedIngredient<?>> ingredients) {
            if (ingredients != null) {
                for (ITypedIngredient<?> t : ingredients) {
                    addTyped(t);
                }
            }
            return this;
        }

        @Override
        public IRecipeSlotBuilder addOptionalTypedIngredients(
                List<Optional<ITypedIngredient<?>>> ingredients) {
            if (ingredients != null) {
                for (Optional<ITypedIngredient<?>> t : ingredients) {
                    addTyped(t == null ? null : t.orElse(null));
                }
            }
            return this;
        }

        @Override
        public IRecipeSlotBuilder addFluidStack(Fluid fluid) {
            rec.hasNonItem = true;
            return this;
        }

        @Override
        public IRecipeSlotBuilder addFluidStack(Fluid fluid, long amount) {
            rec.hasNonItem = true;
            return this;
        }

        @Override
        public IRecipeSlotBuilder addFluidStack(Fluid fluid, long amount, DataComponentPatch component) {
            rec.hasNonItem = true;
            return this;
        }

        @Override
        @SuppressWarnings("removal")
        public IRecipeSlotBuilder addTooltipCallback(IRecipeSlotTooltipCallback tooltipCallback) {
            return this;
        }

        @Override
        public IRecipeSlotBuilder addRichTooltipCallback(IRecipeSlotRichTooltipCallback tooltipCallback) {
            return this;
        }

        @Override
        public IRecipeSlotBuilder setSlotName(String slotName) {
            return this;
        }

        @Override
        public IRecipeSlotBuilder setStandardSlotBackground() {
            return this;
        }

        @Override
        public IRecipeSlotBuilder setOutputSlotBackground() {
            return this;
        }

        @Override
        public IRecipeSlotBuilder setBackground(IDrawable background, int xOffset, int yOffset) {
            return this;
        }

        @Override
        public IRecipeSlotBuilder setHoverPadding(int paddingTop, int paddingBottom,
                                                  int paddingLeft, int paddingRight) {
            return this;
        }

        @Override
        public IRecipeSlotBuilder setOverlay(IDrawable overlay, int xOffset, int yOffset) {
            return this;
        }

        @Override
        public IRecipeSlotBuilder setFluidRenderer(long capacity, boolean showCapacity,
                                                   int width, int height) {
            return this;
        }

        @Override
        public IRecipeSlotBuilder setFluidRenderer(long capacity, boolean showCapacity, int width, int height,
                                                   mezz.jei.api.gui.drawable.TilingDirection tilingDirection) {
            return this;
        }

        @Override
        public <T> IRecipeSlotBuilder setCustomRenderer(IIngredientType<T> ingredientType,
                                                        IIngredientRenderer<T> ingredientRenderer) {
            return this;
        }

        @Override
        public IRecipeSlotBuilder setPosition(int xPos, int yPos) {
            return this;
        }

        @Override
        public IRecipeSlotBuilder setPosition(int areaX, int areaY, int areaWidth, int areaHeight,
                                              HorizontalAlignment horizontalAlignment,
                                              VerticalAlignment verticalAlignment) {
            return this;
        }

        @Override
        public int getWidth() {
            return 18;
        }

        @Override
        public int getHeight() {
            return 18;
        }
    }
}
