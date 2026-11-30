package starship.betterkeystrokes.compat;

import com.mojang.blaze3d.platform.InputConstants;

/** Key codes whose constant names differ between the GLFW (<= 26.2) and SDL (26.3+) backends. */
public final class InputCompat {
    public static final int KEY_LSUPER = InputConstants.KEY_LSUPER;
    public static final int KEY_RSUPER = InputConstants.KEY_RSUPER;

    private InputCompat() {
    }

    /** The keyboard key with the given {@code InputConstants.KEY_*} code. */
    public static InputConstants.Key keyboard(int code) {
        return InputConstants.Type.KEYSYM.getOrCreate(code);
    }
}
