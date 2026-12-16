package com.example.jeicrafttree.jeibutton;

import com.example.jeicrafttree.CraftTreeJeiPlugin;
import com.example.jeicrafttree.gui.CraftTreeScreen;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.buttons.IButtonState;
import mezz.jei.api.gui.buttons.IIconButtonController;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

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
    private static final net.minecraft.resources.ResourceLocation MOD_LOGO_ICON =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("jeicrafttree", "textures/gui/logo_icon.png");

    private final IRecipeLayoutDrawable<?> layout;
    @Nullable
    private final mezz.jei.api.gui.drawable.IDrawable icon;

    public CraftTreeButtonController(IRecipeLayoutDrawable<?> layout,
                                     mezz.jei.api.gui.drawable.IDrawable icon) {
        this.layout = layout;
        this.icon = icon;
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
        // getRecipe() — подтверждён в IRecipeLayoutDrawable.java:146.
        Object recipe = layout.getRecipe();
        ItemStack target = resultOf(recipe);
        if (target == null || target.isEmpty()) {
            return true;
        }
        IJeiRuntime runtime = CraftTreeJeiPlugin.runtime;
        Minecraft mc = Minecraft.getInstance();
        if (runtime == null || mc.player == null || mc.screen == null) {
            return true;
        }
        // Открываем дерево поверх текущего экрана рецепта.
        mc.setScreen(new CraftTreeScreen(runtime, target, mc.screen));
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
