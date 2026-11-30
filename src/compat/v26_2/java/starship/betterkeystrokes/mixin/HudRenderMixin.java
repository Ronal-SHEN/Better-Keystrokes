package starship.betterkeystrokes.mixin;

import starship.betterkeystrokes.compat.Gfx;
import starship.betterkeystrokes.render.KeystrokeHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft 26.2+ draws the in-game HUD in {@link Hud}. */
@Mixin(Hud.class)
public abstract class HudRenderMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void bk$afterHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        KeystrokeHud.renderInGame(new Gfx(graphics));
    }
}
