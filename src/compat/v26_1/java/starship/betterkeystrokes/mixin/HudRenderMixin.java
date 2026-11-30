package starship.betterkeystrokes.mixin;

import starship.betterkeystrokes.compat.Gfx;
import starship.betterkeystrokes.render.KeystrokeHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft 26.1.x draws the in-game HUD in {@link Gui}. */
@Mixin(Gui.class)
public abstract class HudRenderMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void bk$afterHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        KeystrokeHud.renderInGame(new Gfx(graphics));
    }
}
