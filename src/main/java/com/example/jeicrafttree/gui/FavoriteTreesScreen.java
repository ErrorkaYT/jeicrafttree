package com.example.jeicrafttree.gui;

import com.example.jeicrafttree.CraftTreeJeiPlugin;
import com.example.jeicrafttree.config.FavoriteTreeStorage;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Список избранных деревьев крафта: иконка корня + название + кнопки «Открыть»/«Удалить».
 * Открытие — в RecipeTreeScreen с восстановлением отметок «Сделано» (они живут
 * в FavoriteTreeStorage и подтягиваются экраном по treeId).
 */
public class FavoriteTreesScreen extends Screen {

    private static final int ROW_H = 24;
    private static final int BTN_W = 56;
    private static final int BTN_GAP = 4;

    private final Screen parent;
    private final FavoriteTreeStorage storage = FavoriteTreeStorage.get();
    private Button backButton;

    /** Прокрутка списка (в пикселях, сверху вниз). */
    private int scrollY;
    /** Пара рядов: (entry, кнопки), пересоздаётся при изменении списка/скролла. */
    private final List<Button> rowButtons = new ArrayList<>();
    private final Map<IIngredientType<?>, IIngredientRenderer<?>> rendererCache = new HashMap<>();
    private IJeiRuntime runtime;

