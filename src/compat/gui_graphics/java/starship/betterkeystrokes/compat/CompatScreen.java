package starship.betterkeystrokes.compat;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A screen that draws through {@link Gfx}; 1.21.11: forwards {@code renderBackground / render}. */
public abstract class CompatScreen extends Screen {
    protected CompatScreen(Component title) {
        super(title);
    }

    @Override
    public final void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        drawBackground(new Gfx(graphics), mouseX, mouseY, partialTick);
    }

    @Override
    public final void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        draw(new Gfx(graphics), mouseX, mouseY, partialTick);
    }

    /** The vanilla background (blur / dirt); override to change it. */
    protected void drawBackground(Gfx graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics.raw(), mouseX, mouseY, partialTick);
    }

    /** The widgets; override to draw more. */
    protected void draw(Gfx graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics.raw(), mouseX, mouseY, partialTick);
    }
}
