package com.example.addon.mixins;

import com.example.addon.Manager.RotationManager;
import com.example.addon.events.Event;
import com.example.addon.events.impl.TravelEvent;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public class MixinLivingEntity {
    @Inject(method = "travel", at = @At("HEAD"))
    private void onTravelPre(Vec3d movementInput, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self instanceof PlayerEntity) {
            RotationManager.postEvent(TravelEvent.get(Event.Stage.Pre, (PlayerEntity) self));
        }
    }

    @Inject(method = "travel", at = @At("TAIL"))
    private void onTravelPost(Vec3d movementInput, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self instanceof PlayerEntity) {
            RotationManager.postEvent(TravelEvent.get(Event.Stage.Post, (PlayerEntity) self));
        }
    }
}
