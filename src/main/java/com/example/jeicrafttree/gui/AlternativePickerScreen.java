package com.example.jeicrafttree.gui;

import com.example.jeicrafttree.CraftTreeJeiPlugin;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Список всех вариантов узла дерева крафта (открывается биндом «Все варианты узла», V):
 * варианты предмета из тега и все альтернативные рецепты предмета. Вместо
 * многократного ПКМ по узлу — один экран со списком: иконка, название категории
 * (верстак/машина), строка входов (названия + количество), отметка текущего выбора.
 * При наведении на строку — ВСПЛЫВАЮЩЕЕ ПРЕВЬЮ: сам рецепт, как он рисуется в JEI
 * (IRecipeManager.createRecipeLayoutDrawable → drawRecipe), а если layout получить
 * не удалось — иконки входов с количеством → выход.
 *
 * ЛКМ по строке — выбрать вариант (onPick меняет stackChoice/recipeChoice и
 * пересобирает дерево) и вернуться в дерево. Колесо — прокрутка, Esc — назад.
 */
public class AlternativePickerScreen extends Screen {

    private static final int ROW_H = 24;
    private static final int HEADER_H = 16;
    private static final int LIST_TOP = 30;
    private static final int LIST_BOTTOM_PAD = 20;

    /** Строка списка: либо заголовок секции (header=true), либо выбираемый вариант. */
    public static final class Entry {
        public final ItemStack icon;
        public final String title;
        public final String subtitle;
        public final boolean selected;
        public final boolean header;
        @Nullable
        public final Runnable onPick;
        /** Для превью рецепта при наведении: категория JEI + объект рецепта. */
        @Nullable
        public final mezz.jei.api.recipe.category.IRecipeCategory<?> category;
        @Nullable
        public final Object recipe;
        /** Запасное превью (если layout-превью JEI получить не удалось): входы и выход. */
        public final List<ItemStack> previewInputs;
        public final ItemStack previewOutput;

        public Entry(ItemStack icon, String title, String subtitle, boolean selected,
                     @Nullable Runnable onPick) {
            this(icon, title, subtitle, selected, onPick, null, null, List.of(), ItemStack.EMPTY);
        }

        public Entry(ItemStack icon, String title, String subtitle, boolean selected,
                     @Nullable Runnable onPick,
                     @Nullable mezz.jei.api.recipe.category.IRecipeCategory<?> category,
                     @Nullable Object recipe, List<ItemStack> previewInputs,
                     ItemStack previewOutput) {
            this.icon = icon;
            this.title = title;
            this.subtitle = subtitle;
            this.selected = selected;
            this.header = false;
            this.onPick = onPick;
            this.category = category;
            this.recipe = recipe;
            this.previewInputs = previewInputs == null ? List.of() : List.copyOf(previewInputs);
            this.previewOutput = previewOutput == null ? ItemStack.EMPTY : previewOutput;
        }

        private Entry(Component headerTitle) {
            this.icon = ItemStack.EMPTY;
            this.title = headerTitle.getString();
            this.subtitle = "";
            this.selected = false;
            this.header = true;
            this.onPick = null;
            this.category = null;
            this.recipe = null;
            this.previewInputs = List.of();
            this.previewOutput = ItemStack.EMPTY;
        }

        public static Entry header(Component title) {
            return new Entry(title);
        }

        int height() {
            return header ? HEADER_H : ROW_H;
        }
    }

    private final CraftTreeScreen parent;
    private final ItemStack nodeItem;
    private final List<Entry> entries;
    /** Прокрутка списка в пикселях. */
    private int scroll;
    /** Кэш превью-лейаутов JEI (создаются лениво, при первом наведении на строку). */
    private final Map<Entry, Optional<IRecipeLayoutDrawable<?>>> layoutCache = new HashMap<>();

    public AlternativePickerScreen(CraftTreeScreen parent, ItemStack nodeItem, List<Entry> entries) {
        super(Component.translatable("jeicrafttree.alternatives.title", nodeItem.getHoverName()));
        this.parent = parent;
        this.nodeItem = nodeItem;
        this.entries = List.copyOf(entries);
    }

