package com.example.addon.mixins.Accessor;

import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientPlayerEntity.class)
public interface IClientPlayerEntity {
    @Accessor("lastYaw")
    void setLastYaw(float lastYaw);

    @Accessor("lastPitch")
    void setLastPitch(float lastPitch);

    @Accessor("ticksSinceLastPositionPacketSent")
    void setTicksSinceLastPositionPacketSent(int ticks);
}
