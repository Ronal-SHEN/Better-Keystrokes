package starship.betterkeystrokes.compat;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2fStack;

/**
 * The few GUI drawing calls the mod makes. 26.x: {@link GuiGraphicsExtractor} (1.21.11 has the same
 * calls on {@code GuiGraphics} under older names, see the gui_graphics overlay).
 */
public final class Gfx {
    private final GuiGraphicsExtractor g;

    public Gfx(GuiGraphicsExtractor g) {
        this.g = g;
    }

    public GuiGraphicsExtractor raw() {
        return g;
    }

    public int guiWidth() {
        return g.guiWidth();
    }

    public int guiHeight() {
        return g.guiHeight();
    }

    public Matrix3x2fStack pose() {
        return g.pose();
    }

    /** Everything drawn after this goes on top of everything drawn before. */
    public void nextStratum() {
        g.nextStratum();
    }

    public void fill(int x0, int y0, int x1, int y1, int argb) {
        g.fill(x0, y0, x1, y1, argb);
    }

    public void outline(int x, int y, int width, int height, int argb) {
        g.outline(x, y, width, height, argb);
    }

    public void text(Font font, String text, int x, int y, int argb, boolean shadow) {
        g.text(font, text, x, y, argb, shadow);
    }

    public void text(Font font, Component text, int x, int y, int argb, boolean shadow) {
        g.text(font, text, x, y, argb, shadow);
    }

    public void centeredText(Font font, Component text, int x, int y, int argb) {
        g.centeredText(font, text, x, y, argb);
    }
}
