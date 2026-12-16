package com.example.jeicrafttree;

import com.example.jeicrafttree.client.ClientEvents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;

/**
 * Точка входа мода.
 *
 * Классы/конструкции NeoForge (Mod, IEventBus, ModList) — стандартный NeoForge-API,
 * не из приложенного JEI JAR; см. README, раздел «Ограничения и неподтверждённое».
 */
@Mod(CraftTree.MODID)
public class CraftTree {

    public static final String MODID = "jeicrafttree";

    private static final org.apache.logging.log4j.Logger LOGGER =
            org.apache.logging.log4j.LogManager.getLogger("jeicrafttree-debug");

    /** Отладочное логирование: включается ключом -Djeicrafttree.debug=true.
     *  В релизе мод молчит (никакого спама в latest.log). */
    public static final boolean DEBUG = Boolean.getBoolean("jeicrafttree.debug");

    private static void dbg(String msg) {
        if (DEBUG) {
            LOGGER.info("[JEICRAFTTREE] {}", msg);
        }
    }

    public CraftTree(IEventBus modEventBus) {
        dbg("=== CraftTree constructor START ===");

        // JEI — клиентская зависимость; без неё мод бездействует.
        dbg("jei loaded? " + ModList.get().isLoaded("jei"));
        if (ModList.get().isLoaded("jei")) {
            try {
                ClientEvents.registerAll(modEventBus);
                dbg("registerAll OK");
            } catch (Throwable t) {
                dbg("registerIfClient FAILED: " + t.getClass().getName() + ": " + t.getMessage());
            }
        }
        dbg("=== CraftTree constructor END ===");
    }
}
