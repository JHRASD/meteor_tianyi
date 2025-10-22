package com.example.addon.modules;

import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.events.entity.player.AttackEntityEvent;
import net.minecraft.entity.LivingEntity;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.math.Vec3d;

/**
 * PrimedCritSpoof - 稳定 Grim 平地暴击模块
 *
 * 特点：
 * 1. 玩家首次跳跃后进入 primed 状态
 * 2. 攻击前发送微下落包触发暴击
 * 3. 保留 X/Z 移动，不卡移动
 * 4. 冷却控制，防止长期暴击被检测
 */
public class SmartCritBypass extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> 冷却时间 = sgGeneral.add(new IntSetting.Builder()
        .name("冷却时间")
        .description("每次暴击后 primed 状态冷却时间 (tick)")
        .defaultValue(200)
        .min(1)
        .sliderMax(400)
        .build()
    );

    private final Setting<Double> 微下落高度 = sgGeneral.add(new DoubleSetting.Builder()
        .name("微下落高度")
        .description("攻击前微小下落高度 (单位: 方块)")
        .defaultValue(0.00042)
        .min(0.0)
        .sliderMax(0.01)
        .build()
    );

    private boolean primed = false;
    private int cooldown = 0;
    private boolean lastOnGround = true;

    public SmartCritBypass() {
        super(Categories.Combat, "primed-crit-spoof", "Grim 环境下稳定平地暴击模块");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;

        // 监听玩家真实跳跃建立 primed 状态
        if (!primed && lastOnGround && !mc.player.isOnGround() && mc.player.getVelocity().y > 0) {
            primed = true;
            cooldown = 0;
        }

        lastOnGround = mc.player.isOnGround();

        // 冷却递减
        if (cooldown > 0) cooldown--;
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!primed || cooldown > 0) return;
        if (!(event.entity instanceof LivingEntity)) return;

        // 攻击前发送微下落包触发暴击
        doCritBeforeAttack();

        // 设置冷却
        cooldown = 冷却时间.get();
    }

    /**
     * 攻击前微下落核心逻辑
     * 通过发送 Position + onGround=false 包模拟合法下落
     */
    private void doCritBeforeAttack() {
        if (mc.player == null) return;

        Vec3d pos = mc.player.getPos();

        // 1️⃣ 发送微下落包
        mc.player.networkHandler.sendPacket(
            new PlayerMoveC2SPacket.PositionAndOnGround(
                pos.x, pos.y - 微下落高度.get(), pos.z, false
            )
        );

        // 2️⃣ 发送回原位包，让玩家保持平地
        mc.player.networkHandler.sendPacket(
            new PlayerMoveC2SPacket.PositionAndOnGround(
                pos.x, pos.y, pos.z, mc.player.isOnGround()
            )
        );
    }
}
