package starship.betterkeystrokes.fabric;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/** Fabric API for 26.x: fabric-key-mapping-api-v1. */
final class FabricKeys {
    private FabricKeys() {
    }

    static void register(KeyMapping mapping) {
        KeyMappingHelper.registerKeyMapping(mapping);
    }
}