    private int contentHeight() {
        int h = 0;
        for (Entry e : entries) {
            h += e.height();
        }
        return h;
    }

    private int maxScroll() {
        int visible = this.height - LIST_TOP - LIST_BOTTOM_PAD;
        return Math.max(0, contentHeight() - visible);
    }

    /** Экранная Y-координата строки i (с учётом прокрутки). */
    private int rowY(int i) {
        int y = LIST_TOP - scroll;
        for (int k = 0; k < i; k++) {
            y += entries.get(k).height();
        }
        return y;
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Фон рисуем сами в render() (плотный, чтобы список читался).
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0xE0101010);
        // Заголовок.
        g.drawString(font, title.getString(), 10, 10, 0xFFFFFFFF, false);
        g.drawString(font, Component.translatable("jeicrafttree.alternatives.hint").getString(),
                10, 20, 0xFF99AABB, false);

        int left = 6;
        int right = this.width - 6;
        g.enableScissor(0, LIST_TOP - 2, this.width, this.height - LIST_BOTTOM_PAD);
        int hoverRow = rowAt(mouseY);
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            int y = rowY(i);
            if (y + e.height() < LIST_TOP - 2 || y > this.height) {
                continue;
            }
            if (e.header) {
                g.drawString(font, e.title, left + 2, y + 3, 0xFFE8C87A, false);
                g.fill(left + 2, y + HEADER_H - 2, right, y + HEADER_H - 1, 0xFF3A4458);
                continue;
            }
            boolean hover = i == hoverRow;
            int bg = e.selected ? 0xF02A3242 : (hover ? 0xF0303844 : 0xF01C222E);
            int border = e.selected ? 0xFFE8C87A : (hover ? 0xFFB0C0E0 : 0xFF5A6B8C);
            g.fill(left, y, right, y + ROW_H - 2, bg);
            g.fill(left, y, right, y + 1, border);
            g.fill(left, y + ROW_H - 3, right, y + ROW_H - 2, border);
            g.fill(left, y, left + 1, y + ROW_H - 2, border);
            g.fill(right - 1, y, right, y + ROW_H - 2, border);
            if (!e.icon.isEmpty()) {
                g.renderItem(e.icon, left + 4, y + 3);
            }
            int tx = left + 24;
            int maxW = right - tx - 6 - (e.selected ? 16 : 0);
            g.drawString(font, trimToWidth(font, e.title, maxW), tx, y + 3, 0xFFFFFFFF, false);
            if (!e.subtitle.isEmpty()) {
                g.drawString(font, trimToWidth(font, e.subtitle, maxW), tx, y + 12,
                        0xFF99AABB, false);
            }
            if (e.selected) {
                g.drawString(font, "\u2714", right - 12, y + 6, 0xFF66FF88, false);
            }
        }
        g.disableScissor();
        // Превью выбранного варианта под курсором: сам рецепт как в JEI
        // (IRecipeLayoutDrawable) или, если его не получить — иконки входов с количеством.
        renderPreview(g, hoverRow, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick);
    }

    /** Всплывающее окошко-превью для строки row (если под курсором выбираемый вариант). */
    private void renderPreview(GuiGraphics g, int row, int mouseX, int mouseY) {
        if (row < 0 || row >= entries.size()) {
            return;
        }
        Entry e = entries.get(row);
        if (e.header || e.onPick == null) {
            return;
        }
        // 1) Превью рецепта средствами JEI: тот же layout, что рисуется на экране рецептов.
        IRecipeLayoutDrawable<?> drawable = layoutFor(e);
        if (drawable != null) {
            try {
                var rect = drawable.getRectWithBorder();
                int w = rect.getWidth() + 8;
                int h = rect.getHeight() + 22;
                int px = Math.max(4, this.width - w - 4);
                int py = Math.max(LIST_TOP, Math.min(this.height - h - 4, rowY(row) - 4));
                drawPanel(g, px, py, w, h, e.title);
                drawable.setPosition(px + 4, py + 16);
                drawable.drawRecipe(g, mouseX, mouseY);
                return;
            } catch (Throwable t) {
                // Некоторые категории могут упасть в отрисовке — падаем на запасное превью.
                if (com.example.jeicrafttree.tree.CraftTreeBuilder.DEBUG) {
                    com.example.jeicrafttree.tree.CraftTreeBuilder.LOGGER.warn(
                            "[PICKER] layout preview failed: {}", t.toString());
                }
            }
        }
        // 2) Запасное превью: иконки входов с количеством → выход.
        if (e.previewInputs.isEmpty() && e.previewOutput.isEmpty()) {
            return;
        }
        int n = e.previewInputs.size();
        int w = Math.max(120, 12 + n * 20 + 18 + 20 + 6);
        int h = 22 + 22;
        int px = Math.max(4, this.width - w - 4);
        int py = Math.max(LIST_TOP, Math.min(this.height - h - 4, rowY(row) - 4));
        drawPanel(g, px, py, w, h, e.title);
        int x = px + 6;
        int y = py + 20;
        for (ItemStack s : e.previewInputs) {
            g.renderItem(s, x, y);
            g.renderItemDecorations(font, s, x, y);
            x += 20;
        }
        g.drawString(font, "\u2192", x + 1, y + 4, 0xFF99AABB, false);
        x += 14;
        if (!e.previewOutput.isEmpty()) {
            g.renderItem(e.previewOutput, x, y);
            g.renderItemDecorations(font, e.previewOutput, x, y);
        }
    }

    /** Панель поп-апа: фон, рамка, заголовок. */
    private void drawPanel(GuiGraphics g, int x, int y, int w, int h, String title) {
        g.fill(x, y, x + w, y + h, 0xF8101418);
        g.fill(x, y, x + w, y + 1, 0xFFE8C87A);
        g.fill(x, y + h - 1, x + w, y + h, 0xFFE8C87A);
        g.fill(x, y, x + 1, y + h, 0xFFE8C87A);
        g.fill(x + w - 1, y, x + w, y + h, 0xFFE8C87A);
        g.drawString(font, trimToWidth(font, title, w - 8), x + 4, y + 4, 0xFFFFFFFF, false);
    }

    /** Лениво создаёт и кэширует JEI-лейаут рецепта для строки (при первом наведении). */
    @Nullable
    private IRecipeLayoutDrawable<?> layoutFor(Entry e) {
        if (e.category == null || e.recipe == null) {
            return null;
        }
        Optional<IRecipeLayoutDrawable<?>> cached = layoutCache.get(e);
        if (cached == null) {
            cached = Optional.empty();
            IJeiRuntime rt = CraftTreeJeiPlugin.runtime;
            if (rt != null) {
                try {
                    cached = createLayout(rt, e);
                } catch (Throwable ignore) {
                    cached = Optional.empty();
                }
            }
            layoutCache.put(e, cached);
        }
        return cached.orElse(null);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Optional<IRecipeLayoutDrawable<?>> createLayout(IJeiRuntime rt, Entry e) {
        // IRecipeManager.createRecipeLayoutDrawable(IRecipeCategory<T>, T, IFocusGroup)
        // — JAR JEI 19.64.0.455 (IRecipeManager.java:153): тот же drawable, что JEI рисует на своём экране.
        return (Optional) rt.getRecipeManager().createRecipeLayoutDrawable(
                (mezz.jei.api.recipe.category.IRecipeCategory) e.category, e.recipe,
                mezz.jei.library.focus.FocusGroup.EMPTY);
    }

    /** Индекс строки под курсором (-1 — нет). */
    private int rowAt(double mouseY) {
        if (mouseY < LIST_TOP - 2 || mouseY > this.height - LIST_BOTTOM_PAD) {
            return -1;
        }
        int y = LIST_TOP - scroll;
        for (int i = 0; i < entries.size(); i++) {
            int h = entries.get(i).height();
            if (mouseY >= y && mouseY < y + h) {
                return entries.get(i).header ? -1 : i;
            }
            y += h;
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int row = rowAt(mouseY);
            if (row >= 0) {
                Entry e = entries.get(row);
                if (e.onPick != null) {
                    e.onPick.run();
                    onClose();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = (int) Math.max(0, Math.min(maxScroll(), scroll - scrollY * ROW_H));
        return true;
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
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
}
