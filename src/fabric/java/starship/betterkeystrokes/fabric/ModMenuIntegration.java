package starship.betterkeystrokes.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import starship.betterkeystrokes.screen.BKConfigScreen;

/** Adds the settings button to Mod Menu (optional dependency). */
public final class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return BKConfigScreen::new;
    }
}
