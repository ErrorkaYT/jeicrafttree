package com.example.jeicrafttree.tree;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * Снимок «что уже есть» на момент ОТКРЫТИЯ дерева — для счётчика «осталось добыть»
 * в панели «Итого к добыче»:
 *  - инвентарь игрока (всегда);
 *  - открытый контейнер (сундук и т.п.), если дерево открыто из его меню (в т.ч.
 *    через экран рецептов JEI: RecipesGui.getParentScreen() → сундук);
 *  - ME-сеть AE2, если в этот момент был открыт ME-терминал: его клиентский
 *    репозиторий (MEStorageMenu.getClientRepo() → Repo.getAllEntries()). AE2 —
 *    необязательная зависимость, всё через reflection (классов AE2 может не быть).
 *
 * Считаем только ПРЕДМЕТЫ (жидкости/энергия ME-сети игнорируются); количество
 * суммируется по registry id предмета.
 */
public final class AvailableItems {

    /** item id → суммарное количество в инвентаре/контейнере/ME-сети. */
    private final Map<ResourceLocation, Long> counts;
    private final boolean fromContainer;
    private final boolean fromMe;

    private AvailableItems(Map<ResourceLocation, Long> counts, boolean fromContainer, boolean fromMe) {
        this.counts = counts;
        this.fromContainer = fromContainer;
        this.fromMe = fromMe;
    }

    public static AvailableItems empty() {
        return new AvailableItems(Map.of(), false, false);
    }

    /** Снимок: инвентарь игрока + (если был открыт) контейнер / ME-терминал AE2. */
    public static AvailableItems snapshot(@Nullable Minecraft mc, @Nullable Screen parent) {
        if (mc == null || mc.player == null) {
            return empty();
        }
        LocalPlayer player = mc.player;
        Map<ResourceLocation, Long> counts = new HashMap<>();
        // 1) Инвентарь игрока (слоты 0..35 + броня + вторая рука).
        for (ItemStack s : player.getInventory().items) {
            add(counts, s);
        }
        for (ItemStack s : player.getInventory().armor) {
            add(counts, s);
        }
        for (ItemStack s : player.getInventory().offhand) {
            add(counts, s);
        }
        // 2) Экран-источник: если дерево открыто с экрана рецептов JEI — смотрим его
        //    родительский экран (сундук / терминал AE2, с которого зашли в JEI).
        Screen src = resolveSourceScreen(parent);
        // 3) AE2: ME-терминал/интерфейс (репозиторий сети на клиенте).
        boolean me = addAe2(src, counts);
        // 4) Обычный контейнер (сундук и т.п.) — слоты меню, КРОМЕ инвентаря игрока
        //    (он уже учтён выше; слоты игрока в ChestMenu имеют container == inventory).
        boolean container = false;
        if (!me && src instanceof AbstractContainerScreen<?> cs) {
            try {
                AbstractContainerMenu menu = cs.getMenu();
                if (menu != null && menu != player.inventoryMenu) {
                    for (Slot slot : menu.slots) {
                        if (slot == null || slot.container == player.getInventory()) {
                            continue;
                        }
                        ItemStack s = slot.getItem();
                        if (s != null && !s.isEmpty()) {
                            add(counts, s);
                            container = true;
                        }
                    }
                }
            } catch (Throwable ignore) {
                // чужое меню со странными слотами — просто не учитываем
            }
        }
        return new AvailableItems(counts, container, me);
    }

    private static void add(Map<ResourceLocation, Long> counts, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        add(counts, stack, Math.max(1, stack.getCount()));
    }

