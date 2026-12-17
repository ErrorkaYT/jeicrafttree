package com.example.jeicrafttree.gui;

import com.example.jeicrafttree.tree.Totals;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Отдельное окно со списком необходимых ресурсов (плоская сетка из Totals):
 * иконка предмета + «xN» (жёлтым) + имя; БЕЗ узлов, линий и дерева.
 * Кнопка «Назад» (левый верхний угол) возвращает на родительский экран
 * (RecipeTreeScreen), сохраняя его состояние.
 *
 * Для ТЕГОВЫХ ресурсов иконка — представитель (выбранный вариант, Totals.meta.icon),
 * подпись — имя из meta; количество суммируется как в Totals (одна строка на тег).
 * Вертикальный скролл — колесом мыши, если ресурсов много.
 */
public class TotalCostScreen extends Screen {

    private static final int ROW_H = 24;
    private static final int TOP = 46;         // ниже заголовка
    private static final int BOTTOM = 8;
    private static final int COL_GAP = 10;

    private final Screen parent;
    private final Totals totals;
    /** Снимок «что уже есть» (инвентарь / контейнер / ME-сеть) — для остатка «→K» в списке. */
    private final com.example.jeicrafttree.tree.AvailableItems available;
    private Button backButton;
    private int scrollY;
    /** Высота контента (обе секции) в пикселях — для clamp скролла. */
    private int contentH;
    private static final int SECTION_GAP = 10; // зазор между секциями

    public TotalCostScreen(Screen parent, Totals totals) {
        this(parent, totals, com.example.jeicrafttree.tree.AvailableItems.empty());
    }

    public TotalCostScreen(Screen parent, Totals totals,
                           com.example.jeicrafttree.tree.AvailableItems available) {
        super(Component.translatable("jeicrafttree.resources_title"));
        this.parent = parent;
        this.totals = totals;
        this.available = available == null
                ? com.example.jeicrafttree.tree.AvailableItems.empty() : available;
    }

    @Override
    protected void init() {
        // Кнопка «Назад» — левый верхний угол ( gui.back — ванильный ключ ).
        backButton = addRenderableWidget(Button.builder(Component.translatable("gui.back"),
                        b -> onClose())
                .bounds(8, 8, 60, 20).build());
    }

    /** Фон рисуем сами: super.render не должен закрашивать panorama/размытием. */
    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // a) Тёмный полупрозрачный фон (как в RecipeTreeScreen).
        g.fillGradient(0, 0, this.width, this.height, 0xC8000000, 0xE0000000);

        // b) Заголовок — вправо от кнопки «Назад».
        int titleX = backButton.getX() + backButton.getWidth() + 12;
        g.drawString(font, trimToWidth(font, title.getString(),
                this.width - titleX - 8), titleX, 12, 0xFFFFFFFF, false);

        // c) ДВЕ секции с одним скроллом:
        //    1) «Необходимые ресурсы (итого к добыче)» — totals.base;
        //    2) «Излишки:» — totals.surplus (или «Излишки: нет»);
        //    обе — сетка иконка + xN + имя; данные об излишках приходят в том же
        //    Totals, что и базовые ресурсы (Totals.surplus считается на дереве).
        List<Map.Entry<ResourceLocation, Long>> entries =
                new ArrayList<>(totals.base.entrySet());
        List<Map.Entry<ResourceLocation, Long>> surplus =
                new ArrayList<>(totals.surplus.entrySet());
        int contentTop = TOP;
        int contentBottom = this.height - BOTTOM;

        int cellW = Math.min(220, Math.max(90, (this.width - 24 + COL_GAP) / Math.max(1,
                Math.min(4, Math.max(1, (this.width - 24) / 150)))) + COL_GAP);
        int cols = Math.max(1, (this.width - 16) / cellW);
        final int headerH = 16;
        int rows1 = entries.isEmpty() ? 1 : (entries.size() + cols - 1) / cols;
        int rows2 = surplus.size() <= 1 ? 1 : (surplus.size() + cols - 1) / cols;
        // Высота контента: заголовок1 + сетка1 + зазор + заголовок2 + сетка2.
        contentH = headerH + rows1 * ROW_H + SECTION_GAP + headerH + rows2 * ROW_H;
        int visibleH = contentBottom - contentTop;
        int maxScroll = Math.max(0, contentH - visibleH);
        scrollY = Math.max(0, Math.min(scrollY, maxScroll));

