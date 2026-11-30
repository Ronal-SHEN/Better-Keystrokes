package starship.betterkeystrokes.mixin;

import starship.betterkeystrokes.input.StrokeRecorder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Inject(method = "onButton", at = @At("HEAD"))
    private void bk$onButton(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (window == Minecraft.getInstance().getWindow().handle()) {
            StrokeRecorder.onMouseButton(info.button(), action);
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"))
    private void bk$onScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
        if (window == Minecraft.getInstance().getWindow().handle()) {
            StrokeRecorder.onScroll(yOffset);
        }
    }
}