    private static void add(Map<ResourceLocation, Long> counts, ItemStack stack, long amount) {
        if (stack == null || stack.isEmpty() || amount <= 0) {
            return;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        counts.merge(id, amount, Long::sum);
    }

    /**
     * Экран, с которого реально пришли: если parent — экран рецептов JEI,
     * разворачиваем его родителя (RecipesGui.getParentScreen()).
     */
    @Nullable
    private static Screen resolveSourceScreen(@Nullable Screen parent) {
        Screen s = parent;
        for (int i = 0; i < 4 && s != null; i++) {
            if (s instanceof mezz.jei.gui.recipes.RecipesGui gui) {
                s = gui.getParentScreen().orElse(null);
                continue;
            }
            break;
        }
        return s;
    }

    /**
     * AE2 (необязательно): если открыт ME-терминал/интерфейс — читаем клиентский
     * репозиторий сети: screen.getMenu() → getClientRepo() → getAllEntries() →
     * GridInventoryEntry.getWhat()/getStoredAmount() (AEItemKey → getItem()).
     * Всё через reflection: без AE2 классы не загружаются, исключения глушатся.
     *
     * @return true, если ME-сеть была открыта и её предметы добавлены в counts
     */
    private static boolean addAe2(@Nullable Screen screen, Map<ResourceLocation, Long> counts) {
        if (screen == null) {
            return false;
        }
        try {
            Object menu;
            try {
                Method getMenu = screen.getClass().getMethod("getMenu");
                menu = getMenu.invoke(screen);
            } catch (Throwable ignore) {
                return false; // не контейнерный экран (или не AE2)
            }
            if (menu == null) {
                return false;
            }
            Object repo;
            try {
                repo = menu.getClass().getMethod("getClientRepo").invoke(menu);
            } catch (Throwable ignore) {
                return false; // меню не AE2-терминал
            }
            if (repo == null) {
                return false;
            }
            Object entriesObj = repo.getClass().getMethod("getAllEntries").invoke(repo);
            if (!(entriesObj instanceof Collection<?> entries)) {
                return false;
            }
            boolean any = false;
            for (Object entry : entries) {
                try {
                    Object what = entry.getClass().getMethod("getWhat").invoke(entry);
                    Object amountObj = entry.getClass().getMethod("getStoredAmount").invoke(entry);
                    if (what == null || !(amountObj instanceof Number amount) || amount.longValue() <= 0) {
                        continue;
                    }
                    // только предметы: appeng.api.stacks.AEItemKey (жидкости и пр. — мимо)
                    if (!"appeng.api.stacks.AEItemKey".equals(what.getClass().getName())) {
                        continue;
                    }
                    Object itemObj = what.getClass().getMethod("getItem").invoke(what);
                    if (itemObj instanceof Item item) {
                        add(counts, new ItemStack(item), amount.longValue());
                        any = true;
                    }
                } catch (Throwable ignore) {
                    // одна битая строка ME-репозитория не должна ломать остальные
                }
            }
            return any;
        } catch (Throwable ignore) {
            return false;
        }
    }

    /** Есть ли хоть что-то в снимке (иначе счётчик не показываем). */
    public boolean hasAny() {
        return !counts.isEmpty();
    }

    public boolean fromContainer() {
        return fromContainer;
    }

    public boolean fromMe() {
        return fromMe;
    }

    /**
     * Сколько предметов уже есть для ключа итогов. Ключ — либо registry id
     * предмета, либо location ТЕГА (Totals агрегирует руду по тегу): для тега
     * суммируем всё, что в снимке подходит под этот тег.
     */
    public long have(ResourceLocation key) {
        if (counts.isEmpty()) {
            return 0;
        }
        Long direct = counts.get(key);
        if (direct != null) {
            return direct;
        }
        TagKey<Item> tag = TagKey.create(Registries.ITEM, key);
        long sum = 0;
        for (Map.Entry<ResourceLocation, Long> e : counts.entrySet()) {
            Item item = BuiltInRegistries.ITEM.get(e.getKey());
            if (item == null || item == net.minecraft.world.item.Items.AIR) {
                continue;
            }
            ItemStack st = new ItemStack(item);
            if (st.is(tag)) {
                sum += e.getValue();
            }
        }
        return sum;
    }
}