    public FavoriteTreesScreen(Screen parent) {
        super(Component.translatable("jeicrafttree.favorites"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        runtime = CraftTreeJeiPlugin.runtime;
        rebuildRows();
        backButton = addRenderableWidget(Button.builder(Component.translatable("jeicrafttree.back"), b -> onClose())
                .bounds(6, 6, 70, 18).build());
    }

    /** Фон рисуем сами в render() (полупрозрачная подложка ДО контента);
     *  super.render (вызывается в конце) НЕ должен закрашивать panorama/размытием
     *  ПОВЕРХ списка — иначе контент уходит за тёмный/размытый фон. */
    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    /** Пересоздаёт кнопки рядов «Открыть»/«Удалить» (позиции пересчитываются с прокруткой). */
    private void rebuildRows() {
        rowButtons.clear();
        clearWidgets();
        List<FavoriteTreeStorage.FavoriteEntry> favs = storage.getFavorites();
        int listTop = 30;
        for (int i = 0; i < favs.size(); i++) {
            FavoriteTreeStorage.FavoriteEntry e = favs.get(i);
            int y = listTop + i * ROW_H - scrollY;
            if (y + ROW_H < 0 || y > this.height) {
                continue;
            }
            final String id = e.id;
            int bx = this.width - 2 * BTN_W - BTN_GAP - 8;
            rowButtons.add(addRenderableWidget(Button.builder(
                    Component.translatable("jeicrafttree.open"),
                    b -> openTree(id))
                    .bounds(bx, y, BTN_W, 18).build()));
            rowButtons.add(addRenderableWidget(Button.builder(
                    Component.translatable("jeicrafttree.remove"),
                    b -> { storage.removeFavorite(id); rebuildRows(); })
                    .bounds(bx + BTN_W + BTN_GAP, y, BTN_W, 18).build()));
        }
    }

    private void openTree(String id) {
        FavoriteTreeStorage.FavoriteEntry e = storage.find(id);
        if (e == null) {
            return;
        }
        ItemStack stack = e.rootStack();
        if (stack.isEmpty()) {
            return;
        }
        IJeiRuntime rt = CraftTreeJeiPlugin.runtime;
        Minecraft mc = Minecraft.getInstance();
        if (rt == null || mc.player == null) {
            return;
        }
        mc.setScreen(new CraftTreeScreen(rt, stack, this));
    }

    /**
     * Порядок отрисовки (строгий, по ТЗ):
     *  a) фон: g.fill(0xA0101010) ДО контента, без размытия после (renderBackground — no-op);
     *  b) заголовок — вправо от кнопки «Назад» (titleX = backButton.getX()+getWidth()+12);
     *  c) строки списка: плотная подложка 0xE0202020 + иконка (g.renderItem) + название
     *     белым 0xFFFFFF + статус выполнения — всё ПОВЕРХ фона;
     *  d) super.render в самом конце — кнопки «Открыть»/«Удалить»/«Назад» и tooltip.
     */
    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // a) Лёгкий полупрозрачный фон ДО отрисовки контента.
        g.fill(0, 0, this.width, this.height, 0xA0101010);

        // b) Заголовок — вправо от кнопки «Назад», чтобы не налезал на неё.
        int titleX = (backButton != null ? backButton.getX() + backButton.getWidth() : 6) + 12;
        g.drawString(font, title.getString(), titleX, 9, 0xFFFFFFFF, false);

        List<FavoriteTreeStorage.FavoriteEntry> favs = storage.getFavorites();
        int listTop = 30;
        int listBottom = this.height - 26;
        if (favs.isEmpty()) {
            g.drawString(font, Component.translatable("jeicrafttree.favorites_empty").getString(),
                    8, listTop, 0xFF99AABB, false);
        } else {
            // Клип списка, чтобы строки не выходили за низ экрана.
            g.enableScissor(0, Math.max(listTop - ROW_H, 24), this.width, listBottom);
            for (int i = 0; i < favs.size(); i++) {
                FavoriteTreeStorage.FavoriteEntry e = favs.get(i);
                int y = listTop + i * ROW_H - scrollY;
                if (y + ROW_H < 0 || y > this.height) {
                    continue;
                }
                // c) Плотная подложка строки (непрозрачная — контент ЧИТАБЕЛЕН,
                // не размыт и не скрыт фоном).
                g.fill(6, y, this.width - 6, y + ROW_H - 2, 0xE0202020);
                g.fill(6, y, this.width - 6, y + 1, 0xFF5A6B8C);
                g.fill(6, y + ROW_H - 3, this.width - 6, y + ROW_H - 2, 0xFF5A6B8C);
                g.fill(6, y, 7, y + ROW_H - 2, 0xFF5A6B8C);
                g.fill(this.width - 7, y, this.width - 6, y + ROW_H - 2, 0xFF5A6B8C);
                // Иконка корня через JEI-рендерер (если рантайм доступен) — иначе g.renderItem.
                ItemStack stack = e.rootStack();
                if (!stack.isEmpty()) {
                    IIngredientRenderer<?> renderer = rendererFor(stack);
                    if (renderer != null) {
                        g.pose().pushPose();
                        g.pose().translate(12f, y + (ROW_H - 16) / 2f - 2, 0);
                        renderWith(g, renderer, stack);
                        g.pose().popPose();
                    } else {
                        g.renderItem(stack, 12, y + 2);
                    }
                }
                // Название белым + статус выполнения (сколько узлов отмечено «Сделано»).
                String name = e.name + (e.count > 1 ? " x" + e.count : "");
                int doneCount = storage.getCompleted(e.id).size();
                String status = doneCount > 0
                        ? Component.translatable("jeicrafttree.done_count", doneCount).getString()
                        : "";
                int nameMaxW = this.width - 2 * BTN_W - BTN_GAP - 8 - 40 - 12 - (status.isEmpty() ? 0 : font.width(status) + 6);
                g.drawString(font, trimToWidth(font, name, Math.max(40, nameMaxW)),
                        34, y + (ROW_H - 9) / 2 - 2, 0xFFFFFFFF, false);
                if (!status.isEmpty()) {
                    g.drawString(font, status, this.width - 2 * BTN_W - BTN_GAP - 8 - font.width(status) - 6,
                            y + (ROW_H - 9) / 2 - 2, 0xFF66FF88, false);
                }
            }
            g.disableScissor();
        }
        // d) Кнопки «Открыть»/«Удалить»/«Назад» и tooltip — последними.
        super.render(g, mouseX, mouseY, partialTick);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void renderWith(GuiGraphics g, IIngredientRenderer renderer, ItemStack stack) {
        renderer.render(g, stack);
    }

    @SuppressWarnings("unchecked")
    private IIngredientRenderer<?> rendererFor(ItemStack stack) {
        if (runtime == null) {
            return null;
        }
        IIngredientType<ItemStack> type = runtime.getIngredientManager()
                .getIngredientTypeChecked(ItemStack.class).orElse(null);
        if (type == null) {
            return null;
        }
        return rendererCache.computeIfAbsent(type,
                t -> runtime.getIngredientManager().getIngredientRenderer(type));
    }

    private static String trimToWidth(net.minecraft.client.gui.Font font, String s, int maxW) {
        if (font.width(s) <= maxW) {
            return s;
        }
        StringBuilder sb = new StringBuilder(s);
        while (sb.length() > 1 && font.width(sb.toString() + "\u2026") > maxW) {
            sb.deleteCharAt(sb.length() - 1);
        }
        return sb + "\u2026";
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        List<FavoriteTreeStorage.FavoriteEntry> favs = storage.getFavorites();
        int contentH = favs.size() * ROW_H;
        int visibleH = this.height - 30 - 26;
        int maxScroll = Math.max(0, contentH - visibleH);
        this.scrollY = (int) Math.max(0, Math.min(maxScroll, this.scrollY - scrollY * ROW_H));
        rebuildRows();
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }
}
