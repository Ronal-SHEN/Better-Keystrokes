package starship.betterkeystrokes.mixin;

import starship.betterkeystrokes.compat.Gfx;
import starship.betterkeystrokes.render.KeystrokeHud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class ScreenMixin {
    /** After the whole screen (incl. tooltips) so inventory clicks are visible on top. */
    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("TAIL"))
    private void bk$afterScreen(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        KeystrokeHud.renderOverScreen((Screen) (Object) this, new Gfx(graphics));
    }
}
