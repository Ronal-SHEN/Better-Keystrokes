package starship.betterkeystrokes.render;

import starship.betterkeystrokes.model.EnvEvent;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** How environment events are shown: as text ("Hit"). */
public final class EnvStyles {
    private EnvStyles() {
    }

    /** Icons of the pixel font (unused while the HUD is plain text). */
    public static char envGlyph(EnvEvent event) {
        return switch (event) {
            case HIT -> Glyphs.HIT;
        };
    }

    public static Component envText(EnvEvent event) {
        return Component.translatable("betterkeystrokes.env." + event.name().toLowerCase(Locale.ROOT));
    }
}
