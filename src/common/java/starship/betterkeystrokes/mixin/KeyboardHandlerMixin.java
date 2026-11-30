package starship.betterkeystrokes.mixin;

import starship.betterkeystrokes.input.StrokeRecorder;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    /** Every key event of the game window passes through here, before screens or key mappings see it. */
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void bk$onKeyPress(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (window == Minecraft.getInstance().getWindow().handle()) {
            StrokeRecorder.onKey(action, event);
        }
    }
}
