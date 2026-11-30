package com.example.addon.mixins;

import com.example.addon.Manager.RotationManager;
import com.example.addon.events.Event;
import com.example.addon.events.impl.SendMovementPacketsEvent;
import com.example.addon.events.impl.TickEvent;
import com.example.addon.events.impl.TickMovementEvent;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.Input;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerEntity.class)
public abstract class MixinClientPlayerEntity extends AbstractClientPlayerEntity {

    @Shadow public Input input;
    @Final @Shadow protected MinecraftClient client;

    @Shadow private double lastX;
    @Shadow private double lastBaseY;
    @Shadow private double lastZ;
    @Shadow private int ticksSinceLastPositionPacketSent;
    @Shadow private float lastYaw;
    @Shadow private float lastPitch;

    @Unique private float preYaw;
    @Unique private float prePitch;
    @Unique private boolean rotationActive;
    @Unique private float serverYaw;
    @Unique private float serverPitch;

    public MixinClientPlayerEntity(ClientWorld world, GameProfile profile) {
        super(world, profile);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void tickHead(CallbackInfo ci) {
        RotationManager.postEvent(TickEvent.get(Event.Stage.Pre));
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void tickReturn(CallbackInfo ci) {
        RotationManager.postEvent(TickEvent.get(Event.Stage.Post));
    }

    @Unique
    private void rotation() {
        rotationActive = true;
        preYaw = this.getYaw();
        prePitch = this.getPitch();

        SendMovementPacketsEvent event = SendMovementPacketsEvent.get(preYaw, prePitch);
        RotationManager.postEvent(event);

        serverYaw = event.getYaw();
        serverPitch = event.getPitch();

        this.setYaw(serverYaw);
        this.setPitch(serverPitch);
    }

    @Inject(method = "sendMovementPackets", at = @At("HEAD"))
    private void onSendMovementPacketsHead(CallbackInfo info) {
        this.rotation();
    }

    @Inject(method = "sendMovementPackets", at = @At("TAIL"))
    private void onSendMovementPacketsTail(CallbackInfo info) {
        if (rotationActive) {
            this.setYaw(preYaw);
            this.setPitch(prePitch);
            rotationActive = false;
        }
    }

    @Inject(method = "tickMovement", at = @At("HEAD"))
    private void onTickMovement(CallbackInfo ci) {
        RotationManager.postEvent(TickMovementEvent.INSTANCE);
    }

    public float getServerYaw() { return serverYaw; }
    public float getServerPitch() { return serverPitch; }
}
