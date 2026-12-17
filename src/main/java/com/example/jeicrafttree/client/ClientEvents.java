package com.example.jeicrafttree.client;

import com.example.jeicrafttree.CraftTree;
import com.example.jeicrafttree.CraftTreeJeiPlugin;
import com.example.jeicrafttree.gui.CraftTreeScreen;
import com.example.jeicrafttree.gui.FavoriteTreesScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IIngredientListOverlay;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;

/**
 * Клиентские события: бинд клавиши «Открыть дерево крафта» для ингредиента под курсором.
 *
 * Вызовы JEI, подтверждённые по приложенному JAR (комментарии у каждого):
 *  - IJeiRuntime.getIngredientManager() / getRecipesGui() / getIngredientListOverlay();
 *  - IIngredientManager.getIngredientTypeChecked(Class);
 *  - IRecipesGui.getIngredientUnderMouse(IIngredientType);
 *  - IIngredientListOverlay.getIngredientUnderMouse();
 *  - ITypedIngredient.castToItemStackType() / getIngredient().
 *
 * KeyMapping / InputEvent.Key — стандартный NeoForge-клиентский API (не из JEI JAR);
 * см. README «Ограничения и неподтверждённое».
 */
public final class ClientEvents {

    /** Логотип мода (иконка 16x16) — вместо звезды Незера на кнопке избранного. */
    private static final ResourceLocation MOD_LOGO_ICON =
            ResourceLocation.fromNamespaceAndPath("jeicrafttree", "textures/gui/logo_icon.png");

    /** Бинд по умолчанию не назначен — игрок назначает его в «Управление». */
    public static final KeyMapping OPEN_TREE = new KeyMapping(
            "key.jeicrafttree.open_tree",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_UNKNOWN,
            "jeicrafttree.keys");

    private ClientEvents() {}

    /**
     * Вызывается из конструктора мода (CraftTree).
     * RegisterKeyMappingsEvent реализует IModBusEvent (проверено в neoforge-21.1.238-merged.jar:
     * "implements net.neoforged.fml.event.IModBusEvent"), поэтому слушается на ШИНЕ МОДА.
     * InputEvent.Key — игровое событие, слушается на NEOFORGE.EVENT_BUS.
     */
    public static void registerAll(IEventBus modEventBus) {
        modEventBus.register(new KeyMappingRegistrar());
        NeoForge.EVENT_BUS.register(new ClientEvents());
    }

