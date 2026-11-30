package starship.betterkeystrokes;

import com.mojang.blaze3d.platform.InputConstants;
import starship.betterkeystrokes.compat.Compat;
import starship.betterkeystrokes.config.BKConfig;
import starship.betterkeystrokes.input.StrokeRecorder;
import starship.betterkeystrokes.screen.BKConfigScreen;
import starship.betterkeystrokes.selftest.SelfTest;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/** Loader independent entry point; the Fabric and NeoForge classes only forward to this. */
public final class BetterKeystrokes {
    public static final String MOD_ID = "betterkeystrokes";
    public static final Logger LOGGER = LoggerFactory.getLogger("Better Keystrokes");

    /**
     * Our own group in Controls ("Better Keystrokes"), not vanilla's Miscellaneous. The loader code
     * registers it: Fabric via {@code KeyMapping.Category.register}, NeoForge via its key mapping event.
     */
    public static final KeyMapping.Category CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
    /** Opens the settings screen. Unbound by default; set it in Controls. Registered by the loader code. */
    public static final KeyMapping OPEN_CONFIG = new KeyMapping("key.betterkeystrokes.config",
            InputConstants.UNKNOWN.getValue(), CATEGORY);
    // The hold-for-history key is not a KeyMapping: it is set in our own settings screen (BKConfig.historyKey),
    // where players actually see it.

    private BetterKeystrokes() {
    }

    public static void init(Path configDir) {
        BKConfig.load(configDir.resolve(MOD_ID + ".json"));
        SelfTest.initIfEnabled();
    }

    public static void onClientTick(Minecraft mc) {
        StrokeRecorder.onClientTick(mc);
        while (OPEN_CONFIG.consumeClick()) {
            if (Compat.screen(mc) == null) {
                Compat.setScreen(mc, new BKConfigScreen(null));
            }
        }
        SelfTest.tick(mc);
    }
}
