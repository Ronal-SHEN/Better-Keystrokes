package starship.betterkeystrokes.mixin;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Used by the self test to feed mouse events through the real input pipeline. */
@Mixin(MouseHandler.class)
public interface MouseHandlerInvoker {
    @Invoker("onButton")
    void bk$onButton(long window, MouseButtonInfo info, int action);

    @Invoker("onScroll")
    void bk$onScroll(long window, double xOffset, double yOffset);
}
