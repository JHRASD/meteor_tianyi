/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package com.example.addon.modules;

import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.mixin.PlayerMoveC2SPacketAccessor;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.item.MaceItem;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class Criticals extends Module
{
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgMace = settings.createGroup("Mace");
    private final SettingGroup sgGround = settings.createGroup("地面模式");
    private final SettingGroup sgSafety = settings.createGroup("安全");

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("模式")
        .description("暴击模式")
        .defaultValue(Mode.BBTT)
        .build()
    );

    private final Setting<Boolean> onlyGround = sgGeneral.add(new BoolSetting.Builder()
        .name("仅地面")
        .description("仅在站在地面上时触发暴击")
        .defaultValue(true)
        .visible(() -> mode.get() != Mode.Ground && mode.get() != Mode.None)
        .build()
    );

    // 地面模式专用设置
    private final Setting<Boolean> setOnGround = sgGround.add(new BoolSetting.Builder()
        .name("强制离地")
        .description("强制设置所有移动包为离地状态")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Ground)
        .build()
    );

    private final Setting<Boolean> blockCheck = sgGround.add(new BoolSetting.Builder()
        .name("方块检查")
        .description("检查头顶是否有方块阻挡")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Ground)
        .build()
    );

    private final Setting<Boolean> autoJump = sgGround.add(new BoolSetting.Builder()
        .name("自动跳跃")
        .description("自动跳跃保持离地状态")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Ground)
        .build()
    );

    private final Setting<Boolean> miniJump = sgGround.add(new BoolSetting.Builder()
        .name("微跳跃")
        .description("使用微小的跳跃高度")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Ground && autoJump.get())
        .build()
    );

    private final Setting<Double> jumpHeight = sgGround.add(new DoubleSetting.Builder()
        .name("跳跃高度")
        .description("微跳跃的高度")
        .defaultValue(0.05)
        .min(0.001)
        .max(1.0)
        .visible(() -> mode.get() == Mode.Ground && autoJump.get() && miniJump.get())
        .build()
    );

    private final Setting<Boolean> flightMode = sgGround.add(new BoolSetting.Builder()
        .name("飞行模式")
        .description("在飞行时也保持离地状态")
        .defaultValue(false)
        .visible(() -> mode.get() == Mode.Ground)
        .build()
    );

    private final Setting<Boolean> autoDisable = sgGround.add(new BoolSetting.Builder()
        .name("自动禁用")
        .description("移动时自动禁用")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Ground)
        .build()
    );

    private final Setting<Boolean> crawlingDisable = sgGround.add(new BoolSetting.Builder()
        .name("爬行禁用")
        .description("爬行时自动禁用")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Ground)
        .build()
    );

    // 重锤设置
    private final Setting<Boolean> mace = sgMace.add(new BoolSetting.Builder()
        .name("重锤暴击")
        .description("使用重锤时触发暴击")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> extraHeight = sgMace.add(new DoubleSetting.Builder()
        .name("额外高度")
        .description("重锤暴击的额外高度")
        .defaultValue(0.0)
        .min(0)
        .sliderRange(0, 10)
        .visible(mace::get)
        .build()
    );

    // 安全设置
    private final Setting<Boolean> ignoreCrystals = sgSafety.add(new BoolSetting.Builder()
        .name("忽略水晶")
        .description("不对手持末影水晶触发暴击")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> liquidCheck = sgSafety.add(new BoolSetting.Builder()
        .name("液体检查")
        .description("在液体中禁用暴击")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> velocityCheck = sgSafety.add(new BoolSetting.Builder()
        .name("速度检查")
        .description("在有速度效果时禁用暴击")
        .defaultValue(false)
        .build()
    );

    private PlayerInteractEntityC2SPacket attackPacket;
    private HandSwingC2SPacket swingPacket;
    private boolean sendPackets;
    private int sendTimer;
    private boolean requireJump = true;
    private int groundTicks = 0;

    public Criticals()
    {
        super(Categories.Combat, "暴击+++", "强制使攻击产生暴击效果");
    }

    @Override
    public void onActivate()
    {
        attackPacket = null;
        swingPacket = null;
        sendPackets = false;
        sendTimer = 0;
        requireJump = true;
        groundTicks = 0;
    }

    @Override
    public void onDeactivate()
    {
        // 重置任何可能的状态
    }

    @EventHandler
    private void onSendPacket(PacketEvent.Send event)
    {
        // Ground模式：修改所有移动包
        if (mode.get() == Mode.Ground && setOnGround.get())
        {
            if (event.packet instanceof PlayerMoveC2SPacket packet)
            {
                // 使用反射修改onGround字段
                try {
                    java.lang.reflect.Field onGroundField = PlayerMoveC2SPacket.class.getDeclaredField("onGround");
                    onGroundField.setAccessible(true);
                    onGroundField.setBoolean(packet, false);
                } catch (Exception e) {
                    // 如果反射失败，尝试使用Meteor的Accessor
                    try {
                        ((PlayerMoveC2SPacketAccessor) packet).setOnGround(false);
                    } catch (Exception ex) {
                        // 两种方法都失败，记录错误
                        error("Failed to modify packet onGround field");
                    }
                }
            }
            return;
        }

        if (mode.get() == Mode.None) return;

        // 处理攻击包
        if (event.packet instanceof PlayerInteractEntityC2SPacket packet)
        {
            // 检查是否为攻击包
            if (!isAttackPacket(packet)) return;

            Entity entity = getEntity(packet);
            if (entity == null) return;

            // 安全检查
            if (!shouldCrit(entity)) return;

            // 处理重锤
            if (mace.get() && mc.player.getMainHandStack().getItem() instanceof MaceItem)
            {
                handleMaceCrit();
                return;
            }

            // 执行暴击模式
            executeCritMode(packet, entity);

            // 如果是Ground模式并且是攻击包，触发跳跃
            if (mode.get() == Mode.Ground && autoJump.get() && requireJump)
            {
                doJump();
                requireJump = false;
            }
        }
        else if (event.packet instanceof HandSwingC2SPacket && mode.get() != Mode.Packet)
        {
            if (shouldSkipCrit()) return;

            if (sendPackets && swingPacket == null)
            {
                swingPacket = (HandSwingC2SPacket) event.packet;
                event.cancel();
            }
        }
    }

    private void executeCritMode(PlayerInteractEntityC2SPacket packet, Entity entity)
    {
        switch (mode.get())
        {
            case Packet ->
            {
                sendPacket(0.0625);
                sendPacket(0);
            }
            case Bypass ->
            {
                sendPacket(0.11);
                sendPacket(0.1100013579);
                sendPacket(0.0000013579);
            }
            case Jump, MiniJump ->
            {
                if (!sendPackets)
                {
                    sendPackets = true;
                    sendTimer = mode.get() == Mode.Jump ? 6 : 4;
                    attackPacket = packet;

                    if (mode.get() == Mode.Jump) mc.player.jump();
                    else {
                        // 微跳跃
                        mc.player.setVelocity(mc.player.getVelocity().x, 0.25, mc.player.getVelocity().z);
                    }
                }
            }
            case BBTT ->
            {
                if (shouldSkipCrit()) return;
                sendPacket_Ground(0, true);
                sendPacket_Ground(0.0625, false);
                sendPacket_Ground(0.04535, false);
            }
            case OldNCP ->
            {
                if (shouldSkipCrit()) return;
                sendPacket_Ground(0.00001058293536, false);
                sendPacket_Ground(0.00000916580235, false);
                sendPacket_Ground(0.00000010371854, false);
            }
            case UpdatedNCP ->
            {
                if (shouldSkipCrit()) return;
                if (!isMoving())
                {
                    sendPacket_Ground(0, true);
                    sendPacket_Ground(0.0625, false);
                    sendPacket_Ground(0.045, false);
                }
            }
            case Strict ->
            {
                if (shouldSkipCrit()) return;
                mc.player.addCritParticles(entity);
                sendPacket(0.062600301692775);
                sendPacket(0.07260029960661);
                sendPacket(0);
                sendPacket(0);
            }
            case Hypixel2K22 ->
            {
                if (shouldSkipCrit()) return;
                mc.player.addCritParticles(entity);
                sendPacket_Ground(0.0045, true);
                sendPacket_Ground(0.000152121, false);
                sendPacket_Ground(0.3, false);
                sendPacket_Ground(0.025, false);
            }
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event)
    {
        if (sendPackets)
        {
            if (sendTimer <= 0)
            {
                sendPackets = false;

                if (attackPacket == null || swingPacket == null) return;
                mc.getNetworkHandler().sendPacket(attackPacket);
                mc.getNetworkHandler().sendPacket(swingPacket);

                attackPacket = null;
                swingPacket = null;
            }
            else
            {
                sendTimer--;
            }
        }

        // Ground模式逻辑
        if (mode.get() == Mode.Ground)
        {
            // 安全检查
            if (crawlingDisable.get() && mc.player.isCrawling())
            {
                toggle();
                return;
            }

            if (autoDisable.get() && isMoving())
            {
                toggle();
                return;
            }

            // 飞行模式
            if (flightMode.get() && mc.player.fallDistance > 0.0f)
            {
                mc.player.setVelocity(0, 0, 0);
                requireJump = false;
            }

            // 方块检查 - 检查头顶是否有方块阻挡
            if (blockCheck.get() && mc.player != null && mc.world != null)
            {
                Vec3d playerPos = mc.player.getPos();
                boolean hasBlockAbove = false;

                // 检查头顶2格范围内的方块
                for (int y = 1; y <= 2; y++) {
                    BlockPos checkPos = BlockPos.ofFloored(playerPos.x, playerPos.y + y, playerPos.z);
                    // 检查方块是否为实心（可碰撞）
                    if (mc.world.getBlockState(checkPos).isSolid()) {
                        hasBlockAbove = true;
                        break;
                    }
                }

                if (!hasBlockAbove) {
                    requireJump = true;
                }
            }

            // 自动跳跃
            if (mc.player.isOnGround() && autoJump.get() && requireJump)
            {
                doJump();
                requireJump = false;
            }

            // 地面计时器
            if (mc.player.isOnGround())
            {
                groundTicks++;
                if (groundTicks > 5) requireJump = true;
            }
            else
            {
                groundTicks = 0;
            }
        }
    }

    private boolean isAttackPacket(PlayerInteractEntityC2SPacket packet)
    {
        try
        {
            // 在1.21.1中，使用handle方法来获取类型
            final boolean[] isAttack = new boolean[]{false};

            packet.handle(new PlayerInteractEntityC2SPacket.Handler() {
                @Override
                public void interact(Hand hand) {
                    isAttack[0] = false;
                }

                @Override
                public void interactAt(Hand hand, Vec3d pos) {
                    isAttack[0] = false;
                }

                @Override
                public void attack() {
                    isAttack[0] = true;
                }
            });

            return isAttack[0];
        }
        catch (Exception e)
        {
            // 备用方法：通过攻击冷却判断
            return mc.player != null && mc.player.getAttackCooldownProgress(0.5f) >= 0.9f;
        }
    }

    private Entity getEntity(PlayerInteractEntityC2SPacket packet)
    {
        try
        {
            // 使用反射获取实体ID
            java.lang.reflect.Field entityIdField = PlayerInteractEntityC2SPacket.class.getDeclaredField("entityId");
            entityIdField.setAccessible(true);
            int entityId = entityIdField.getInt(packet);

            return mc.world.getEntityById(entityId);
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private boolean shouldCrit(Entity entity)
    {
        // 忽略水晶
        if (ignoreCrystals.get() && entity instanceof EndCrystalEntity)
            return false;

        // 仅地面检查
        if (onlyGround.get() && !mc.player.isOnGround() && !mc.player.getAbilities().flying)
            return false;

        // 液体检查
        if (liquidCheck.get() && (mc.player.isTouchingWater() || mc.player.isInLava()))
            return false;

        // 速度检查
        if (velocityCheck.get() && mc.player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.SPEED))
            return false;

        // 其他条件
        if (mc.player.isClimbing() || mc.player.isFallFlying())
            return false;

        return entity instanceof LivingEntity;
    }

    private boolean shouldSkipCrit()
    {
        if (onlyGround.get() && !mc.player.isOnGround()) return true;
        if (liquidCheck.get() && (mc.player.isTouchingWater() || mc.player.isInLava())) return true;
        if (mc.player.isClimbing() || mc.player.isFallFlying()) return true;
        return false;
    }

    private void handleMaceCrit()
    {
        if (mc.player.isFallFlying()) return;

        sendPacket(0);
        sendPacket(1.501 + extraHeight.get());
        sendPacket(0);
    }

    private void sendPacket(double height)
    {
        if (mc.player == null || mc.player.networkHandler == null) return;

        PlayerMoveC2SPacket packet = new PlayerMoveC2SPacket.PositionAndOnGround(
            mc.player.getX(),
            mc.player.getY() + height,
            mc.player.getZ(),
            false
        );

        mc.player.networkHandler.sendPacket(packet);
    }

    private void sendPacket_Ground(double height, boolean ground)
    {
        if (mc.player == null || mc.player.networkHandler == null) return;

        PlayerMoveC2SPacket packet = new PlayerMoveC2SPacket.PositionAndOnGround(
            mc.player.getX(),
            mc.player.getY() + height,
            mc.player.getZ(),
            ground
        );

        mc.player.networkHandler.sendPacket(packet);
    }

    private void doJump()
    {
        if (miniJump.get())
        {
            mc.player.setVelocity(mc.player.getVelocity().x, jumpHeight.get(), mc.player.getVelocity().z);
        }
        else
        {
            mc.player.jump();
        }
    }

    private boolean isMoving()
    {
        if (mc.player == null) return false;
        return mc.player.input.movementForward != 0 || mc.player.input.movementSideways != 0;
    }

    @Override
    public String getInfoString()
    {
        return mode.get().name();
    }

    public enum Mode
    {
        None("无"),
        Packet("数据包"),
        Bypass("绕过"),
        Jump("跳跃"),
        MiniJump("微跳跃"),
        BBTT("BBTT"),
        OldNCP("旧NCP"),
        UpdatedNCP("更新NCP"),
        Strict("严格"),
        Hypixel2K22("Hypixel2022"),
        Ground("地面模式");

        private final String title;

        Mode(String title)
        {
            this.title = title;
        }

        @Override
        public String toString()
        {
            return title;
        }
    }
}