    /** Отдельный слушатель для шины МОДА: RegisterKeyMappingsEvent нельзя валидировать на игровой шине. */
    private static final class KeyMappingRegistrar {
        @SubscribeEvent
        public void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
            event.register(OPEN_TREE);
            event.register(ModKeyMappings.OPEN_FAVORITES);
            event.register(ModKeyMappings.TOGGLE_FAVORITE);
            event.register(ModKeyMappings.TOGGLE_NODE_DONE);
            event.register(ModKeyMappings.OPEN_ALTERNATIVES);
            event.register(ModKeyMappings.RESET_CAMERA);
        }
    }

    /**
     * Кнопка входа в избранные ветки крафта — ВСЕГДА на одном и том же месте
     * (нижний левый угол экрана, x = 8 + 44, y = height - 26):
     *  - на экране рецептов JEI (mezz.jei.gui.recipes.RecipesGui);
     *  - на ЛЮБОМ контейнерном экране — инвентарь игрока, сундук, печь и т.п.
     *    (AbstractContainerScreen).
     * Виджет добавляется через ScreenEvent.Init.Post (NeoForge-клиентское событие,
     * игровая шина — слушатель уже зарегистрирован).
     */
    @SubscribeEvent
    public void onScreenInitPost(ScreenEvent.Init.Post event) {
        net.minecraft.client.gui.screens.Screen screen = event.getScreen();
        boolean jeiRecipes = screen instanceof mezz.jei.gui.recipes.RecipesGui;
        boolean container = screen
                instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>;
        if (!jeiRecipes && !container) {
            return;
        }
        // Смещение ВПРАВО на 44px (2 размера кнопки 20x20 + отступ) от 8:
        // нижние левые кнопки JEI (закладки/рецепты) остаются свободными,
        // кнопка всё внутри окна JEI (x = 52 + 18 = 70 < ширины окна).
        // В инвентаре/сундуке — та же самая точка экрана (кнопка левее/ниже окна).
        event.addListener(new FavoritesStarButton(8 + 44, screen.height - 26));
    }

    /** Маленькая кнопка-звезда Незера с тултипом «Избранные ветки крафта». */
    private static final class FavoritesStarButton extends Button {
        FavoritesStarButton(int x, int y) {
            super(x, y, 18, 18, Component.translatable("jeicrafttree.favorites"),
                    b -> {
                        Minecraft mc = Minecraft.getInstance();
                        if (mc.screen instanceof FavoriteTreesScreen) {
                            return;
                        }
                        mc.setScreen(new FavoriteTreesScreen(mc.screen));
                    },
                    Button.DEFAULT_NARRATION);
            setTooltip(Tooltip.create(Component.translatable("jeicrafttree.favorites")));
        }

        @Override
        protected void renderWidget(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int hl = isHovered() ? 0xFFE8C87A : 0xFF5A6B8C;
            g.fill(getX(), getY(), getX() + width, getY() + height,
                    isHovered() ? 0xF0303844 : 0xF2101820);
            g.fill(getX(), getY(), getX() + width, getY() + 1, hl);
            g.fill(getX(), getY() + height - 1, getX() + width, getY() + height, hl);
            g.fill(getX(), getY(), getX() + 1, getY() + height, hl);
            g.fill(getX() + width - 1, getY(), getX() + width, getY() + height, hl);
            // Логотип мода вместо звезды Незера: blit 16x16 из textures/gui/logo_icon.png.
            g.blit(MOD_LOGO_ICON, getX() + 1, getY() + 1, 0, 0, 16, 16, 16, 16);
        }
    }

    @SubscribeEvent
    public void onKeyInput(InputEvent.Key event) {
        // Обработка через consumeClick() (эквивалент ClientTickEvent.Post по ТЗ —
        // InputEvent.Key приходит на игровом шине до тиков и потребляет нажатие).
        if (OPEN_TREE.consumeClick()) {
            openTreeForHovered();
        }
        if (ModKeyMappings.OPEN_FAVORITES.consumeClick()) {
            openFavorites();
        }
        // Бинды ВНУТРИ экрана дерева (F — избранное, X — «Сделано», R — вариант,
        // V — список вариантов, C — камера к корню) обрабатываются в
        // CraftTreeScreen.keyPressed: KeyMapping.consumeClick() работает только при
        // screen == null (ванильный KeyboardHandler.keyPress вызывает KeyMapping.click
        // лишь когда экрана нет), поэтому здесь consumeClick для них всегда false.
    }

    /** K — открыть FavoriteTreesScreen поверх текущего экрана. */
    private static void openFavorites() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof FavoriteTreesScreen) {
            return;
        }
        mc.setScreen(new FavoriteTreesScreen(mc.screen));
    }

    private static void openTreeForHovered() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CraftTreeScreen) {
            return; // дерево уже открыто
        }
        IJeiRuntime runtime = CraftTreeJeiPlugin.runtime;
        if (runtime == null) {
            return; // JEI ещё не инициализировал рантайм
        }
        hoveredItem(runtime).ifPresent(stack ->
                CraftTreeScreen.open(mc, runtime, stack, mc.screen));
    }

    /**
     * Предмет под курсором на экране JEI.
     * Основной путь: IRecipesGui.getIngredientUnderMouse (под курсором на экране рецепта).
     * Запасной: IIngredientListOverlay.getIngredientUnderMouse (боковой список ингредиентов).
     */
    private static Optional<ItemStack> hoveredItem(IJeiRuntime runtime) {
        IIngredientManager ingredientManager = runtime.getIngredientManager();
        // getIngredientTypeChecked(Class) — Optional<IIngredientType<V>>; подтверждено в JAR.
        Optional<? extends IIngredientType<ItemStack>> typeOpt =
                ingredientManager.getIngredientTypeChecked(ItemStack.class);
        if (typeOpt.isPresent()) {
            // getIngredientUnderMouse(IIngredientType) — Optional<T>; подтверждено в JAR.
            Optional<ItemStack> inGui = runtime.getRecipesGui().getIngredientUnderMouse(typeOpt.get());
            if (inGui.isPresent()) {
                return inGui;
            }
        }
        // Запасной путь: список ингредиентов слева (JEI).
        IIngredientListOverlay overlay = runtime.getIngredientListOverlay();
        Optional<ITypedIngredient<?>> typed = overlay.getIngredientUnderMouse();
        return typed
                .map(t -> t.castToItemStackType()) // может вернуть null, если тип неItemStack
                .map(ITypedIngredient::getIngredient)
                .filter(s -> !s.isEmpty());
    }
}
