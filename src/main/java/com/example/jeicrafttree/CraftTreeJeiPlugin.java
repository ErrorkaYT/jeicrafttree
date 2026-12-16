package com.example.jeicrafttree;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.recipe.advanced.IRecipeButtonControllerFactory;
import mezz.jei.api.registration.IAdvancedRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import com.example.jeicrafttree.jeibutton.CraftTreeButtonFactory;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.helpers.IJeiHelpers;
import net.minecraft.resources.ResourceLocation;

/**
 * JEI-плагин, перехватывающий рантайм JEI.
 *
 * Подтверждённые по приложенному JAR (jei-1.21.1-neoforge-19.64.0.455.jar) вызовы:
 *  - @JeiPlugin — mezz.jei.api.JeiPlugin (аннотация);
 *  - IModPlugin.getPluginUid() / onRuntimeAvailable(IJeiRuntime) — mezz.jei.api.IModPlugin;
 *  - IJeiRuntime — mezz.jei.api.runtime.IJeiRuntime (геттеры getRecipeManager/getRecipesGui/
 *    getIngredientManager/getIngredientListOverlay/getJeiHelpers).
 */
@JeiPlugin
public class CraftTreeJeiPlugin implements IModPlugin {

    /** Рантайм JEI; заполняется в onRuntimeAvailable. Null до инициализации JEI. */
    public static volatile IJeiRuntime runtime;

    /** ВРЕМЕННАЯ ДИАГНОСТИКА: пишет мимо log4j. */
    private static void dbg(String msg) {
        try {
            java.nio.file.Files.writeString(
                    java.nio.file.Path.of("crafttree-debug.txt"),
                    "[PLUGIN] " + msg + System.lineSeparator(),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignore) {
        }
    }

    @Override
    public ResourceLocation getPluginUid() {
        dbg("getPluginUid called");
        // ResourceLocation.fromNamespaceAndPath — ванильный API (NeoForge 1.21).
        return ResourceLocation.fromNamespaceAndPath(CraftTree.MODID, "craft_tree");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        dbg("onRuntimeAvailable called");
        // IModPlugin.onRuntimeAvailable(IJeiRuntime) — подтверждено в JAR.
        runtime = jeiRuntime;
    }

    @Override
    public void registerAdvanced(IAdvancedRegistration registration) {
        // IModPlugin.registerAdvanced(IAdvancedRegistration) — default-метод,
        // подтверждён в mezz/jei/api/IModPlugin.java:165.
        // IAdvancedRegistration.addRecipeButtonFactory(IRecipeButtonControllerFactory)
        // — подтверждён в mezz/jei/api/registration/IAdvancedRegistration.java:63 (since 19.27.0).
        // IAdvancedRegistration.getJeiHelpers() — подтверждено в JAR (строка 24).
        // IJeiHelpers.getGuiHelper() — mezz/jei/api/helpers/IJeiHelpers.java:27.
        dbg("registerAdvanced called, registering button factory");
        IGuiHelper guiHelper = registration.getJeiHelpers().getGuiHelper();
        IRecipeButtonControllerFactory factory = new CraftTreeButtonFactory(guiHelper);
        registration.addRecipeButtonFactory(factory);
        dbg("registerAdvanced: button factory added");
    }
}
