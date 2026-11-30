package starship.betterkeystrokes.fabric;

import starship.betterkeystrokes.BetterKeystrokes;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;

public final class BetterKeystrokesFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        BetterKeystrokes.init(FabricLoader.getInstance().getConfigDir());
        KeyMapping.Category.register(BetterKeystrokes.CATEGORY.id()); // equal to CATEGORY (a record)
        FabricKeys.register(BetterKeystrokes.OPEN_CONFIG);
    }
}
