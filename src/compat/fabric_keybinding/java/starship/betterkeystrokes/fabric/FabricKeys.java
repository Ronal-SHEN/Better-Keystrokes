package starship.betterkeystrokes.fabric;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;

/** Fabric API for 1.21.11: fabric-key-binding-api-v1. */
final class FabricKeys {
    private FabricKeys() {
    }

    static void register(KeyMapping mapping) {
        KeyBindingHelper.registerKeyBinding(mapping);
    }
}
