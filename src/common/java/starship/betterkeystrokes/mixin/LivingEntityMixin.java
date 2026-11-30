package starship.betterkeystrokes.mixin;

import starship.betterkeystrokes.input.StrokeRecorder;
import starship.betterkeystrokes.model.EnvEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    /**
     * Client side: the server told us this entity took damage. Only an attack by another creature
     * (a mob, an animal, another player, or their arrow / trident / fireball ...) counts as a hit;
     * falling, fire, explosions and wind charges without such an attacker, or damage the player
     * caused itself, do not.
     */
    @Inject(method = "handleDamageEvent", at = @At("HEAD"))
    private void bk$onDamageEvent(DamageSource source, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if ((Object) this == mc.player && attackedByAnother(source, mc.player)) {
            String type = source.typeHolder().unwrapKey().map(k -> k.identifier().getPath()).orElse("generic");
            StrokeRecorder.onEnv(EnvEvent.HIT, type);
        }
    }

    private static boolean attackedByAnother(DamageSource source, Entity self) {
        Entity attacker = source.getEntity(); // who is responsible, e.g. the skeleton behind an arrow
        if (attacker == null) {
            attacker = source.getDirectEntity();
        }
        return attacker instanceof LivingEntity && attacker != self;
    }
}
