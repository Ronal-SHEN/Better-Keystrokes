package starship.betterkeystrokes.render;

import com.mojang.blaze3d.platform.InputConstants;
import starship.betterkeystrokes.compat.InputCompat;
import net.minecraft.util.Util;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Short key names ("Space", "Ctrl", "Mouse1") and pixel icons; the HUD draws icons only for the mouse. */
public final class KeyLabels {
    /** Glyph (or {@link Glyphs#NONE}) plus short text; either may be shown depending on settings. */
    public record Label(char glyph, String text) {
        public boolean hasGlyph() {
            return glyph != Glyphs.NONE;
        }
    }

    private static final Map<Integer, Label> KEYBOARD = new HashMap<>();

    static {
        boolean mac = Util.getPlatform() == Util.OS.OSX;
        put(InputConstants.KEY_SPACE, Glyphs.SPACE, "Space");
        put(InputConstants.KEY_LSHIFT, Glyphs.SHIFT, "Shift");
        put(InputConstants.KEY_RSHIFT, Glyphs.SHIFT, "RShift");
        put(InputConstants.KEY_LCONTROL, Glyphs.CTRL, "Ctrl");
        put(InputConstants.KEY_RCONTROL, Glyphs.CTRL, "RCtrl");
        put(InputConstants.KEY_LALT, Glyphs.ALT, mac ? "Opt" : "Alt");
        put(InputConstants.KEY_RALT, Glyphs.ALT, mac ? "ROpt" : "RAlt");
        put(InputCompat.KEY_LSUPER, mac ? Glyphs.COMMAND : Glyphs.SUPER, mac ? "Cmd" : "Win");
        put(InputCompat.KEY_RSUPER, mac ? Glyphs.COMMAND : Glyphs.SUPER, mac ? "RCmd" : "RWin");
        put(InputConstants.KEY_TAB, Glyphs.TAB, "Tab");
        put(InputConstants.KEY_CAPSLOCK, Glyphs.CAPS, "Caps");
        put(InputConstants.KEY_RETURN, Glyphs.ENTER, "Enter");
        put(InputConstants.KEY_NUMPADENTER, Glyphs.ENTER, "Enter");
        put(InputConstants.KEY_BACKSPACE, Glyphs.BACKSPACE, "Bksp");
        put(InputConstants.KEY_ESCAPE, Glyphs.NONE, "Esc");
        put(InputConstants.KEY_DELETE, Glyphs.NONE, "Del");
        put(InputConstants.KEY_INSERT, Glyphs.NONE, "Ins");
        put(InputConstants.KEY_HOME, Glyphs.NONE, "Home");
        put(InputConstants.KEY_END, Glyphs.NONE, "End");
        put(InputConstants.KEY_PAGEUP, Glyphs.NONE, "PgUp");
        put(InputConstants.KEY_PAGEDOWN, Glyphs.NONE, "PgDn");
        put(InputConstants.KEY_UP, Glyphs.ARROW_UP, "Up");
        put(InputConstants.KEY_DOWN, Glyphs.ARROW_DOWN, "Down");
        put(InputConstants.KEY_LEFT, Glyphs.ARROW_LEFT, "Left");
        put(InputConstants.KEY_RIGHT, Glyphs.ARROW_RIGHT, "Right");
        put(InputConstants.KEY_PRINTSCREEN, Glyphs.NONE, "PrtSc");
        put(InputConstants.KEY_PAUSE, Glyphs.NONE, "Pause");
        put(InputConstants.KEY_NUMLOCK, Glyphs.NONE, "NumLk");
        put(InputConstants.KEY_SCROLLLOCK, Glyphs.NONE, "ScrLk");
        int[] fKeys = {InputConstants.KEY_F1, InputConstants.KEY_F2, InputConstants.KEY_F3, InputConstants.KEY_F4,
                InputConstants.KEY_F5, InputConstants.KEY_F6, InputConstants.KEY_F7, InputConstants.KEY_F8,
                InputConstants.KEY_F9, InputConstants.KEY_F10, InputConstants.KEY_F11, InputConstants.KEY_F12};
        for (int i = 0; i < fKeys.length; i++) {
            put(fKeys[i], Glyphs.NONE, "F" + (i + 1));
        }
        int[] numpad = {InputConstants.KEY_NUMPAD0, InputConstants.KEY_NUMPAD1, InputConstants.KEY_NUMPAD2,
                InputConstants.KEY_NUMPAD3, InputConstants.KEY_NUMPAD4, InputConstants.KEY_NUMPAD5,
                InputConstants.KEY_NUMPAD6, InputConstants.KEY_NUMPAD7, InputConstants.KEY_NUMPAD8,
                InputConstants.KEY_NUMPAD9};
        for (int i = 0; i < numpad.length; i++) {
            put(numpad[i], Glyphs.NONE, "Num" + i);
        }
    }

    private KeyLabels() {
    }

    private static void put(int code, char glyph, String text) {
        KEYBOARD.put(code, new Label(glyph, text));
    }

    public static Label of(InputConstants.Key key) {
        if (key.getType() == InputConstants.Type.MOUSE) {
            return mouse(key.getValue());
        }
        Label known = KEYBOARD.get(key.getValue());
        if (known != null) {
            return known;
        }
        // Letters, digits and punctuation: use the layout aware name the game shows in Controls.
        String name = key.getDisplayName().getString();
        if (name.length() <= 2) {
            name = name.toUpperCase(Locale.ROOT);
        }
        return new Label(Glyphs.NONE, name);
    }

    /**
     * Mouse1 = left, Mouse2 = right, Mouse3 = middle, Mouse4 / Mouse5 = side buttons. Mapped one by
     * one: GLFW (<= 26.2) and SDL (26.3+) order left / right / middle differently.
     */
    private static Label mouse(int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) return new Label(Glyphs.MOUSE_LEFT, "Mouse1");
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) return new Label(Glyphs.MOUSE_RIGHT, "Mouse2");
        if (button == InputConstants.MOUSE_BUTTON_MIDDLE) return new Label(Glyphs.MOUSE_MIDDLE, "Mouse3");
        if (button == InputConstants.MOUSE_BUTTON_4) return new Label(Glyphs.MOUSE_BACK, "Mouse4");
        if (button == InputConstants.MOUSE_BUTTON_5) return new Label(Glyphs.MOUSE_FORWARD, "Mouse5");
        return new Label(Glyphs.MOUSE, "Mouse" + (button - InputConstants.MOUSE_BUTTON_LEFT + 1));
    }
}
