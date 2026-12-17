package com.example.jeicrafttree.jeibutton;

import com.example.jeicrafttree.CraftTreeJeiPlugin;
import com.example.jeicrafttree.gui.CraftTreeScreen;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.buttons.IButtonState;
import mezz.jei.api.gui.buttons.IIconButtonController;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.apache.logging.log4j.LogManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Контроллер кнопки «Посмотреть дерево рецептов» в колонке кнопок экрана рецепта JEI.
 *
 * Все вызовы JEI подтверждены по приложенному JAR (jei-1.21.1-neoforge-19.64.0.455):
 *  - IIconButtonController.onPress(IJeiUserInput), getTooltips(ITooltipBuilder),
 *    initState(IButtonState), updateState(IButtonState),
 *    drawExtras(GuiGraphics, Rect2i, int, int, float)
 *    (mezz/jei/api/gui/buttons/IIconButtonController.java, since 19.27.0);
 *  - IButtonState.setIcon(IDrawable) (mezz/jei/api/gui/buttons/IButtonState.java);
 *  - IRecipeLayoutDrawable.getRecipe() (mezz/jei/api/gui/IRecipeLayoutDrawable.java:146)
 *    — рецепт, отображаемый в layout;
 *  - IJeiRuntime — через CraftTreeJeiPlugin.runtime (IModPlugin.onRuntimeAvailable).
 *
 * Иконка задаётся через IGuiHelper.createDrawableItemStack (mezz/jei/api/helpers/IGuiHelper.java:183)
 * в CraftTreeButtonFactory; здесь только поведение.
 */
public final class CraftTreeButtonController implements IIconButtonController {

    /** Логотип мода — рисуется в drawExtras (см. ниже). */
    private static final org.apache.logging.log4j.Logger LOGGER =
            LogManager.getLogger("jeicrafttree");

    private static final net.minecraft.resources.ResourceLocation MOD_LOGO_ICON =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("jeicrafttree", "textures/gui/logo_icon.png");

    private final IRecipeLayoutDrawable<?> layout;
    @Nullable
    private final mezz.jei.api.gui.drawable.IDrawable icon;
    /** Все OUTPUT-стеки рецепта (из слотов layout; для multi-output — несколько).
     *  Цель дерева — outputs.get(0); полный список остаётся на случай future-расширений. */
    private final List<ItemStack> outputs;

    public CraftTreeButtonController(IRecipeLayoutDrawable<?> layout,
                                     mezz.jei.api.gui.drawable.IDrawable icon,
                                     List<ItemStack> outputs) {
        this.layout = layout;
        this.icon = icon;
        this.outputs = outputs == null ? List.of() : List.copyOf(outputs);
    }

    @Override
    public void initState(@NotNull IButtonState state) {
        // ВАЖНО: IGuiHelper.createDrawable(ResourceLocation,...) на этом билде даёт
        // ЧЁРНЫЙ квадрат (текстура не подхватывается) — поэтому icon = null и
        // InternalIconButton сохраняет свой дефолтный DrawableBlank.EMPTY (проверено
        // javap: конструктор InternalIconButton ставит
        // mezz/jei/common/gui/elements/DrawableBlank.EMPTY).
        // Логотип рисуется вручную в drawExtras — ПОВЕРХ кнопки.
        if (icon != null) {
            state.setIcon(icon);
        }
        // Кнопка видна и активна всегда (setVisible/setActive — JAR, строки 48/65).
        state.setVisible(true);
        state.setActive(true);
    }

