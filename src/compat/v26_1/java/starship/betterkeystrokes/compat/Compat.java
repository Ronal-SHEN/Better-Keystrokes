package starship.betterkeystrokes.compat;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import org.jspecify.annotations.Nullable;

/** Minecraft 26.1.x: screens and the HUD still live directly on {@link Minecraft} / {@code Gui}. */
public final class Compat {
    private Compat() {
    }

    public static @Nullable Screen screen(Minecraft mc) {
        return mc.screen;
    }

    public static void setScreen(Minecraft mc, @Nullable Screen screen) {
        mc.setScreen(screen);
    }

    public static RenderTarget mainRenderTarget(Minecraft mc) {
        return mc.getMainRenderTarget();
    }

    /** F1 pressed. */
    public static boolean isHudHidden(Minecraft mc) {
        return mc.options.hideGui;
    }

    /** Loading overlay (resource reload) is showing. */
    public static boolean hasOverlay(Minecraft mc) {
        return mc.getOverlay() != null;
    }

    /** Settings of a new world that allows commands (the self test creates one). */
    public static LevelSettings newWorldSettings(String name, GameType gameType, Difficulty difficulty) {
        return new LevelSettings(name, gameType, new LevelSettings.DifficultySettings(difficulty, false, false), true,
                WorldDataConfiguration.DEFAULT);
    }
}
