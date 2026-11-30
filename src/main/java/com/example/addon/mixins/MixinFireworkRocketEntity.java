package com.example.addon.mixins;

import com.example.addon.Manager.RotationManager;
import com.example.addon.events.impl.FireworkShooterRotationEvent;
import com.example.addon.mixins.Accessor.IFireworkRocketEntityAccessor;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FireworkRocketEntity.class)
public class MixinFireworkRocketEntity {

    @Inject(method = "tick",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/LivingEntity;getRotationVector()Lnet/minecraft/util/math/Vec3d;"))
    private void onTick(CallbackInfo ci) {
        FireworkRocketEntity self = (FireworkRocketEntity) (Object) this;
        Entity owner = self.getOwner();
        if (owner instanceof LivingEntity shooter) {
            FireworkShooterRotationEvent event = FireworkShooterRotationEvent.get(
                shooter, shooter.getYaw(), shooter.getPitch()
            );
            RotationManager.postEvent(event);
            if (event.isCancelled()) {
                // 只修改 shooter 的朝向，继续执行原 tick 逻辑（保留鞘翅加速）
                shooter.setYaw(event.yaw);
                shooter.setPitch(event.pitch);
                // 不调用 ci.cancel()
            } else {
                shooter.setYaw(event.yaw);
                shooter.setPitch(event.pitch);
            }
        }
    }
}
