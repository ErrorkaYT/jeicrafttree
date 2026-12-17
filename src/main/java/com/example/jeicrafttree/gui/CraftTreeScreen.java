package com.example.jeicrafttree.gui;

import com.example.jeicrafttree.CraftTree;
import com.example.jeicrafttree.client.ModKeyMappings;
import com.example.jeicrafttree.config.FavoriteTreeStorage;
import com.example.jeicrafttree.tree.CraftNode;
import com.example.jeicrafttree.tree.CraftTreeBuilder;
import com.example.jeicrafttree.tree.IngKey;
import com.example.jeicrafttree.tree.Totals;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.api.runtime.IRecipesGui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Интерактивное дерево крафта (референс — EMI): дерево сверху вниз, узел = рамка
 * (иконка типа рецепта + иконка предмета + «xN» + стрелка сворачивания), связи —
 * белые 2px-линии, внизу — отдельная панель «Общая стоимость» (только листья,
 * агрегация по Item).
 *
 * Вызовы JEI, подтверждённые по приложенному JAR:
 *  - IIngredientManager.getIngredientRenderer(IIngredientType);
 *  - IJeiRuntime.getIngredientManager().
 * Остальное (GuiGraphics, Screen, Button) — стандартный NeoForge/ванильный клиент API.
 */
public class CraftTreeScreen extends Screen {

    private static final int NODE_W = 186; // шире: имена вроде «Железный слиток» без обрезания
    private static final int NODE_H = 46;
    private static final int H_GAP = 26;
    private static final int V_GAP = 64;
    private static final int COL_W = NODE_W + H_GAP;
    private static final int ROW_H = NODE_H + V_GAP;
    private static final int LINE_COLOR = 0xFFFFFFFF; // белые 2px-линии, как в референсе EMI
    /** Нижняя граница зума: большие деревья HBM (100+ колонок) видны целиком только при ~0.02. */
    private static final float MIN_SCALE = 0.02f;


    private final IJeiRuntime runtime;
    private final ItemStack target;
    private final Screen parent;
    private final CraftTreeBuilder builder;
    private final Totals totals = new Totals();
    /** IngKey -> индекс выбранного варианта РЕЦЕПТА (ПКМ). */
    private final Map<IngKey, Integer> recipeChoice = new HashMap<>();
    /** IngKey -> индекс выбранного варианта ПРЕДМЕТА из тега (ПКМ). */
    private final Map<IngKey, Integer> stackChoice = new HashMap<>();
    /** Предметы, помеченные «основными» (сырьевыми): Shift+ПКМ по узлу.
     *  Для них builder не ищет рецепт и не создаёт детей — узел становится листом
     *  и его количество попадает в Totals/Surplus как есть. Восстанавливаются из
     *  FavoriteTreeStorage, если дерево в избранном. */
    private final Set<IngKey> rawMarks = new HashSet<>();
    /** Кэш рендереров ингредиентов, чтобы не дёргать JEI каждый кадр. */
    private final Map<IIngredientType<?>, IIngredientRenderer<?>> rendererCache = new HashMap<>();

    private CraftNode root;
    // Камера: мировые координаты левого-верхнего угла viewport.
    private double camX = 0;
    private double camY = 0;
    private float scale = 1f;
    /** Лаконический фокус-фабрик JEI (mezz.jei.library.focus.FocusFactory(IIngredientManager)
     *  — класс есть в приложенном JAR; используется JEI-ом же для фокусов). */
    private mezz.jei.library.focus.FocusFactory focusFactory;

    private Button backButton;
    private CraftNode hovered;
    private final List<CraftNode> drawList = new ArrayList<>();

    /** Активный экземпляр экрана — для биндов F/X/R из ClientEvents. */
    public static CraftTreeScreen active;
    /** Id дерева в FavoriteTreeStorage (хэш корня). */
    private final String treeId;
    /** Отметки «Сделано» этого дерева (по treeId; перечитываются каждый кадр). */
    private Set<String> doneIds = Set.of();
    /** Экранный Rect панели «Итого к добыче» — хит-тест: клик не проходит сквозь панель. */
    private int totalsX = -1, totalsY = -1, totalsW, totalsH;
    /** Экранный Rect кнопки-лупы «Открыть список ресурсов» (внутри панели итогов). */
    private int totalListX = -1, totalListY = -1, totalListW, totalListH;
    /** Звезда «В избранное» (верхний правый угол). */
    private static final int STAR_SIZE = 16;
    /** Логотип мода (иконка 16x16): дерево + сетка крафта + лупа. */
    private static final ResourceLocation MOD_LOGO_ICON =
            ResourceLocation.fromNamespaceAndPath("jeicrafttree", "textures/gui/logo_icon.png");
    private int starX = -1, starY = -1;

    /** Свёрнута ли панель «Излишки» (по умолчанию свёрнута — заголовок-кнопка). */
    private boolean showLeftovers;
    /** Прокрутка списка излишек (в строках сетки). */
    private int leftoverScroll;
    /** Экранные Rect панели «Излишки» из последнего кадра (заголовок + окно) для хит-теста. */
    private int loHeaderX = -1, loHeaderY = -1, loHeaderW, loHeaderH;
    private int loWinX = -1, loWinY = -1, loWinW, loWinH;

    /** Рецепт, с которого открыто дерево (кнопка в JEI): категория + объект рецепта.
     *  Если заданы — КОРЕНЬ показывает именно этот рецепт (а не первый по приоритету):
     *  «под каким вариантом/верстаком зашёл — тот и выбран». null — вариант по умолчанию. */
    @Nullable
    private final mezz.jei.api.recipe.category.IRecipeCategory<?> seedCategory;
    @Nullable
    private final Object seedRecipe;
    /** Камера выставлена один раз (при первом init): возврат из списка вариантов / из JEI
     *  пересоздаёт экран (setScreen → init), и без флага масштаб/сдвиг сбрасывались бы. */
    private boolean cameraInitialized;
    /** Seed корневого рецепта применён ОДИН раз: init() вызывается повторно при возврате
     *  из списка вариантов / из JEI, и без флага seed перезаписывал бы выбор игрока. */
    private boolean seedApplied;

    public CraftTreeScreen(IJeiRuntime runtime, ItemStack target, Screen parent) {
        this(runtime, target, parent, null, null);
    }

    public CraftTreeScreen(IJeiRuntime runtime, ItemStack target, Screen parent,
                           @Nullable mezz.jei.api.recipe.category.IRecipeCategory<?> seedCategory,
                           @Nullable Object seedRecipe) {
        super(Component.translatable("jeicrafttree.title", target.getHoverName()));
        this.runtime = runtime;
        this.target = target;
        this.parent = parent;
        this.builder = new CraftTreeBuilder(runtime);
        this.treeId = FavoriteTreeStorage.treeId(target);
        this.seedCategory = seedCategory;
        this.seedRecipe = seedRecipe;
    }

    public static void open(Minecraft mc, IJeiRuntime runtime, ItemStack stack, Screen parent) {
        mc.setScreen(new CraftTreeScreen(runtime, stack, parent));
    }

    /**
     * Если дерево открыто с конкретной страницы рецепта JEI — ставим корню ИМЕННО
     * этот рецепт (индекс в recipeAlternatives). Иначе корень берёт вариант по
     * приоритету (плавка → крафт → машины, ваниль прежде модовых).
     */
    private void seedRootRecipe() {
        if (seedApplied || seedRecipe == null || seedCategory == null) {
            return;
        }
        seedApplied = true;
        Integer idx = builder.indexOfCandidate(IngKey.of(target), seedCategory, seedRecipe);
        if (idx != null && idx >= 0) {
            recipeChoice.put(IngKey.of(target), idx);
        }
    }

    @Override
    protected void init() {
        active = this;
        loadRawMarks();
        // Снимок «что уже есть»: инвентарь игрока + открытый контейнер (если дерево
        // открыто из его меню, в т.ч. через экран рецептов JEI) + ME-сеть AE2.
        available = com.example.jeicrafttree.tree.AvailableItems.snapshot(this.minecraft, this.parent);
        seedRootRecipe();
        rebuild();
        // Шапка: заголовок + ПЕРЕНОСИМАЯ подсказка (раньше она обрезалась «…» —
        // на узком окне терялся хвост, начиная с Shift+ЛКМ). clipTop — нижняя
        // граница шапки (под неё сдвигается и корень).
        int oldClipTop = clipTop;
        layoutHeader();
        if (cameraInitialized && clipTop != oldClipTop) {
            // окно изменило размер → число строк подсказки изменилось: сдвигаем вид,
            // чтобы корень остался там же относительно шапки
            camY += (clipTop - oldClipTop) / (double) scale;
        }
        if (!cameraInitialized) {
            cameraInitialized = true;
            initCamera();
        }
        // Кнопка «Назад» — левый верхний угол с отступом 8px: НЕ перекрывает заголовок.
        backButton = addRenderableWidget(Button.builder(Component.translatable("gui.back"),
                        b -> this.onClose())
                .bounds(8, 8, 60, 20).build());
        starX = this.width - STAR_SIZE - 10;
        starY = 8;
    }

    /**
     * Начальная камера (один раз, см. cameraInitialized): масштаб 1:1 — КОРЕНЬ
     * (результат) крупно по центру под шапкой. Раньше было «вписать всё дерево»
     * (у HBM до 0.02 — узлы 4 px, читать невозможно). Отдалить — колесо мыши
     * (MIN_SCALE..2.5), вернуть этот вид — бинд RESET_CAMERA (C).
     */
    private void initCamera() {
        scale = 1f;
        // Горизонтальная привязка. Экранная координата = (x − camX) * scale.
        // Центрируем КОРЕНЬ. Раньше здесь стоял МИНУС (−(root.x − center)):
        // корень уезжал в 2*root.x − center, и у больших деревьев HBM (root.x ≈
        // 6300–11000 px) вся отрисовка оказывалась за правым краем — итоги есть,
        // узлов не видно.
        if (root != null) {
            double centerWorldX = root.x + NODE_W / 2.0;
            camX = centerWorldX - this.width / (2.0 * scale);
        } else {
            camX = 0;
        }
        // camY: root.y = 0, но сверху шапка (clipTop), поэтому поднимаем вид так,
        // чтобы строка корня шла с y = clipTop + 12 и не срезалась scissor-ом.
        camY = root != null ? root.y - (this.clipTop + 12.0) / scale : 0;
    }

