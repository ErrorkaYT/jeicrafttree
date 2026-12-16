package com.example.jeicrafttree.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * Настраиваемые бинды мода (категория «jeicrafttree.keys» в «Управлении»).
 * Регистрация — через RegisterKeyMappingsEvent (шина МОДА, см. ClientEvents.registerAll);
 * обработка — InputEvent.Key (игровая шина) с keyMapping.consumeClick().
 */
public final class ModKeyMappings {

    public static final String CATEGORY = "jeicrafttree.keys";

    /** K — открыть список избранных деревьев крафта. */
    public static final KeyMapping OPEN_FAVORITES = new KeyMapping(
            "key.jeicrafttree.open_favorites", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, CATEGORY);

    /** F — добавить/убрать текущее дерево в избранное (внутри RecipeTreeScreen). */
    public static final KeyMapping TOGGLE_FAVORITE = new KeyMapping(
            "key.jeicrafttree.toggle_favorite", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F, CATEGORY);

    /** X — отметить/снять «Сделано» у узла под курсором (внутри RecipeTreeScreen). */
    public static final KeyMapping TOGGLE_NODE_DONE = new KeyMapping(
            "key.jeicrafttree.toggle_node_done", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X, CATEGORY);

    /** R — переключить вариант тега/альтернативы у узла под курсором (внутри RecipeTreeScreen). */
    public static final KeyMapping CYCLE_ALTERNATIVE = new KeyMapping(
            "key.jeicrafttree.cycle_alternative", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);

    private ModKeyMappings() {}
}