        g.enableScissor(0, contentTop, this.width, contentBottom);
        int y0 = contentTop - scrollY; // «ноль» контента с учётом прокрутки

        // --- Секция 1: необходимые ресурсы ---
        g.drawString(font, trimToWidth(font, Component.translatable("jeicrafttree.required_total")
                .getString(), 400), 12, y0 + 2, 0xFFFFFFFF, false);
        if (entries.isEmpty()) {
            g.drawString(font, Component.translatable("jeicrafttree.no_resources").getString(),
                    12, y0 + headerH + 4, 0xFF99AABB, false);
        } else {
            drawEntryGrid(g, entries, totals, cols, cellW, 12, y0 + headerH, contentTop, contentBottom, true);
        }

        // --- Секция 2: излишки ---
        int y1 = y0 + headerH + rows1 * ROW_H + SECTION_GAP;
        if (surplus.isEmpty()) {
            g.drawString(font, Component.translatable("jeicrafttree.surplus_empty").getString(),
                    12, y1 + 2, 0xFF88CC88, false);
        } else {
            g.drawString(font, trimToWidth(font, Component.translatable("jeicrafttree.surplus_section")
                    .getString(), 400), 12, y1 + 2, 0xFFFFFFFF, false);
            drawEntryGrid(g, surplus, totals, cols, cellW, 12, y1 + headerH, contentTop, contentBottom, false);
        }
        g.disableScissor();

        // d) Кнопки (виджет «Назад») и tooltip — последними.
        super.render(g, mouseX, mouseY, partialTick);
    }

    /** Сетка «иконка + xN + имя» в несколько колонок; клип по видимой области. */
    private void drawEntryGrid(GuiGraphics g, List<Map.Entry<ResourceLocation, Long>> entries,
                               Totals totals, int cols, int cellW, int x0,
                               int listTop, int clipTop, int clipBottom, boolean showRemaining) {
        for (int idx = 0; idx < entries.size(); idx++) {
            int r = idx / cols;
            int y = listTop + r * ROW_H;
            if (y + ROW_H < clipTop || y > clipBottom) {
                continue; // строка вне видимой области
            }
            int x = x0 + (idx % cols) * cellW;
            Map.Entry<ResourceLocation, Long> e = entries.get(idx);
            Totals.Meta meta = totals.meta.get(e.getKey());
            ItemStack st = (meta != null && meta.icon() != null) ? meta.icon() : iconFor(e.getKey());
            if (st != null) {
                g.renderItem(st, x, y + (ROW_H - 16) / 2);
            }
            String amt = "x" + e.getValue();
            int textY = y + (ROW_H - 9) / 2;
            // Количество — жёлтым/оранжевым акцентом; имя — светлым (локализованное, не ID).
            g.drawString(font, amt, x + 20, textY, 0xFFFFE08A, false);
            int tx = x + 20 + font.width(amt);
            // Счётчик «осталось добыть» (только для необходимых ресурсов):
            // «→K» — ещё нужно K шт, «✔» — уже хватает.
            if (showRemaining) {
                long have = available.have(e.getKey());
                if (have > 0) {
                    long left = Math.max(0, e.getValue() - have);
                    String tail = left > 0 ? "\u2192" + left : "\u2714";
                    g.drawString(font, tail, tx, textY, left > 0 ? 0xFF88CCFF : 0xFF66FF88, false);
                    tx += font.width(tail);
                }
            }
            tx += 6;
            String name = meta != null && meta.name() != null
                    ? meta.name().getString()
                    : (st != null ? st.getHoverName().getString() : e.getKey().toString());
            g.drawString(font, trimToWidth(font, name, x + cellW - tx - 10),
                    tx, textY, 0xFFDDDDDD, false);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int step = (int) (scrollY * ROW_H);
        this.scrollY += step;
        if (this.scrollY < 0) {
            this.scrollY = 0;
        }
        // Clamp по фактической высоте контента (обе секции), считается в render().
        int maxScroll = Math.max(0, contentH - (this.height - TOP - BOTTOM));
        if (this.scrollY > maxScroll) {
            this.scrollY = maxScroll;
        }
        return true;
    }

    /** Стек предмета по registry id (для нетеговых строк). */
    private ItemStack iconFor(ResourceLocation id) {
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == Items.AIR) {
            return null;
        }
        return item.getDefaultInstance();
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
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        // Возврат на родительский экран (дерево сохраняет состояние).
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }
}