    /** X начала текста шапки: кнопка «Назад» (8..68) + 12. */
    private static final int HEADER_TEXT_X = 80;
    /** Масштаб шрифта подсказки и высота её строки (в масштабированных px). */
    private static final float HINT_SCALE = 0.8f;
    private static final int HINT_LINE = 9;
    /** Строки подсказки в шапке (перенос по ширине окна; считается в init). */
    private List<String> hintLines = List.of();
    /** Нижняя граница шапки (px): ниже неё начинается рабочая область дерева (scissor). */
    private int clipTop = 44;

    /**
     * Разбивает подсказку шапки на строки по ширине окна (жадный перенос по словам)
     * и считает высоту шапки (clipTop). Раньше подсказка была одной строкой и
     * обрезалась «…»: на ширине 480 px не влезал уже «Shift+ЛКМ», а всё что дальше —
     * вообще не было видно.
     */
    private void layoutHeader() {
        int maxW = (int) ((this.width - HEADER_TEXT_X - 8) / HINT_SCALE);
        hintLines = List.copyOf(wrapText(font,
                Component.translatable("jeicrafttree.hint").getString(), maxW));
        // Шапка: заголовок (y=12..21), подсказка с y=26 шагом HINT_LINE*HINT_SCALE.
        int bottom = (int) Math.ceil(26 + hintLines.size() * HINT_LINE * HINT_SCALE + 4);
        clipTop = Math.max(44, bottom);
    }

    /** Бинд «вернуть камеру»: тот же вид, что при входе в дерево. */
    public void resetCamera() {
        initCamera();
    }

    /**
     * Клавиши экрана. ВАЖНО: KeyMapping.consumeClick() ВНУТРИ ЭКРАНА НЕ РАБОТАЕТ —
     * ванильный KeyboardHandler.keyPress вызывает KeyMapping.click(...) только при
     * screen == null (flag4 = minecraft.screen == null), поэтому в InputEvent.Key
     * clickCount всегда 0 и F/X/R/V молчали. Сравниваем бинды напрямую через
     * KeyMapping.matches(keyCode, scanCode) (учитывает переназначение в «Управлении»).
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (ModKeyMappings.TOGGLE_FAVORITE.matches(keyCode, scanCode)) {
            toggleFavorite();
            return true;
        }
        if (ModKeyMappings.TOGGLE_NODE_DONE.matches(keyCode, scanCode)) {
            toggleNodeDoneUnderMouse();
            return true;
        }
        if (ModKeyMappings.OPEN_ALTERNATIVES.matches(keyCode, scanCode)) {
            openAlternativesUnderMouse();
            return true;
        }
        if (ModKeyMappings.RESET_CAMERA.matches(keyCode, scanCode)) {
            resetCamera();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (active == this) {
            active = null;
        }
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }

    /** Фон рисуем сами в render() (тёмный градиент): super.render не должен
     *  закрашивать panorama/размытием, когда вызывается ПОСЛЕ панелей. */
    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    /**
     * Восстановить сохранённое состояние избранного дерева: отметки «основной»
     * (сырьё) и ВЫБРАННЫЕ ВАРИАНТЫ (рецепты — ПКМ/V, варианты предмета из тега).
     * Вызывается в init() ДО seedRootRecipe(): выбор с конкретной страницы JEI
     * (seed) перекрывает только корень, остальные сохранённые выборы остаются.
     */
    private void loadRawMarks() {
        rawMarks.clear();
        recipeChoice.clear();
        stackChoice.clear();
        if (!FavoriteTreeStorage.get().isFavorite(treeId)) {
            return;
        }
        for (String id : FavoriteTreeStorage.get().getRawNodes(treeId)) {
            try {
                rawMarks.add(new IngKey(ResourceLocation.parse(id)));
            } catch (Throwable ignore) {
                // Битый id в favorites.json — пропускаем, клиент не роняем.
            }
        }
        for (Map.Entry<String, Integer> e : FavoriteTreeStorage.get().getRecipeChoices(treeId).entrySet()) {
            try {
                recipeChoice.put(new IngKey(ResourceLocation.parse(e.getKey())), e.getValue());
            } catch (Throwable ignore) {
                // Битый id — пропускаем
            }
        }
        for (Map.Entry<String, Integer> e : FavoriteTreeStorage.get().getStackChoices(treeId).entrySet()) {
            try {
                stackChoice.put(new IngKey(ResourceLocation.parse(e.getKey())), e.getValue());
            } catch (Throwable ignore) {
                // Битый id — пропускаем
            }
        }
    }

    /**
     * Сохранить выбор варианта у узла в избранное (только если дерево в избранном).
     * Пишутся оба выбора для ключа: рецепт (по node.key) и вариант предмета
     * (по node.groupKey — именно им ключуется stackChoice в expand/cycleAlternative).
     */
    private void persistChoice(CraftNode node) {
        if (node == null || !FavoriteTreeStorage.get().isFavorite(treeId)) {
            return;
        }
        Integer r = recipeChoice.get(node.key);
        if (r != null) {
            FavoriteTreeStorage.get().setRecipeChoice(treeId, node.key.id(), r);
        }
        Integer s = stackChoice.get(node.groupKey);
        if (s != null) {
            FavoriteTreeStorage.get().setStackChoice(treeId, node.groupKey.id(), s);
        }
    }

    /** Сохранить в избранное ВСЁ текущее состояние дерева (при добавлении в избранное):
     *  отметки «основной» и выбранные варианты (рецепты + варианты предметов). */
    private void persistAllState() {
        FavoriteTreeStorage st = FavoriteTreeStorage.get();
        for (IngKey k : rawMarks) {
            st.markRaw(treeId, k.id(), true);
        }
        for (Map.Entry<IngKey, Integer> e : recipeChoice.entrySet()) {
            st.setRecipeChoice(treeId, e.getKey().id(), e.getValue());
        }
        for (Map.Entry<IngKey, Integer> e : stackChoice.entrySet()) {
            st.setStackChoice(treeId, e.getKey().id(), e.getValue());
        }
    }

    private void rebuild() {
        root = builder.build(target, totals, recipeChoice, stackChoice, rawMarks);
        relayout();
        // Консольная проверка структуры (Бочка / Железная руда и т.п.).
        CraftTreeBuilder.dumpTree(root, totals, target);
    }

    /** Только пересчёт layout (ЛКМ-свёртывание): дерево и Totals НЕ пересобираются —
     *  «Итого к добыче» не пропадает и не меняется при сворачивании ветвей. */
    private void relayout() {
        layout(root, 0);
        placeX(root, 0);
    }

    // ---------- раскладка ----------

    /** Возвращает ширину поддерева в «колонках» (числу листьев). */
    private int layout(CraftNode node, int depth) {
        node.depth = depth;
        node.y = depth * ROW_H;
        if (!node.expanded || node.children.isEmpty()) {
            node.subtreeSlots = 1;
            return 1;
        }
        int slots = 0;
        for (CraftNode c : node.children) {
            slots += layout(c, depth + 1);
        }
        node.subtreeSlots = Math.max(1, slots);
        return node.subtreeSlots;
    }

    /** Проставляет абсолютные X, рекурсивно, от левого края left. */
    private void placeX(CraftNode node, int left) {
        if (!node.expanded || node.children.isEmpty()) {
            node.x = left + (node.subtreeSlots * COL_W - COL_W) / 2;
            return;
        }
        int cursor = left;
        for (CraftNode c : node.children) {
            placeX(c, cursor);
            cursor += c.subtreeSlots * COL_W;
        }
        CraftNode first = node.children.get(0);
        CraftNode last = node.children.get(node.children.size() - 1);
        node.x = (first.x + last.x) / 2f;
    }