    @Override
    public boolean onPress(@NotNull IJeiUserInput input) {
        // Цель (ТЗ, пункт 5): outputs уже содержит целевой стек — первый OUTPUT-стек
        // из слотов layout (outputStacksOf), при их отсутствии fallback-цепочка
        // resultOf(getRecipe()) -> первый непустой INPUT/катализатор (см. фабрику).
        // runtime гарантированно не null: CraftTreeJeiPlugin.runtime заполняется
        // в onRuntimeAvailable до создания layout'ов.
        ItemStack target = outputs.isEmpty() ? resultOf(layout.getRecipe()) : outputs.get(0);
        if (target == null || target.isEmpty()) {
            // Контроллер создан всегда (ТЗ, пункт 5 — не возвращать null); если цель
            // определить так и не удалось, просто логируем и ничего не открываем.
            LOGGER.warn("[BTN] no target output for recipe {} — tree button does nothing",
                    layout.getRecipe() == null ? "null" : layout.getRecipe().getClass().getName());
            return true;
        }
        IJeiRuntime runtime = CraftTreeJeiPlugin.runtime;
        Minecraft mc = Minecraft.getInstance();
        if (runtime == null || mc.player == null || mc.screen == null) {
            return true;
        }
        // Открываем дерево поверх текущего экрана рецепта. Передаём КАТЕГОРИЮ и
        // ОБЪЕКТ РЕЦЕПТА именно этой страницы JEI (IRecipeLayoutDrawable.getRecipeCategory()
        // / getRecipe()) — корень дерева покажет ИМЕННО тот рецепт/верстак, под которым
        // игрок зашёл (а не первый по приоритету).
        mc.setScreen(new CraftTreeScreen(runtime, target, mc.screen,
                layout.getRecipeCategory(), layout.getRecipe()));
        return true;
    }

    @Override
    public void getTooltips(@NotNull ITooltipBuilder tooltip) {
        // ITooltipBuilder.add(Component) — публичный API JEI (mezz/jei/api/gui/builder/ITooltipBuilder.java).
        tooltip.add(Component.translatable("jeicrafttree.tooltip"));
    }

    @Override
    public void drawExtras(@NotNull GuiGraphics guiGraphics, @NotNull Rect2i buttonArea,
                           int mouseX, int mouseY, float partialTicks) {
        // Логотип мода рисуем ЗДЕСЬ: в InternalIconButton.render (проверено по JEI 19.64.0.455
        // javap mezz.jei.gui.elements.IconButton) сначала рисуется сама кнопка с её иконкой,
        // и ТОЛЬКО ПОТОМ вызывается controller.drawExtras — значит blit здесь ложится
        // ПОВЕРХ кнопки. Тот же файл textures/gui/logo_icon.png, что и в нижней левой
        // кнопке (ClientEvents), которая работает корректно.
        guiGraphics.blit(MOD_LOGO_ICON, buttonArea.getX(), buttonArea.getY(), 0, 0,
                buttonArea.getWidth(), buttonArea.getHeight(), 16, 16);
    }

