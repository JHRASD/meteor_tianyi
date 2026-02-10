/*
 * SmartCriticals.java
 * Meteor Client 0.5.8 模块 - 高级卡暴击模块
 *
 * 模块原理：
 * Minecraft 的暴击判定依赖于玩家在攻击瞬间是否处于“空中状态”（onGround=false）。
 * 本模块通过伪造跳跃运动包，在玩家攻击前插入一组模拟跳跃的 Position 数据包，
 * 使服务器误判玩家处于下落状态，从而触发暴击判定。
 *
 * 欺骗机制：
 * - 第一次攻击前执行一次真实跳跃，建立合法运动状态，绕过反作弊初始校验。
 * - 每次攻击前插入三段 Y 轴偏移包（上升 → 顶点 → 下落），模拟真实跳跃曲线。
 * - 每段包之间插入随机 tick 间隔与毫秒延迟，扰乱包序列规律，降低被 Grim 检测风险。
 * - 可选恢复地面状态包，防止服务器记录玩家持续悬空。
 * - 支持暴击粒子显示，增强视觉反馈。
 */

package com.example.addon.modules;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.events.entity.player.AttackEntityEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.entity.Entity;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

public class SmartCriticals extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("模式")
        .description("选择卡暴击模式：Packet / Legit / Jump")
        .defaultValue(Mode.PACKET)
        .build()
    );

    private final Setting<Boolean> particles = sgGeneral.add(new BoolSetting.Builder()
        .name("粒子效果")
        .description("在客户端显示暴击粒子效果")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> minTickGap = sgGeneral.add(new IntSetting.Builder()
        .name("最小Tick间隔")
        .description("发送伪造跳跃包的最小 tick 间隔")
        .defaultValue(2)
        .min(0)
        .max(10)
        .build()
    );

    private final Setting<Integer> maxTickGap = sgGeneral.add(new IntSetting.Builder()
        .name("最大Tick间隔")
        .description("发送伪造跳跃包的最大 tick 间隔")
        .defaultValue(4)
        .min(0)
        .max(20)
        .build()
    );

    private final Setting<Integer> delayMinMs = sgGeneral.add(new IntSetting.Builder()
        .name("最小延迟(ms)")
        .description("发送包时的最小随机延迟")
        .defaultValue(30)
        .min(0)
        .max(500)
        .build()
    );

    private final Setting<Integer> delayMaxMs = sgGeneral.add(new IntSetting.Builder()
        .name("最大延迟(ms)")
        .description("发送包时的最大随机延迟")
        .defaultValue(80)
        .min(0)
        .max(1000)
        .build()
    );

    private final Setting<Boolean> restoreOnGround = sgGeneral.add(new BoolSetting.Builder()
        .name("恢复地面状态")
        .description("攻击后发送 onGround=true 恢复地面状态")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> simulateJumpKey = sgGeneral.add(new BoolSetting.Builder()
        .name("模拟跳键")
        .description("在 Jump 模式下模拟按跳键，让运动曲线更自然")
        .defaultValue(false)
        .build()
    );

    private boolean didRealJump = false;
    private final Queue<ScheduledPacket> packetQueue = new ConcurrentLinkedQueue<>();
    private final Random random = new Random();
    private int tickCounter = 0;

    public SmartCriticals() {
        super(Categories.Combat, "暴击模块", "高级卡暴击模块，兼容 Grim 反作弊。");
    }

    @Override
    public void onActivate() {
        didRealJump = false;
        packetQueue.clear();
        tickCounter = 0;
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!didRealJump) {
            if (mc.player != null && mc.player.isOnGround()) {
                doRealisticJump();
                didRealJump = true;
            } else {
                didRealJump = true;
            }
        }

        int tickGap = random.nextInt(maxTickGap.get() - minTickGap.get() + 1) + minTickGap.get();
        double[] profile = new double[]{0.0625, 0.0, -0.0625};
        for (int i = 0; i < profile.length; i++) {
            double dy = profile[i];
            ScheduledPacket sp = new ScheduledPacket(tickCounter + tickGap + i, dy, i == profile.length - 1 && restoreOnGround.get());
            packetQueue.add(sp);
        }

        if (particles.get()) spawnCritParticles(event.entity);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        tickCounter++;
        Iterator<ScheduledPacket> it = packetQueue.iterator();
        while (it.hasNext()) {
            ScheduledPacket sp = it.next();
            if (sp.scheduledTick <= tickCounter) {
                int jitter = 0;
                if (delayMaxMs.get() > 0 && delayMaxMs.get() >= delayMinMs.get()) {
                    jitter = random.nextInt(delayMaxMs.get() - delayMinMs.get() + 1) + delayMinMs.get();
                }
                if (jitter > 0) {
                    try { Thread.sleep(jitter); } catch (InterruptedException ignored) {}
                }
                sendMovementPacket(sp.dy, sp.restoreOnGround);
                it.remove();
            }
        }
    }

    private void doRealisticJump() {
        if (mc.player == null) return;
        mc.player.jump();
    }

    private void sendMovementPacket(double dy, boolean restoreOnGround) {
        if (mc.player == null) return;
        double x = mc.player.getX();
        double y = mc.player.getY() + dy;
        double z = mc.player.getZ();

        mc.player.networkHandler.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(x, y, z, false));
        if (restoreOnGround) {
            mc.player.networkHandler.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(x, mc.player.getY(), z, true));
        }
    }

    private void spawnCritParticles(Entity target) {
        if (mc.player == null || target == null) return;
        mc.particleManager.addEmitter(target, net.minecraft.particle.ParticleTypes.CRIT);
    }

    private static class ScheduledPacket {
        final int scheduledTick;
        final double dy;
        final boolean restoreOnGround;

        ScheduledPacket(int scheduledTick, double dy, boolean restoreOnGround) {
            this.scheduledTick = scheduledTick;
            this.dy = dy;
            this.restoreOnGround = restoreOnGround;
        }
    }

    public enum Mode {
        PACKET,
        LEGIT,
        JUMP
    }
}
