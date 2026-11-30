package starship.betterkeystrokes.neoforge;

import starship.betterkeystrokes.BetterKeystrokes;
import starship.betterkeystrokes.screen.BKConfigScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@Mod(value = BetterKeystrokes.MOD_ID, dist = Dist.CLIENT)
public final class BetterKeystrokesNeoForge {
    public BetterKeystrokesNeoForge(IEventBus modBus, ModContainer container) {
        BetterKeystrokes.init(FMLPaths.CONFIGDIR.get());
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.registerCategory(BetterKeystrokes.CATEGORY);
            event.register(BetterKeystrokes.OPEN_CONFIG);
        });
        container.registerExtensionPoint(IConfigScreenFactory.class, (modContainer, parent) -> new BKConfigScreen(parent));
    }
}