    // ---------- рендер ----------

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partial) {
        // 1) Фон + заголовок/подсказки/звезда (верх экрана — scissor дерева его не трогает).
        g.fillGradient(0, 0, this.width, this.height, 0xC8000000, 0xE0000000);
        renderHeader(g, mouseX, mouseY);

        drawList.clear();
        hovered = null;
        // Отметки «Сделано» — из FavoriteTreeStorage (сохраняются между перезапусками).
        doneIds = FavoriteTreeStorage.get().getCompleted(treeId);
        // Если отметки «Сделано» изменились (первое восстановление после открытия,
        // перестройка дерева после ПКМ-циклирования) — пересчитываем Totals/Surplus:
        // выполненные ветки не должны учитываться в «Итого к добыче» и «Излишках».
        if (refreshDoneFlags(root)) {
            CraftTreeBuilder.recalculateTotals(root, totals);
        }
        collectVisible(root, mouseX, mouseY);

        // Рамка панели «Итого к добыче» — ОДИН раз за кадр (нужна для панелей и
        // хит-теста). ГЛОБАЛЬНОГО среза по panelY БОЛЬШЕ НЕТ: рабочее пространство
        // дерева — от y = 44 (ниже заголовка) до height - 8, без горизонтального
        // отсечения по панели. Бейдж «Излишки» и панель «Итого к добыче» рисуются
        // ПОВЕРХ дерева непрозрачным фоном (0xF0181818) и перекрывают только то,
        // что реально попадает в их прямоугольники; узлы правее/выше панелей
        // остаются полностью видимыми и кликабельными.
        TotalsLayout layout = totalsLayout();
        int clipTop = this.clipTop; // ниже заголовка/подсказок (см. layoutHeader)
        int clipBottom = this.height - 8;

        // ВАЖНО: дерево рисуется на z=0! В 1.21.1 GuiGraphics.renderItem всегда
        // добавляет pose translate(…, 150) (исходник: renderItemInternal), т.е.
        // иконка узла лежит на z = tree_z + 150. Если поднять дерево на z=100,
        // его иконки (z=250) окажутся ПЕРЕД панелью «Итого к добыче» (z=100)
        // при depth-тесте GUI — иконки всплывут поверх панели, даже с flush().
        g.pose().pushPose();
        g.pose().scale(scale, scale, 1f);
        g.pose().translate((float) -camX, (float) -camY, 0f);

        // Scissor только по рабочей области (сверху ниже заголовка, снизу до
        // height - 8) — НЕ по panelY на всю ширину.
        g.enableScissor(0, clipTop, this.width, clipBottom);

        // Соединительные линии: 2px белые — вертикаль вниз от родителя,
        // горизонтальная перекладина, вертикали к каждому ребёнку (как в EMI).
        for (CraftNode n : drawList) {
            if (n.children.isEmpty() || !n.expanded) {
                continue;
            }
            int px = (int) n.x + NODE_W / 2;
            int py = (int) n.y + NODE_H;
            for (CraftNode c : n.children) {
                int cx = (int) c.x + NODE_W / 2;
                int cy = (int) c.y;
                int midY = (py + cy) / 2;
                g.fill(px - 1, py, px + 1, midY, LINE_COLOR);
                g.fill(Math.min(px, cx), midY, Math.max(px, cx) + 1, midY + 2, LINE_COLOR);
                g.fill(cx - 1, midY, cx + 1, cy, LINE_COLOR);
            }
        }
        for (CraftNode n : drawList) {
            renderNode(g, n);
        }

        g.disableScissor();
        g.pose().popPose();

        // d) ЯВНЫЙ flush: все ПРЕДМЕТЫ узлов (renderItem в renderNode — другой
        // RenderType-буфер, чем fill/drawString) гарантированно отрисовываются
        // ДО панелей — иначе они всплывают поверх панели «Итого к добыче» в конце кадра.
        g.flush();

        // 3) Бейдж «Излишки» + панель «Итого к добыче» — ПОВЕРХ ВСЕГО дерева.
        // Z-СЛОИ (depth-тест GUI активен; порядок отрисовки важен, но depth решает):
        //   дерево: fill/линии z=0, его предметы z=150 (renderItem +150);
        //   панели: fill/текст z=200 (> 150 — панель ПЕРЕКРЫВАЕТ иконки узлов),
        //           их предметы z=350;
        //   тултипы ванили z=400 — поверх всего.
        // Порядок строгий: после этого блока в render() БОЛЬШЕ нет ни drawNode,
        // ни renderItem узлов, ни линий — отрисовка узлов закончена на шаге (c).
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 200f);
        drawTotalCost(g, mouseX, mouseY, layout);   // фон 0xFF181818, рамка, заголовок, лупа, чипы
        // g) flush — предметы панели (иконки ресурсов) ложатся ПОВЕРХ её фона.
        g.flush();
        renderLeftoversPanel(g);                    // бейдж «Излишки…» над итогами (0xFF181818)
        g.flush();
        g.pose().popPose();
        // Клик/наведение не должно проходить СКВОЗЬ панель.
        if (overPanel(mouseX, mouseY, layout)) {
            hovered = null;
        }

        // 4) Ванильный рендер (виджеты — кнопка «Назад») и tooltip узла — последними.
        super.render(g, mouseX, mouseY, partial);
        if (hovered != null) {
            renderTooltip(g, mouseX, mouseY, hovered);
        }
    }

    /** Курсор над любой панелью (итоги / излишки / звезда)? */
    private boolean overPanel(double mouseX, double mouseY, TotalsLayout layout) {
        if (mouseX >= layout.x() - 2 && mouseX <= layout.x() + layout.w() + 2
                && mouseY >= layout.y() - 2 && mouseY <= layout.y() + layout.h() + 2) {
            return true;
        }
        if (loHeaderX >= 0 && mouseX >= loHeaderX && mouseX <= loHeaderX + loHeaderW
                && mouseY >= loHeaderY && mouseY <= loHeaderY + loHeaderH) {
            return true;
        }
        if (showLeftovers && loWinX >= 0 && mouseX >= loWinX && mouseX <= loWinX + loWinW
                && mouseY >= loWinY && mouseY <= loWinY + loWinH) {
            return true;
        }
        return mouseX >= starX - 2 && mouseX <= starX + STAR_SIZE + 2
                && mouseY >= starY - 2 && mouseY <= starY + STAR_SIZE + 2;
    }

    /** Проставляет node.done по сохранённым отметкам «Сделано».
     *  @return true, если у хотя бы одного узла флаг изменился — тогда нужно
     *  пересчитать Totals (открытое дерево с сохранёнными отметками). */
    private boolean refreshDoneFlags(CraftNode node) {
        if (node == null) {
            return false;
        }
        boolean stored = doneIds.contains(nodeDoneId(node));
        boolean changed = node.done != stored;
        node.done = stored;
        for (CraftNode c : node.children) {
            if (refreshDoneFlags(c)) {
                changed = true;
            }
        }
        return changed;
    }

    /** nodeId = recipeId + "|" + outputItemId + "|" + pathHash (по ТЗ; pathHash — хэш цепочки предметов от корня). */
    private String nodeDoneId(CraftNode node) {
        String recipeId = node.chosen != null ? node.chosen.sourceId() : "leaf";
        StringBuilder path = new StringBuilder();
        for (CraftNode n = node; n != null; n = n.parent) {
            path.insert(0, n.key.id().toString() + ">");
        }
        return recipeId + "|" + node.key.id() + "|" + Integer.toHexString(path.toString().hashCode());
    }

    /** F-бинд: переключить отметку «Сделано» у узла под курсором. */
    public void toggleNodeDoneUnderMouse() {
        if (hovered != null) {
            toggleNodeDone(hovered);
        }
    }

    /** V-бинд: открыть СПИСОК всех вариантов у узла под курсором (вместо многократного ПКМ). */
    public void openAlternativesUnderMouse() {
        if (hovered != null) {
            openAlternatives(hovered);
        }
    }

    private void openAlternatives(CraftNode node) {
        if (node == null || this.minecraft == null) {
            return;
        }
        List<AlternativePickerScreen.Entry> entries = new ArrayList<>();
        // 1) Варианты ПРЕДМЕТА (тег развёрнут в список стеков).
        if (node.alternatives.size() > 1) {
            entries.add(AlternativePickerScreen.Entry.header(
                    Component.translatable("jeicrafttree.alternatives.items")));
            int cur = stackChoice.getOrDefault(node.groupKey, 0);
            for (int i = 0; i < node.alternatives.size(); i++) {
                ItemStack s = node.alternatives.get(i);
                if (s == null || s.isEmpty()) {
                    continue;
                }
                final int idx = i;
                entries.add(new AlternativePickerScreen.Entry(s.copy(),
                        s.getHoverName().getString(), "", i == cur,
                        () -> {
                            stackChoice.put(node.groupKey, idx);
                            persistChoice(node);
                            rebuild();
                        }));
            }
        }
        // 2) Варианты РЕЦЕПТА: категория (верстак/машина) + входы; при наведении —
        // превью самого рецепта из JEI (IRecipeLayoutDrawable), а если его не
        // получить — иконки входов с количеством.
        if (node.recipeAlternatives.size() > 1) {
            entries.add(AlternativePickerScreen.Entry.header(
                    Component.translatable("jeicrafttree.alternatives.recipes")));
            int cur = recipeChoice.getOrDefault(node.key,
                    node.chosenIndex >= 0 ? node.chosenIndex : 0);
            for (int i = 0; i < node.recipeAlternatives.size(); i++) {
                CraftTreeBuilder.Candidate c = node.recipeAlternatives.get(i);
                ItemStack icon = c.catalystIcon() != null && !c.catalystIcon().isEmpty()
                        ? c.catalystIcon().copy() : c.output().copy();
                List<ItemStack> ins = new ArrayList<>();
                for (CraftTreeBuilder.Slot s : c.inputs()) {
                    if (s != null && s.canonical() != null && !s.canonical().isEmpty()) {
                        ins.add(s.canonical().copy());
                    }
                }
                final int idx = i;
                entries.add(new AlternativePickerScreen.Entry(icon,
                        c.title().getString(), inputsSummary(c), i == cur,
                        () -> {
                            recipeChoice.put(node.key, idx);
                            persistChoice(node);
                            rebuild();
                        },
                        c.ref().category(), c.ref().recipe(), ins, c.output().copy()));
            }
        }
        if (entries.isEmpty()) {
            if (this.minecraft.player != null) {
                this.minecraft.player.displayClientMessage(
                        Component.translatable("jeicrafttree.alternatives.none"), true);
            }
            return;
        }
        this.minecraft.setScreen(new AlternativePickerScreen(this, node.display,
                entries));
    }

    /** Краткая строка входов рецепта для списка альтернатив: «3× Сталь, 1× Уголь». */
    private static String inputsSummary(CraftTreeBuilder.Candidate c) {
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (CraftTreeBuilder.Slot s : c.inputs()) {
            if (s == null || s.canonical() == null || s.canonical().isEmpty()) {
                continue;
            }
            if (shown >= 4) {
                sb.append("…");
                break;
            }
            if (shown > 0) {
                sb.append(", ");
            }
            sb.append(s.canonical().getCount()).append("× ")
                    .append(s.canonical().getHoverName().getString());
            shown++;
        }
        return sb.toString();
    }

    private void toggleNodeDone(CraftNode node) {
        String nodeId = nodeDoneId(node);
        boolean nowDone = !doneIds.contains(nodeId);
        FavoriteTreeStorage.get().markDone(treeId, nodeId, nowDone);
        node.done = nowDone;
        // Галочка влияет на итоги: предмет и ВСЁ его поддерево исключаются из
        // «Итого к добыче» и «Излишков». Totals — тот же экземпляр, что читает
        // панель и TotalCostScreen, поэтому они обновляются сразу.
        CraftTreeBuilder.recalculateTotals(root, totals);
    }

    /**
     * Shift+ПКМ: переключить отметку «основной» (сырьевой) у узла под курсором.
     * Метка хранится по ключу ПРЕДМЕТА: все узлы этого предмета в дереве становятся
     * листьями — рецепт не ищется, дети не создаются, количество идёт в Totals как есть.
     * Сохраняется в FavoriteTreeStorage, если дерево в избранном. После переключения
     * дерево пересобирается: Totals/Surplus пересчитываются, панель «Итого к добыче»,
     * бейдж «Излишки» и TotalCostScreen (тот же экземпляр Totals) обновляются сразу.
     */
    private void toggleNodeRaw(CraftNode node) {
        IngKey key = node.key;
        boolean now = !rawMarks.contains(key);
        if (now) {
            rawMarks.add(key);
        } else {
            rawMarks.remove(key);
        }
        if (FavoriteTreeStorage.get().isFavorite(treeId)) {
            FavoriteTreeStorage.get().markRaw(treeId, key.id(), now);
        }
        rebuild();
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.displayClientMessage(Component.translatable(
                    now ? "jeicrafttree.raw_on" : "jeicrafttree.raw_off"), true);
        }
    }

    /** F-бинд и звезда-кнопка: добавить/убрать текущее дерево в избранное. */
    public void toggleFavorite() {
        boolean now = FavoriteTreeStorage.get().toggleFavorite(target);
        if (now) {
            // Добавили в избранное — сохраняем ТЕКУЩИЕ выборы (варианты рецептов/
            // предметов и отметки «основной»), а не только будущие изменения.
            persistAllState();
        }
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.displayClientMessage(Component.translatable(
                    now ? "jeicrafttree.favorite_added" : "jeicrafttree.favorite_removed"), true);
        }
    }

    /**
     * Рекурсивный обход: собирает видимые узлы (с учётом свёрнутых) и сохраняет в каждом
     * узле ИТОГОВЫЕ экранные координаты screenX/screenY — ровно тем же преобразованием,
     * что и рендер ((node.x - camX) * scale). Хит-тест кликов использует эти же поля,
     * поэтому попадание всегда совпадает с отрисованным прямоугольником.
     */
    private void collectVisible(CraftNode node, double mouseX, double mouseY) {
        if (node == null) {
            return;
        }
        drawList.add(node);
        node.screenX = (float) ((node.x - camX) * scale);
        node.screenY = (float) ((node.y - camY) * scale);
        if (hovered == null && mouseX >= node.screenX && mouseX <= node.screenX + NODE_W * scale
                && mouseY >= node.screenY && mouseY <= node.screenY + NODE_H * scale) {
            hovered = node;
        }
        if (!node.expanded || node.children.isEmpty()) {
            return;
        }
        for (CraftNode c : node.children) {
            collectVisible(c, mouseX, mouseY);
        }
    }

    private void renderNode(GuiGraphics g, CraftNode node) {
        int x = (int) node.x;
        int y = (int) node.y;
        boolean isHover = node == hovered;

        // Рамка узла. «Основной» (сырьевой) — зелёная, цикл — красная,
        // лист — песочная, шаг крафта — серо-синяя.
        int bg = isHover ? 0xF0303844 : 0xF01C222E;
        int border = isHover ? 0xFFE8C87A
                : (node.cycle ? 0xFFAA4444
                : (node.isRaw ? 0xFF57C95A
                : (node.isLeaf() ? 0xFF8C7A5A : 0xFF5A6B8C)));
        g.fill(x, y, x + NODE_W, y + NODE_H, bg);
        g.fill(x, y, x + NODE_W, y + 1, border);
        g.fill(x, y + NODE_H - 1, x + NODE_W, y + NODE_H, border);
        g.fill(x, y, x + 1, y + NODE_H, border);
        g.fill(x + NODE_W - 1, y, x + NODE_W, y + NODE_H, border);

        // Слева — иконка ТИПА рецепта: сетка 3x3 для крафта, печь/коптильня/костёр для плавки.
        int iconX = x + 6;
        int iconY = y + (NODE_H - 18) / 2;
        if (node.craftType != null) {
            if (node.craftType == CraftTreeBuilder.CraftType.CRAFTING) {
                renderCraftGrid(g, iconX, iconY, 18);
            } else {
                ItemStack stationIcon = switch (node.craftType) {
                    case CRAFTING -> new ItemStack(Items.CRAFTING_TABLE); // недостижимо: сетка рисуется выше
                    case SMELTING, BLASTING -> new ItemStack(Items.FURNACE);
                    case SMOKING -> new ItemStack(Items.SMOKER);
                    case CAMPFIRE -> new ItemStack(Items.CAMPFIRE);
                    // Кастомные категории (Create Mechanical Crafter, машины HBM и т.п.):
                    // иконка = первый катализатор типа рецепта (IRecipeCatalystLookup.getItemStack()),
                    // собранный при индексации в CraftTreeBuilder.catalystOf.
                    case CUSTOM -> node.customIcon != null ? node.customIcon : ItemStack.EMPTY;
                };
                if (stationIcon.isEmpty()) {
                    // У кастомной категории нет катализаторов — иконку типа не рисуем.
                    stationIcon = ItemStack.EMPTY;
                }
                IIngredientRenderer<?> stationRenderer = rendererFor(stationIcon);
                if (stationRenderer != null) {
                    g.pose().pushPose();
                    g.pose().translate(iconX + 1, iconY + 1, 0); // 16px-иконка в ячейке 18px
                    renderWith(g, stationRenderer, stationIcon);
                    g.pose().popPose();
                }
            }
        }

        // Иконка предмета — scale 1.0 (16x16), не вылезает за рамку.
        int itemX = iconX + 24;
        int itemY = y + (NODE_H - 16) / 2;
        IIngredientRenderer<?> renderer = rendererFor(node.display);
        if (renderer != null && !node.display.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(itemX, itemY, 0);
            renderWith(g, renderer, node.display);
            g.pose().popPose();
        }

        // Название + «xN» + статус: имя НЕ режем грубо — только аккуратное «…» по ширине.
        int tx = itemX + 22;
        int maxTextW = NODE_W - (tx - x) - 8;
        String name = trimToWidth(font, node.display.getHoverName().getString(), maxTextW);
        g.drawString(font, name, tx, y + 6, 0xFFFFFFFF, false);
        g.drawString(font, "x" + node.required, tx, y + 18, 0xFFAAAACC, false);
        String status;
        int statusColor;
        if (node.isCycle() && node.isLeaf()) {
            status = Component.translatable("jeicrafttree.cycle").getString();
            statusColor = 0xFFCC6666;
        } else if (node.isRaw) {
            status = Component.translatable("jeicrafttree.raw").getString();
            statusColor = 0xFF7EE87E;
        } else if (node.isLeaf()) {
            status = Component.translatable("jeicrafttree.base").getString();
            statusColor = 0xFFD8A85A;
        } else {
            status = Component.translatable("jeicrafttree.crafts", node.crafts).getString();
            statusColor = 0xFF88CCFF;
        }
        g.drawString(font, trimToWidth(font, status, maxTextW), tx, y + 30, statusColor, false);

        // Индикатор вариантов (сверху справа): предмет (тег) или рецепт.
        int altCount;
        int sel;
        if (node.alternatives.size() > 1) {
            altCount = node.alternatives.size();
            sel = stackChoice.getOrDefault(node.groupKey, 0);
        } else if (node.recipeAlternatives.size() > 1) {
            altCount = node.recipeAlternatives.size();
            sel = recipeChoice.getOrDefault(node.key, 0);
        } else {
            altCount = 0;
            sel = 0;
        }
        // Значок ТЕГА: ингредиент задан через тег — маленький «#» (циклический
        // перебор варианта — ПКМ, индикатор 1/N рядом).
        if (node.tagKey != null) {
            g.drawString(font, "#", x + NODE_W - 44, y + 4, 0xFF66DDDD, false);
        }
        if (altCount > 1) {
            g.drawString(font, (sel + 1) + "/" + altCount,
                    x + NODE_W - 28, y + 4, 0xFFE8C87A, false);
        }
        // Стрелка сворачивания ▼/▶ для узлов с детьми (снизу справа).
        if (!node.children.isEmpty()) {
            g.drawString(font, node.expanded ? "\u25BC" : "\u25B6",
                    x + NODE_W - 14, y + NODE_H - 12, 0xFF88FF88, false);
        }

        // Выполненные узлы — полупрозрачная завеска (визуальная отметка «Сделано»).
        if (node.done) {
            g.fill(x + 1, y + 1, x + NODE_W - 1, y + NODE_H - 1, 0x40000000);
        }

        // Отметка «основной» (сырьё): зелёный ромб в левом нижнем углу карточки
        // (под иконкой типа рецепта — свободное место; не конфликтует с чекбоксом
        // сверху, индикатором вариантов справа и стрелкой сворачивания).
        if (node.isRaw) {
            int mx = x + 8, my = y + NODE_H - 12;
            g.fill(mx + 2, my, mx + 4, my + 1, 0xFF57C95A);
            g.fill(mx, my + 1, mx + 6, my + 5, 0xFF57C95A);
            g.fill(mx + 1, my + 5, mx + 5, my + 6, 0xFF57C95A);
            g.fill(mx + 2, my + 6, mx + 4, my + 7, 0xFF57C95A);
        }

        // Чекбокс «Сделано» (левый верхний угол) — поверх завески:
        // рамка; зелёная галочка — выполнено.
        int chX = x + 3, chY = y + 3;
        g.fill(chX, chY, chX + 10, chY + 10, node.done ? 0xC01E5A2E : 0xA0101418);
        g.fill(chX, chY, chX + 10, chY + 1, 0xFF88AA88);
        g.fill(chX, chY + 9, chX + 10, chY + 10, 0xFF88AA88);
        g.fill(chX, chY, chX + 1, chY + 10, 0xFF88AA88);
        g.fill(chX + 9, chY, chX + 10, chY + 10, 0xFF88AA88);
        if (node.done) {
            g.drawString(font, "\u2714", chX + 1, chY - 1, 0xFF66FF88, false);
        }
    }

    /** Пиксельная «сетка крафта» 3x3 (иконка типа рецепта, как в референсе). */
    private void renderCraftGrid(GuiGraphics g, int x, int y, int size) {
        int cell = size / 3;
        int pad = 1;
        int bg = 0xFF2A2F3A;
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                int cx = x + c * cell;
                int cy = y + r * cell;
                g.fill(cx + pad, cy + pad, cx + cell - pad, cy + cell - pad, bg);
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void renderWith(GuiGraphics g, IIngredientRenderer renderer, ItemStack stack) {
        renderer.render(g, stack);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private IIngredientRenderer<?> rendererFor(ItemStack stack) {
        // getIngredientTypeChecked(IIngredientType)/getIngredientRenderer — подтверждены в JAR.
        IIngredientType<ItemStack> itemStackType =
                runtime.getIngredientManager().getIngredientTypeChecked(ItemStack.class).orElse(null);
        if (itemStackType == null) {
            return null;
        }
        return rendererCache.computeIfAbsent(itemStackType,
                t -> runtime.getIngredientManager().getIngredientRenderer(itemStackType));
    }

    /** Верх экрана: заголовок, инструкция, звезда «В избранное» (кнопка «Назад»
     *  рисуется виджетом в super.render, вызываемом после всех панелей). */
    private void renderHeader(GuiGraphics g, int mouseX, int mouseY) {
        // Заголовок — ПРАВЕЕ кнопки «Назад» (titleX = правый край кнопки + 12,
        // titleY = 12), чтобы не перекрывать её; длинный заголовок обрезается «…».
        int titleX = backButton.getX() + backButton.getWidth() + 12;
        int titleY = 12;
        g.drawString(font, trimToWidth(font, title.getString(),
                this.width - titleX - STAR_SIZE - 24), titleX, titleY, 0xFFFFFFFF, false);
        // Инструкция — НИЖЕ заголовка (titleY + 14), ПЕРЕНОСИТСЯ по ширине окна
        // (hintLines из layoutHeader): ничего не теряется на узких окнах.
        g.pose().pushPose();
        g.pose().translate(titleX, titleY + 14, 0f);
        g.pose().scale(HINT_SCALE, HINT_SCALE, 1f);
        for (int i = 0; i < hintLines.size(); i++) {
            g.drawString(font, hintLines.get(i), 0, i * HINT_LINE, 0xFF99AABB, false);
        }
        g.pose().popPose();

        // Звезда «В избранное / Убрать из избранного» (верхний правый угол):
        // золотая рамка — дерево в избранном, тусклая — нет.
        starX = this.width - STAR_SIZE - 10;
        starY = 8;
        boolean fav = FavoriteTreeStorage.get().isFavorite(treeId);
        g.fill(starX - 3, starY - 3, starX + STAR_SIZE + 3, starY + STAR_SIZE + 3, 0xF2101820);
        g.fill(starX - 3, starY - 3, starX + STAR_SIZE + 3, starY - 2,
                fav ? 0xFFE8C87A : 0xFF5A6B8C);
        g.fill(starX - 3, starY + STAR_SIZE + 2, starX + STAR_SIZE + 3, starY + STAR_SIZE + 3,
                fav ? 0xFFE8C87A : 0xFF5A6B8C);
        g.fill(starX - 3, starY - 3, starX - 2, starY + STAR_SIZE + 3, fav ? 0xFFE8C87A : 0xFF5A6B8C);
        g.fill(starX + STAR_SIZE + 2, starY - 3, starX + STAR_SIZE + 3, starY + STAR_SIZE + 3,
                fav ? 0xFFE8C87A : 0xFF5A6B8C);
        // Логотип мода (зелёное дерево + сетка крафта + лупа) вместо звезды Незера.
        g.blit(MOD_LOGO_ICON, starX, starY, 0, 0, STAR_SIZE, STAR_SIZE, STAR_SIZE, STAR_SIZE);
        // Тултип звезды.
        if (mouseX >= starX - 2 && mouseX <= starX + STAR_SIZE + 2
                && mouseY >= starY - 2 && mouseY <= starY + STAR_SIZE + 2) {
            String tip = Component.translatable(fav
                    ? "jeicrafttree.favorite_remove" : "jeicrafttree.favorite").getString();
            int tw = font.width(tip) + 8;
            int tx2 = Math.max(4, Math.min(starX + STAR_SIZE - tw, this.width - tw - 4));
            int ty2 = starY + STAR_SIZE + 6;
            g.fill(tx2, ty2, tx2 + tw, ty2 + 12, 0xF0101418);
            g.fill(tx2, ty2, tx2 + tw, ty2 + 1, 0xFF5566AA);
            g.fill(tx2, ty2 + 11, tx2 + tw, ty2 + 12, 0xFF5566AA);
            g.fill(tx2, ty2, tx2 + 1, ty2 + 12, 0xFF5566AA);
            g.fill(tx2 + tw - 1, ty2, tx2 + tw, ty2 + 12, 0xFF5566AA);
            g.drawString(font, tip, tx2 + 4, ty2 + 2, 0xFFDDDDDD, false);
        }
    }

    /**
     * Блок «Общая стоимость» внизу экрана: тёмная панель, иконка базового ресурса
     * и «xN». Здесь только листья дерева (предметы без рецепта), с множителем
     * по всей цепочке; альтернативы тега не дублируются (выбран один вариант).
     */
    /**
     * Панель «Итого к добыче» — ЕДИНСТВЕННЫЙ метод отрисовки панели (подложка,
     * рамка, иконки ресурсов, xN, заголовок, подписи строк). Вызывается из render()
     * ровно один раз — после линий и узлов; ни drawNode, ни линии не рисуются после.
     * Вызывается вне renderBackground, pose() на момент вызова — identity.
     */
    /** Свёрнута ли панель «Итого к добыче» (клик по заголовку/стрелке). */
    private boolean totalsExpanded = true;
    /** Что уже есть у игрока на момент открытия дерева (инвентарь + контейнер/AE2) —
     *  для счётчика «осталось добыть» в панели «Итого к добыче». */
    private com.example.jeicrafttree.tree.AvailableItems available =
            com.example.jeicrafttree.tree.AvailableItems.empty();
    /** Высота шапки панели — для хит-теста «клик по заголовку». */
    private int totalsHeaderH = TL_HEADER_H;

    // Метрики компактной панели «Итого к добыче».
    private static final int TL_PAD = 6;
    private static final int TL_HEADER_H = 22;   // строка заголовка (свёрнута = только она)
    private static final int TL_ROW_H = 22;      // ряд ресурсов
    private static final int TL_GAP = 6;         // зазор между чипами
    private static final int TL_MAX_ROWS = 2;    // максимум 2 ряда — НЕ пол-экрана

    /** Раскладка панели: рамка + сетка ресурсов; считается ОДИН раз за кадр. */
    private record TotalsLayout(int x, int y, int w, int h, int cols, int chipW,
                                int shownRows, boolean overflow, int magX, int magY, int magS) {}

    /**
     * Геометрия панели (по ТЗ): panelX = 8; ширина — по содержимому, но НЕ шире
     * 70% экрана; высота в свёрнутом виде — только строка заголовка (22px),
     * в развёрнутом — по содержимому (иконки + количества), максимум 2 ряда;
     * panelY = height - panelH - 8.
     */
    private TotalsLayout totalsLayout() {
        List<Map.Entry<ResourceLocation, Long>> entries = new ArrayList<>(totals.base.entrySet());
        int maxAmtW = 0;
        for (Map.Entry<ResourceLocation, Long> e : entries) {
            maxAmtW = Math.max(maxAmtW, font.width(amountText(e)));
        }
        // Чип: иконка 16 + «xN» + имя (обрезается «…», максимум ~80px).
        int chipW = Math.min(190, Math.max(80, 16 + 4 + maxAmtW + 86));
        int maxW = (int) (this.width * 0.7);
        int cols = entries.isEmpty() ? 1 : Math.min(entries.size(),
                Math.max(1, (maxW - TL_PAD * 2 + TL_GAP) / (chipW + TL_GAP)));
        int totalRows = (entries.size() + cols - 1) / cols;
        boolean overflow = totalsExpanded && !entries.isEmpty() && totalRows > TL_MAX_ROWS;
        int shownRows = overflow ? TL_MAX_ROWS : Math.max(1, totalRows);
        int magS = 16;
        int headerW = font.width(headerText(entries.size())) + 8 + magS + TL_PAD + 6;
        int contentW = TL_PAD * 2 + cols * chipW + Math.max(0, cols - 1) * TL_GAP;
        int w = entries.isEmpty() ? Math.min(maxW, headerW)
                : Math.min(maxW, Math.max(headerW, contentW));
        int h;
        if (!totalsExpanded || entries.isEmpty()) {
            h = TL_HEADER_H;
        } else {
            h = TL_HEADER_H + TL_PAD + shownRows * TL_ROW_H + Math.max(0, shownRows - 1) * 4 + TL_PAD;
        }
        int x = 8;
        int y = this.height - h - 8;
        int magX = x + w - TL_PAD - magS - 2;
        int magY = y + (TL_HEADER_H - magS) / 2;
        return new TotalsLayout(x, y, w, h, cols, chipW, shownRows, overflow, magX, magY, magS);
    }

    /**
     * Сумма по строке итогов: «xN», а если что-то уже есть — остаток:
     * «→K» (ещё нужно добыть) или «✔» (уже хватает).
     */
    private String amountText(Map.Entry<ResourceLocation, Long> e) {
        long need = e.getValue();
        String amt = "x" + need;
        long have = available.have(e.getKey());
        if (have <= 0) {
            return amt;
        }
        long left = Math.max(0, need - have);
        return amt + (left > 0 ? "\u2192" + left : "\u2714");
    }

    /** Сколько всего ещё осталось добыть (сумма остатков по всем строкам итогов). */
    private long remainingTotal() {
        if (!available.hasAny()) {
            return 0;
        }
        long sum = 0;
        for (Map.Entry<ResourceLocation, Long> e : totals.base.entrySet()) {
            long need = e.getValue();
            long have = available.have(e.getKey());
            if (need > have) {
                sum += need - have;
            }
        }
        return sum;
    }

    /** Текст заголовка панели: развёрнут — «Итого к добыче ▼», свёрнут — «… ▶ (N)»;
     *  в развёрнутом виде и при наличии снимка — ещё и «· осталось: K» / «· всё есть». */
    private String headerText(int count) {
        String base = Component.translatable("jeicrafttree.summary").getString()
                + (totalsExpanded ? " \u25BC" : " \u25B6 (" + count + ")");
        if (totalsExpanded && !totals.base.isEmpty() && available.hasAny()) {
            long left = remainingTotal();
            base += "  \u00b7 " + (left > 0
                    ? Component.translatable("jeicrafttree.remaining", left).getString()
                    : Component.translatable("jeicrafttree.remaining_done").getString());
        }
        return base;
    }

    /**
     * Панель «Итого к добыче» — ЕДИНСТВЕННЫЙ метод её отрисовки (подложка, рамка,
     * заголовок, стрелка, кнопка-лупа, при totalsExpanded — чипы ресурсов).
     * Вызывается из render() ровно один раз — после disableScissor() и после
     * линий/узлов; pose() на момент вызова — identity.
     */
    private void drawTotalCost(GuiGraphics g, int mouseX, int mouseY, TotalsLayout layout) {
        int x = layout.x(), y = layout.y(), w = layout.w(), h = layout.h();
        // Рамка панели запоминается для хит-теста и позиционирования «Излишек».
        totalsX = x;
        totalsY = y;
        totalsW = w;
        totalsH = h;
        totalsHeaderH = TL_HEADER_H;
        totalsBarX = x;
        totalsBarTop = y;

        // Полностью НЕПРОЗРАЧНЫЙ фон 0xFF181818 + рамка (альфа 0xFF — сквозь
        // панель не просвечивают узлы/их предметы).
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF3C4A66);
        g.fill(x, y, x + w, y + h, 0xFF181818);

        // Заголовок + стрелка сворачивания (клик по заголовку переключает totalsExpanded).
        g.drawString(font, headerText(totals.base.size()), x + TL_PAD,
                y + (TL_HEADER_H - 9) / 2, 0xFFE8C87A, false);

        // Кнопка-лупа «Открыть список ресурсов» — работает и в свёрнутом, и в
        // развёрнутом состоянии.
        int magX = layout.magX(), magY = layout.magY(), magS = layout.magS();
        boolean magHover = mouseX >= magX - 2 && mouseX <= magX + magS + 2
                && mouseY >= magY - 2 && mouseY <= magY + magS + 2;
        int lc = magHover ? 0xFFE8C87A : 0xFF99AABB;
        g.fill(magX - 2, magY - 2, magX + magS + 2, magY + magS + 2, magHover ? 0x60E8C87A : 0x403C4A66);
        g.fill(magX - 2, magY - 2, magX + magS + 2, magY - 1, lc);
        g.fill(magX - 2, magY + magS + 1, magX + magS + 2, magY + magS + 2, lc);
        g.fill(magX - 2, magY - 2, magX - 1, magY + magS + 2, lc);
        g.fill(magX + magS + 1, magY - 2, magX + magS + 2, magY + magS + 2, lc);
        // Пиксельная лупа (линза + ручка).
        g.fill(magX, magY, magX + 7, magY + 1, lc);
        g.fill(magX, magY, magX + 1, magY + 7, lc);
        g.fill(magX + 6, magY, magX + 7, magY + 4, lc);
        g.fill(magX, magY + 6, magX + 4, magY + 7, lc);
        g.fill(magX + 6, magY + 6, magX + 8, magY + 8, lc);
        g.fill(magX + 7, magY + 7, magX + 9, magY + 9, lc);
        totalListX = magX - 2;
        totalListY = magY - 2;
        totalListW = magS + 4;
        totalListH = magS + 4;
        // Тултип лупы при наведении.
        if (magHover) {
            String tip = Component.translatable("jeicrafttree.total_list").getString();
            int tw = font.width(tip) + 8;
            int tx2 = Math.max(4, Math.min(mouseX - tw / 2, this.width - tw - 4));
            int ty2 = Math.min(magY + magS + 6, this.height - 16);
            g.fill(tx2, ty2, tx2 + tw, ty2 + 12, 0xF0101418);
            g.fill(tx2, ty2, tx2 + tw, ty2 + 1, 0xFF5566AA);
            g.fill(tx2, ty2 + 11, tx2 + tw, ty2 + 12, 0xFF5566AA);
            g.fill(tx2, ty2, tx2 + 1, ty2 + 12, 0xFF5566AA);
            g.fill(tx2 + tw - 1, ty2, tx2 + tw, ty2 + 12, 0xFF5566AA);
            g.drawString(font, tip, tx2 + 4, ty2 + 2, 0xFFDDDDDD, false);
        }

        if (!totalsExpanded || totals.base.isEmpty()) {
            return;
        }

        // Ресурсы — чипы «иконка + xN + имя», максимум TL_MAX_ROWS рядов ВНУТРИ рамки.
        // Если не влезают — последняя ячейка становится «…+N» (панель не растёт на пол-экрана).
        List<Map.Entry<ResourceLocation, Long>> entries = new ArrayList<>(totals.base.entrySet());
        int pitch = layout.chipW() + TL_GAP;
        int cells = layout.cols() * layout.shownRows();
        for (int i = 0; i < cells; i++) {
            int cx = x + TL_PAD + (i % layout.cols()) * pitch;
            int cy = y + TL_HEADER_H + TL_PAD + (i / layout.cols()) * (TL_ROW_H + 4);
            if (layout.overflow() && i == cells - 1) {
                String more = "\u2026+" + (entries.size() - (cells - 1));
                g.drawString(font, trimToWidth(font, more, layout.chipW() - 4),
                        cx + 2, cy + (TL_ROW_H - 9) / 2, 0xFF99AABB, false);
                continue;
            }
            if (i >= entries.size()) {
                continue;
            }
            Map.Entry<ResourceLocation, Long> e = entries.get(i);
            Totals.Meta meta = totals.meta.get(e.getKey());
            ItemStack st = (meta != null && meta.icon() != null) ? meta.icon() : iconFor(e.getKey());
            if (st != null) {
                IIngredientRenderer<?> renderer = rendererFor(st);
                if (renderer != null) {
                    g.pose().pushPose();
                    g.pose().translate(cx, cy + 3, 0);
                    renderWith(g, renderer, st);
                    g.pose().popPose();
                } else {
                    g.renderItem(st, cx, cy + 3);
                }
            }
            String amt = "x" + e.getValue();
            int textY = cy + (TL_ROW_H - 9) / 2;
            g.drawString(font, amt, cx + 20, textY, 0xFFFFE08A, false);
            int tx = cx + 20 + font.width(amt);
            // Счётчик «осталось добыть»: сверяем с тем, что уже есть (инвентарь /
            // контейнер / ME-сеть AE2). «→K» — ещё нужно K шт, «✔» — уже хватает.
            long have = available.have(e.getKey());
            if (have > 0) {
                long left = Math.max(0, e.getValue() - have);
                String tail = left > 0 ? "\u2192" + left : "\u2714";
                g.drawString(font, tail, tx, textY, left > 0 ? 0xFF88CCFF : 0xFF66FF88, false);
                tx += font.width(tail);
            }
            tx += 4;
            String name = meta != null && meta.name() != null
                    ? meta.name().getString()
                    : (st != null ? st.getHoverName().getString() : e.getKey().toString());
            g.drawString(font, trimToWidth(font, name, cx + layout.chipW() - tx - 2),
                    tx, textY, 0xFFDDDDDD, false);
        }
        // Подсказка-источник счётчика (что учтено) — по наведению на заголовок.
        renderTotalsSourcesTooltip(g, mouseX, mouseY, layout);
    }

    /** Подсказка-источник счётчика: инвентарь / инвентарь+контейнер / инвентарь+ME-сеть (AE2). */
    private void renderTotalsSourcesTooltip(GuiGraphics g, int mouseX, int mouseY, TotalsLayout layout) {
        if (!available.hasAny()) {
            return;
        }
        int hx0 = layout.x();
        int hx1 = layout.x() + layout.w() - layout.magS() - 10;
        int hy0 = layout.y();
        int hy1 = layout.y() + TL_HEADER_H;
        if (mouseX < hx0 || mouseX > hx1 || mouseY < hy0 || mouseY > hy1) {
            return;
        }
        String tip = Component.translatable(available.fromMe()
                ? "jeicrafttree.sources_me"
                : (available.fromContainer()
                        ? "jeicrafttree.sources_chest" : "jeicrafttree.sources_inv")).getString();
        int tw = font.width(tip) + 8;
        int tx = Math.max(4, Math.min(mouseX - tw / 2, this.width - tw - 4));
        int ty = Math.max(4, layout.y() - 14);
        g.fill(tx, ty, tx + tw, ty + 12, 0xF0101418);
        g.fill(tx, ty, tx + tw, ty + 1, 0xFF5566AA);
        g.fill(tx, ty + 11, tx + tw, ty + 12, 0xFF5566AA);
        g.fill(tx, ty, tx + 1, ty + 12, 0xFF5566AA);
        g.fill(tx + tw - 1, ty, tx + tw, ty + 12, 0xFF5566AA);
        g.drawString(font, tip, tx + 4, ty + 2, 0xFFDDDDDD, false);
    }

    /**
     * Сворачиваемая панель «Излишки»: заголовок-кнопка «[▼/▶] Излишки промежуточных
     * крафтов: <N видов>» (или «Излишки: нет»), при разворачивании — тёмное окно со
     * списком «иконка + x<кол-во> + локализованное имя» сеткой в несколько колонок.
     * Расположение: слева над панелью «Итого к добыче» (не перекрываются),
     * высота окна ограничена свободным местом сверху, лишнее — прокруткой.
     */
    private int totalsBarX;
    private int totalsBarTop;

    private void renderLeftoversPanel(GuiGraphics g) {
        loHeaderX = loHeaderY = -1;
        loWinX = loWinY = -1;
        List<Map.Entry<ResourceLocation, Long>> entries = new ArrayList<>(totals.surplus.entrySet());

        final int headH = 16;
        String headText = entries.isEmpty()
                ? Component.translatable("jeicrafttree.surplus_empty").getString()
                : Component.translatable("jeicrafttree.surplus_header", entries.size()).getString();
        int headW = font.width(headText) + 18;
        int hx = Math.max(4, Math.min(totalsBarX, this.width - headW - 4));
        int hy = Math.max(28, totalsBarTop - 6 - headH);
        loHeaderX = hx; loHeaderY = hy; loHeaderW = headW; loHeaderH = headH;

        // Заголовок-кнопка (бейдж): полностью непрозрачный фон 0xFF181818 + рамка.
        g.fill(hx - 1, hy - 1, hx + headW + 1, hy + headH + 1, 0xFF3C4A66);
        g.fill(hx, hy, hx + headW, hy + headH, 0xFF181818);
        g.fill(hx, hy, hx + headW, hy + 1, 0xFF4A6E8C);
        g.fill(hx, hy + headH - 1, hx + headW, hy + headH, 0xFF4A6E8C);
        g.fill(hx, hy, hx + 1, hy + headH, 0xFF4A6E8C);
        g.fill(hx + headW - 1, hy, hx + headW, hy + headH, 0xFF4A6E8C);
        g.drawString(font, (showLeftovers ? "\u25BC " : "\u25B6 ") + headText,
                hx + 5, hy + 4, 0xFF88CCFF, false);

        if (entries.isEmpty() || !showLeftovers) {
            return;
        }

        // ----- Развёрнутое окно со списком -----
        final int pad = 5, rowH = 20, iconSz = 16, gap = 4;
        // Фиксированная ширина ячейки: иконка + «xN» + имя (обрезается с «…»). Имена
        // берём ЛОКАЛИЗОВАННЫЕ (getHoverName), не registry id.
        int maxAmtW = 0;
        for (Map.Entry<ResourceLocation, Long> e : entries) {
            maxAmtW = Math.max(maxAmtW, font.width("x" + e.getValue()));
        }
        int cellW = Math.min(160, iconSz + gap + maxAmtW + 4 + 70); // имя ~70px, дальше «…»
        int cols = Math.max(1, Math.min(4, (this.width - 24) / cellW));
        int rowsTotal = (entries.size() + cols - 1) / cols;
        int availH = hy - 32; // сверху: ниже заголовка/инструкции экрана
        int visibleRows = Math.max(1, (availH - pad * 2) / rowH);
        visibleRows = Math.min(visibleRows, rowsTotal);
        int winW = pad * 2 + cols * cellW;
        int winH = pad * 2 + visibleRows * rowH;
        int wx = Math.max(4, Math.min(totalsBarX, this.width - winW - 4));
        int wy = Math.max(28, hy - 4 - winH);
        winH = Math.min(winH, hy - 4 - wy); // жёсткий clamp по высоте, окно не вылезаёт
        visibleRows = Math.max(1, (winH - pad * 2) / rowH);
        int maxScroll = Math.max(0, rowsTotal - visibleRows);
        leftoverScroll = Math.max(0, Math.min(leftoverScroll, maxScroll));
        loWinX = wx; loWinY = wy; loWinW = winW; loWinH = winH;

        // Рамка окна (фон полностью непрозрачный).
        g.fill(wx - 2, wy - 2, wx + winW + 2, wy + winH + 2, 0xFF3C4A66);
        g.fill(wx, wy, wx + winW, wy + winH, 0xFF181818);

        for (int r = leftoverScroll; r < rowsTotal && r - leftoverScroll < visibleRows; r++) {
            int idx0 = r * cols;
            for (int c = 0; c < cols && idx0 + c < entries.size(); c++) {
                Map.Entry<ResourceLocation, Long> e = entries.get(idx0 + c);
                ItemStack st = iconFor(e.getKey());
                if (st == null) {
                    continue;
                }
                int cx = wx + pad + c * cellW;
                int cy = wy + pad + (r - leftoverScroll) * rowH;
                IIngredientRenderer<?> renderer = rendererFor(st);
                if (renderer != null) {
                    g.pose().pushPose();
                    g.pose().translate(cx, cy + 2, 0);
                    renderWith(g, renderer, st);
                    g.pose().popPose();
                }
                String txt = "x" + e.getValue() + "  " + st.getHoverName().getString();
                g.drawString(font, trimToWidth(font, txt, cellW - iconSz - gap - 2),
                        cx + iconSz + gap, cy + 4, 0xFFDDDDDD, false);
            }
        }
        // Индикаторы прокрутки.
        if (leftoverScroll > 0) {
            g.drawString(font, "\u25B2", wx + winW - 10, wy + 3, 0xFF88CCFF, false);
        }
        if (leftoverScroll < maxScroll) {
            g.drawString(font, "\u25BC", wx + winW - 10, wy + winH - 11, 0xFF88CCFF, false);
        }
    }

    /** Стек предмета по registry id. */
    private ItemStack iconFor(ResourceLocation id) {
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
        if (item == Items.AIR) {
            return null;
        }
        return item.getDefaultInstance();
    }

    /**
     * Компактный тултип узла: максимум 3 строки, шрифт 0.8x через pose().scale вокруг
     * позиции тултипа, тёмный полупрозрачный фон с рамкой, отступ 4px, ширина не более
     * ~275 логических px (~220 px экранных), длинные строки обрезаются «…». Позиция
     * рядом с курсором с жёстким clamp в пределы экрана.
     */
    private void renderTooltip(GuiGraphics g, int mouseX, int mouseY, CraftNode node) {
        List<String> lines = new ArrayList<>();
        // Строка 1: «<Имя предмета> x<кол-во>» — локализованное имя, не сырой ID.
        lines.add(node.display.getHoverName().getString() + " x" + node.required);
        // Строка 2: «Рецепт i/total» либо статус основного/базового/циклического материала.
        if (node.isRaw) {
            lines.add(Component.translatable("jeicrafttree.raw").getString());
        } else if (node.isLeaf()) {
            lines.add(node.cycle
                    ? Component.translatable("jeicrafttree.cycle").getString()
                    : Component.translatable("jeicrafttree.base").getString());
        } else {
            int total = Math.max(1, node.recipeAlternatives.size());
            int sel = recipeChoice.getOrDefault(node.key,
                    node.chosenIndex >= 0 ? node.chosenIndex : 0);
            sel = ((sel % total) + total) % total;
            lines.add(Component.translatable("jeicrafttree.recipe_pos", sel + 1, total).getString());
        }
        // Строка 3: короткая подсказка управления.
        lines.add(Component.translatable("jeicrafttree.nodehint").getString());

        final float ts = 0.8f;          // масштаб тултипа (мелкий шрифт)
        final int pad = 4;              // внутренний отступ
        final int maxLogicalW = 275;    // ~220 экранных px при 0.8x
        // Длинные строки (подсказка управления) ПЕРЕНОСИМ по ширине тултипа, а не
        // обрезаем «…» — иначе хвост подсказки (Shift+ЛКМ / Shift+ПКМ) не виден.
        List<String> wrapped = new ArrayList<>();
        for (String s : lines) {
            wrapped.addAll(wrapText(font, s, maxLogicalW - pad * 2));
        }
        lines = wrapped;
        int w = pad * 2;
        for (String s : lines) {
            w = Math.max(w, font.width(s) + pad * 2);
        }
        w = Math.min(w, maxLogicalW);
        int h = lines.size() * 11 + pad * 2;
        int fw = (int) Math.ceil(w * ts);
        int fh = (int) Math.ceil(h * ts);
        // Clamp: тултип рядом с курсором, но всегда внутри экрана.
        int tx = Math.max(4, Math.min((int) (mouseX + 12), this.width - fw - 4));
        int ty = Math.max(4, Math.min((int) (mouseY - fh - 8), this.height - fh - 4));

        g.pose().pushPose();
        g.pose().translate(tx, ty, 0f);
        g.pose().scale(ts, ts, 1f);
        g.fill(0, 0, w, h, 0xF0101418); // тёмный полупрозрачный фон
        g.fill(0, 0, w, 1, 0xFF5566AA); // рамка
        g.fill(0, h - 1, w, h, 0xFF5566AA);
        g.fill(0, 0, 1, h, 0xFF5566AA);
        g.fill(w - 1, 0, w, h, 0xFF5566AA);
        int yy = pad + 1;
        for (String s : lines) {
            g.drawString(font, trimToWidth(font, s, w - pad * 2), pad, yy, 0xFFDDDDDD, false);
            yy += 11;
        }
        g.pose().popPose();
    }

    /** Жадный перенос текста по словам под ширину maxW (в пикселях шрифта font). */
    private static List<String> wrapText(net.minecraft.client.gui.Font font, String text, int maxW) {
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : text.split(" ")) {
            if (word.isEmpty()) {
                continue;
            }
            String cand = cur.length() == 0 ? word : cur + " " + word;
            if (cur.length() == 0 || font.width(cand) <= maxW) {
                cur.setLength(0);
                cur.append(cand);
            } else {
                lines.add(cur.toString());
                cur.setLength(0);
                cur.append(word);
            }
        }
        if (cur.length() > 0) {
            lines.add(cur.toString());
        }
        return lines;
    }

    private static String shortId(ResourceLocation id) {
        String s = id.toString();
        int colon = s.indexOf(':');
        return colon >= 0 ? s.substring(colon + 1) : s;
    }

    private static String trim(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "\u2026";
    }

    /** Аккуратное сокращение по ПИКСЕЛЬНОЙ ширине (имя «Железный слиток» целиком влезает). */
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

    // ---------- ввод ----------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Заголовок-кнопка панели «Излишки»: ЛКМ — развернуть/свернуть окно.
        if (loHeaderX >= 0 && mouseX >= loHeaderX && mouseX <= loHeaderX + loHeaderW
                && mouseY >= loHeaderY && mouseY <= loHeaderY + loHeaderH) {
            showLeftovers = !showLeftovers;
            leftoverScroll = 0;
            return true;
        }
        // Клик внутри развёрнутого окна «Излишек» — поглощаем (не проваливается в дерево).
        if (showLeftovers && loWinX >= 0 && mouseX >= loWinX && mouseX <= loWinX + loWinW
                && mouseY >= loWinY && mouseY <= loWinY + loWinH) {
            return true;
        }
        // Лупа «Открыть список ресурсов» (внутри панели итогов — проверяем ДО поглощения
        // клика панелью): открывает TotalCostScreen поверх дерева (parent — этот экран,
        // состояние дерева сохраняется).
        if (totalListX >= 0 && mouseX >= totalListX && mouseX <= totalListX + totalListW
                && mouseY >= totalListY && mouseY <= totalListY + totalListH) {
            if (button == 0) {
                this.minecraft.setScreen(new TotalCostScreen(this, totals, available));
                return true;
            }
        }
        // Клик по ЗАГОЛОВКУ панели «Итого к добыче» — свернуть/развернуть (totalsExpanded).
        // Работает и в свёрнутом, и в развёрнутом состоянии (лупа проверяется выше).
        if (button == 0 && totalsX >= 0
                && mouseX >= totalsX && mouseX <= totalsX + totalsW
                && mouseY >= totalsY && mouseY <= totalsY + totalsHeaderH) {
            totalsExpanded = !totalsExpanded;
            return true;
        }
        // Панель «Итого к добыче» — клик НЕ проходит сквозь неё.
        if (totalsX >= 0 && mouseX >= totalsX - 2 && mouseX <= totalsX + totalsW + 2
                && mouseY >= totalsY - 2 && mouseY <= totalsY + totalsH + 2) {
            return true;
        }
        // Звезда «В избранное / Убрать из избранного» (верхний правый угол).
        if (starX >= 0 && mouseX >= starX - 2 && mouseX <= starX + STAR_SIZE + 2
                && mouseY >= starY - 2 && mouseY <= starY + STAR_SIZE + 2) {
            if (button == 0) {
                toggleFavorite();
                return true;
            }
        }
        // Глобального «блок по panelY» больше нет: хит-тест узлов работает по всей
        // рабочей области. Клик блокируется только ВНУТРИ реальных прямоугольников
        // панелей (итоги / излишки / звезда) — проверки выше уже сделали return true.
        CraftNode n = nodeAtScreen(mouseX, mouseY);
        if (n != null) {
            if (button == 0 && hasShiftDown()) {
                // Shift+ЛКМ — рецепт узла в JEI.
                openInJei(n);
                return true;
            }
            if (button == 1) {
                if (hasShiftDown()) {
                    // Shift+ПКМ — отметка «основной» (сырьевой): узел становится
                    // базовым материалом, рецепт не ищется, дерево пересобирается.
                    toggleNodeRaw(n);
                    return true;
                }
                // ПКМ — следующий вариант (предмет из тега, затем рецепты) + пересчёт Totals.
                cycleAlternative(n);
                return true;
            }
            if (button == 2) {
                // СКМ — тоже открыть рецепт в JEI.
                openInJei(n);
                return true;
            }
            if (button == 0) {
                // Чекбокс «Сделано» в левом верхнем углу узла — клик переключает отметку
                // (визуал: галочка + полупрозрачность; сохраняется в FavoriteTreeStorage).
                if (!hasShiftDown()) {
                    float cs = 14 * scale;
                    if (mouseX >= n.screenX && mouseX <= n.screenX + cs
                            && mouseY >= n.screenY && mouseY <= n.screenY + cs) {
                        toggleNodeDone(n);
                        return true;
                    }
                }
                // ЛКМ — свернуть/развернуть. Только layout: дерево и Totals не трогаем.
                if (!n.children.isEmpty()) {
                    n.expanded = !n.expanded;
                    relayout();
                }
                return true; // клик по узлу всегда обрабатываем, super не теряем зря
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /**
     * ПКМ: если у узла есть варианты ПРЕДМЕТА (тег) — переключить выбранный ItemStack
     * по кругу; иначе — следующий вариант РЕЦЕПТА. В обоих случаях дерево и Total Cost
     * пересчитываются (rebuild).
     */
    private void cycleAlternative(CraftNode node) {
        if (node.alternatives.size() > 1) {
            int cur = stackChoice.getOrDefault(node.groupKey, 0);
            stackChoice.put(node.groupKey, (cur + 1) % node.alternatives.size());
            persistChoice(node);
            rebuild();
        } else if (node.recipeAlternatives.size() > 1) {
            // Старт от реально показанного рецепта (builder мог пропустить циклические).
            int cur = recipeChoice.getOrDefault(node.key,
                    node.chosenIndex >= 0 ? node.chosenIndex : 0);
            recipeChoice.put(node.key, (cur + 1) % node.recipeAlternatives.size());
            persistChoice(node);
            rebuild();
        }
    }

    /**
     * Shift+ЛКМ / СКМ: открыть страницу рецепта узла в JEI.
     * Сигнатуры подтверждены по приложенному JAR (mezz/jei/api/runtime/IRecipesGui.java):
     *  - <T> showRecipes(IRecipeCategory<T>, List<T>, List<IFocus<?>>) — точная страница
     *    рецепта (holder — RecipeHolder, т.е. тот тип, что хранят ванильные категории JEI);
     *  - default <V> show(IFocus<V>) — фокус на предмет (OUTPUT — рецепты «дающие» его,
     *    INPUT — рецепты «использующие» его; для базовых материалов без рецепта берём INPUT).
     * JEI-овский RecipesGui.open() ставит свой экран поверх и запоминает наш как parent —
     * ESC возвращает в дерево.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void openInJei(CraftNode node) {
        if (this.minecraft == null) {
            return;
        }
        IRecipesGui gui = runtime.getRecipesGui();
        CraftTreeBuilder.Candidate c = node.chosen;
        // RecipeRef (ТЗ, пункт 5): ванильная категория отдаёт RecipeHolder, кастомная
        // (Create/HBM) — собственный объект рецепта; showRecipes(IRecipeCategory<T>,
        // List<T>, List<IFocus<?>>) принимает оба варианта, тип T выводится из категории.
        // Отдельного IRecipeManager.openRecipe в JEI 19.64.0.455 НЕТ — проверка по
        // исходникам IRecipeManager.java: единственный публичный способ открыть
        // точную страницу рецепта — IRecipesGui.showRecipes(...).
        if (c != null && c.ref() != null && c.ref().recipe() != null) {
            try {
                List<IFocus<?>> focuses = new ArrayList<>();
                IFocus<ItemStack> of = focus(RecipeIngredientRole.OUTPUT, c.output());
                if (of != null) {
                    focuses.add(of);
                }
                gui.showRecipes((mezz.jei.api.recipe.category.IRecipeCategory) c.ref().category(),
                        List.of(c.ref().recipe()), focuses);
                return;
            } catch (Throwable t) {
                CraftTreeBuilder.LOGGER.error("[TREE] JEI showRecipes failed — fallback на фокус", t);
            }
        }
        // Лист (базовый материал):recipes, где предмет используется.
        try {
            IFocus<ItemStack> f = focus(RecipeIngredientRole.INPUT, node.display);
            if (f != null) {
                gui.show(f);
            }
        } catch (Throwable t) {
            CraftTreeBuilder.LOGGER.error("[TREE] JEI show(focus) failed", t);
        }
    }

    /** Фокус JEI на предмете (роль OUTPUT — «даёт», INPUT — «использует»). */
    private IFocus<ItemStack> focus(RecipeIngredientRole role, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        IIngredientType<ItemStack> type = runtime.getIngredientManager()
                .getIngredientTypeChecked(ItemStack.class).orElse(null);
        if (type == null) {
            return null;
        }
        if (focusFactory == null) {
            focusFactory = new mezz.jei.library.focus.FocusFactory(runtime.getIngredientManager());
        }
        return focusFactory.createFocus(role, type, stack);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // Колесо над развёрнутым окном «Излишек» — прокрутка списка, а не зум.
        if (showLeftovers && loWinX >= 0 && mouseX >= loWinX && mouseX <= loWinX + loWinW
                && mouseY >= loWinY && mouseY <= loWinY + loWinH) {
            leftoverScroll += (int) (scrollY > 0 ? -1 : 1) * 1;
            if (leftoverScroll < 0) leftoverScroll = 0;
            return true;
        }
        float factor = scrollY > 0 ? 1.1f : 1 / 1.1f;
        float newScale = Math.max(MIN_SCALE, Math.min(2.5f, scale * factor));
        double wx = (mouseX / scale) + camX;
        double wy = (mouseY / scale) + camY;
        camX = wx - mouseX / newScale;
        camY = wy - mouseY / newScale;
        scale = newScale;
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button == 0 && hovered == null) {
            camX -= dx / scale;
            camY -= dy / scale;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    private CraftNode nodeAtScreen(double mouseX, double mouseY) {
        // screenX/screenY — итоговые экранные координаты из последнего кадра рендера
        // (collectVisible), т.е. хит-тест совпадает с тем, что нарисовано.
        // Идём в обратном порядке (дочерние узлы рисуются поверх родительских).
        for (int i = drawList.size() - 1; i >= 0; i--) {
            CraftNode n = drawList.get(i);
            if (mouseX >= n.screenX && mouseX <= n.screenX + NODE_W * scale
                    && mouseY >= n.screenY && mouseY <= n.screenY + NODE_H * scale) {
                return n;
            }
        }
        return null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
