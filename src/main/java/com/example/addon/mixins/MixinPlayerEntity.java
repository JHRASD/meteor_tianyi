package com.example.addon.mixins;

import com.example.addon.Manager.RotationManager;
import com.example.addon.events.Event;
import com.example.addon.events.impl.JumpEvent;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntity.class)
public class MixinPlayerEntity {
    @Inject(method = "jump", at = @At("HEAD"))
    private void onJumpPre(CallbackInfo ci) {
        RotationManager.postEvent(JumpEvent.get(Event.Stage.Pre));
    }

    @Inject(method = "jump", at = @At("TAIL"))
    private void onJumpPost(CallbackInfo ci) {
        RotationManager.postEvent(JumpEvent.get(Event.Stage.Post));
    }
}
