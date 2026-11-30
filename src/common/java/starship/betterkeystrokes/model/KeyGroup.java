package starship.betterkeystrokes.model;

/**
 * Keys and mouse buttons are sorted into these groups by what they are bound to in Controls, so
 * each group can be hidden on its own; the mouse wheel always counts as {@link #FUNCTION}. See {@link starship.betterkeystrokes.input.KeyGroups}.
 */
public enum KeyGroup {
    /** Walk forward / back / left / right, jump, sneak, sprint. */
    MOVEMENT,
    /** Hotbar slots 1-9 and swap item with off hand. */
    HOTBAR,
    /** Toggle perspective, open inventory, drop item, attack, use item (left / right click), and the wheel. */
    FUNCTION,
    /** Everything else: other vanilla / mod bindings and unbound keys. */
    OTHER
}
