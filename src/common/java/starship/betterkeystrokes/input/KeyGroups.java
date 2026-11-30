package starship.betterkeystrokes.input;

import com.mojang.blaze3d.platform.InputConstants;
import starship.betterkeystrokes.model.KeyGroup;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;

/**
 * Sorts a key or mouse button into a {@link KeyGroup} by the player's current bindings (not by fixed key codes),
 * so rebinding jump to J moves J into Movement and Space into Other. Read on every press, so
 * changes in Controls apply at once. A key bound to several actions goes to the first matching
 * group in the order Movement, Hotbar, Function.
 */
public final class KeyGroups {
    private KeyGroups() {
    }

    public static KeyGroup of(InputConstants.Key key, Options o) {
        if (boundTo(key, o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint)) {
            return KeyGroup.MOVEMENT;
        }
        if (boundTo(key, o.keyHotbarSlots) || boundTo(key, o.keySwapOffhand)) {
            return KeyGroup.HOTBAR;
        }
        if (boundTo(key, o.keyTogglePerspective, o.keyInventory, o.keyDrop, o.keyAttack, o.keyUse)) {
            return KeyGroup.FUNCTION;
        }
        return KeyGroup.OTHER;
    }

    private static boolean boundTo(InputConstants.Key key, KeyMapping... mappings) {
        for (KeyMapping mapping : mappings) {
            if (!mapping.isUnbound() && key.equals(InputConstants.getKey(mapping.saveString()))) {
                return true;
            }
        }
        return false;
    }
}
