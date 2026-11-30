package com.example.addon.utils.entity;

import com.mojang.authlib.GameProfile;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import java.util.ArrayList;

public class CopyPlayerEntity extends PlayerEntity {
    private final boolean onGround;

    public CopyPlayerEntity(PlayerEntity player) {
        this(player, false, 0.0, 0, 0, false, false, false, false);
    }

    public CopyPlayerEntity(PlayerEntity player, boolean effect) {
        super(player.getWorld(), player.getBlockPos(), player.getYaw(),
            new GameProfile(player.getGameProfile().getId(), player.getGameProfile().getName()));

        this.copyPositionAndRotation(player);
        this.prevX = player.prevX;
        this.prevZ = player.prevZ;
        this.prevY = player.prevY;
        this.bodyYaw = player.bodyYaw;
        this.headYaw = player.headYaw;
        this.handSwingProgress = player.handSwingProgress;
        this.handSwingTicks = player.handSwingTicks;

        // ★ 修复：LimbAnimator 的 pos 是 private，被移除了
        // this.limbAnimator.pos = player.limbAnimator.getPos();

        this.touchingWater = player.isTouchingWater();
        this.setSneaking(player.isSneaking());
        this.setPose(player.getPose());
        this.setFlag(7, player.isFallFlying());
        this.onGround = player.isOnGround();
        this.setOnGround(this.onGround);
        this.setVelocity(player.getVelocity());
        this.getInventory().clone(player.getInventory());

        if (effect) {
            for (StatusEffectInstance se : new ArrayList<>(player.getStatusEffects())) {
                this.addStatusEffect(se);
            }
        }

        this.setAbsorptionAmountUnclamped(player.getAbsorptionAmount());
        this.setHealth(player.getHealth());
        this.setBoundingBox(player.getBoundingBox());
    }

    public CopyPlayerEntity(PlayerEntity player, boolean effect, double maxMotionY, int ticks,
                            int simulation, boolean step, boolean doubleStep, boolean jump, boolean inBlockPause) {
        this(player, effect);
        if (ticks > 0) {
            this.setPosition(com.example.addon.utils.math.PredictUtil.getPos(
                player, maxMotionY, ticks, simulation, step, doubleStep, jump, inBlockPause));
        }
    }

    @Override
    public boolean isOnGround() { return this.onGround; }
    @Override
    public boolean isSpectator() { return false; }
    @Override
    public boolean isCreative() { return false; }
}