    /**
     * Извлекает результат рецепта: сначала как IRecipe (vanilla), затем как любой JEI-объект
     * через反射-поиск getResultItem(). Это обходной путь: публичного
     * IRecipeLayoutDrawable.getRecipeResultItem() в JAR 19.64.0 нет
     * (есть только getRecipe(), IRecipeCategory.getSourceRecipeIds и т.п.),
     * а универсального API «результат рецепта» JEI не предоставляет.
     */
    /**
     * OUTPUT-стеки рецепта из слотов layout (ТЗ, пункт 2).
     * Цепочка (все подписи сверены по исходникам JEI 19.64.0.455):
     *  - IRecipeLayoutDrawable.getRecipeSlotsView() -> IRecipeSlotsView
     *    (mezz/jei/api/gui/IRecipeLayoutDrawable.java:135, since 11.5.0);
     *  - IRecipeSlotsView.getSlotViews() -> List<IRecipeSlotView>
     *    (mezz/jei/api/gui/ingredient/IRecipeSlotsView.java, since 9.3.0);
     *    ВНИМАНИЕ: в ТЗ метод назван getSlots() — фактическое имя в JEI 19.64.0
     *    именно getSlotViews();
     *  - IRecipeSlotView.getRole() == RecipeIngredientRole.OUTPUT
     *    (mezz/jei/api/gui/ingredient/IRecipeSlotView.java, since 9.3.0);
     *  - IRecipeSlotView.getItemStacks() -> Stream<ItemStack> (all variations,
     *    since 11.1.1) + getDisplayedItemStack() (since 11.1.1) как запасной вариант.
     * Стек дедуплицируется по предмету (Mechanical Crafting может класть один и
     * тот же предмет в несколько слотов). При любой ошибке — пустой список,
     * вызывающий код переключится на fallback resultOf(getRecipe()).
     */
    static List<ItemStack> outputStacksOf(IRecipeLayoutDrawable<?> layout) {
        List<ItemStack> result = new ArrayList<>();
        try {
            IRecipeSlotsView slotsView = layout.getRecipeSlotsView();
            if (slotsView == null) {
                return result;
            }
            Set<net.minecraft.world.item.Item> seen = new HashSet<>();
            for (IRecipeSlotView slot : slotsView.getSlotViews()) {
                if (slot == null || slot.getRole() != RecipeIngredientRole.OUTPUT) {
                    continue;
                }
                int before = result.size();
                for (ItemStack stack : slot.getItemStacks().toList()) {
                    if (stack != null && !stack.isEmpty() && seen.add(stack.getItem())) {
                        result.add(stack.copy());
                    }
                }
                if (result.size() == before) {
                    // Слот с пустыми вариантами getItemStacks(): берём то, что рисуется сейчас.
                    slot.getDisplayedItemStack().ifPresent(s -> {
                        if (s != null && !s.isEmpty() && seen.add(s.getItem())) {
                            result.add(s.copy());
                        }
                    });
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("[BTN] failed to read OUTPUT slots from layout: {}", t.toString());
            result.clear();
        }
        return result;
    }

    /**
     * Fallback-цель для кнопок HBM/Create (ТЗ, пункт 5): первый непустой стек
     * из слотов роли INPUT, затем CATALYST. Вызывается фабрикой, только если
     * OUTPUT-слотов нет и результат рецепта недоступен — так кнопка дерева
     * появляется и для рецептов, у которых выходы не определяются напрямую.
     */
    static List<ItemStack> nonInputStacksOf(IRecipeLayoutDrawable<?> layout) {
        List<ItemStack> result = new ArrayList<>();
        try {
            IRecipeSlotsView slotsView = layout.getRecipeSlotsView();
            if (slotsView == null) {
                return result;
            }
            mezz.jei.api.recipe.RecipeIngredientRole[] roles = {
                    RecipeIngredientRole.INPUT, RecipeIngredientRole.CATALYST};
            for (mezz.jei.api.recipe.RecipeIngredientRole role : roles) {
                for (IRecipeSlotView slot : slotsView.getSlotViews()) {
                    if (slot == null || slot.getRole() != role) {
                        continue;
                    }
                    for (ItemStack stack : slot.getItemStacks().toList()) {
                        if (stack != null && !stack.isEmpty()) {
                            result.add(stack.copy());
                            return result;
                        }
                    }
                    var displayed = slot.getDisplayedItemStack();
                    if (displayed != null && displayed.isPresent()
                            && !displayed.get().isEmpty()) {
                        result.add(displayed.get().copy());
                        return result;
                    }
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("[BTN] failed to read INPUT/CATALYST slots from layout: {}", t.toString());
            result.clear();
        }
        return result;
    }

    static ItemStack resultOf(Object recipe) {
        // JEI 19.x (проверено по логу и mezz/jei/api/recipe/advanced/IRecipeLayoutDrawable.java):
        // getRecipe() возвращает RecipeHolder<T>, а не Recipe<?>. Разворачиваем через value().
        if (recipe instanceof net.minecraft.world.item.crafting.RecipeHolder<?> holder) {
            recipe = holder.value();
        }
        if (recipe instanceof net.minecraft.world.item.crafting.Recipe<?> r) {
            // В 1.21.x getResultItem принимает HolderLookup.Provider; RegistryAccess.EMPTY
            // — нетривиальный провайдер для рецептов, которым нужен реестр (crafting с компонентами).
            return r.getResultItem(net.minecraft.core.RegistryAccess.EMPTY);
        }
        // JEI-рецепты (IRecipeMarker и др.) могут не быть vanilla Recipe.
        // Пробуем стандартный геттер рефлексией; если не получилось — null.
        try {
            java.lang.reflect.Method m = recipe.getClass().getMethod("getResultItem",
                    net.minecraft.world.level.Level.class);
            Object o = m.invoke(recipe, (net.minecraft.world.level.Level) null);
            if (o instanceof ItemStack s) {
                return s;
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return null;
    }
}
