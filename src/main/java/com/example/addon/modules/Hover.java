package com.example.addon.modules;

import com.example.addon.TianyiAddon;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;

public class Hover extends Module {
    public enum Mode { FakeY, SpoofGround, Bounce, Phase }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("模式").defaultValue(Mode.Phase).build());

    private final Setting<Double> hoverY = sgGeneral.add(new DoubleSetting.Builder()
        .name("悬停Y轴").defaultValue(0.0).min(-64).max(320)
        .visible(() -> mode.get() == Mode.FakeY).build());
    private final Setting<Boolean> autoGrab = sgGeneral.add(new BoolSetting.Builder()
        .name("自动获取Y轴").defaultValue(true)
        .visible(() -> mode.get() == Mode.FakeY).build());

    private final Setting<Double> bounceHeight = sgGeneral.add(new DoubleSetting.Builder()
        .name("弹跳高度").defaultValue(0.42).min(0.1).max(2.0)
        .visible(() -> mode.get() == Mode.Bounce).build());
    private final Setting<Integer> bounceInterval = sgGeneral.add(new IntSetting.Builder()
        .name("弹跳间隔(tick)").defaultValue(6).min(2).max(20)
        .visible(() -> mode.get() == Mode.Bounce).build());

    private final Setting<Double> phaseStep = sgGeneral.add(new DoubleSetting.Builder()
        .name("Y轴步进").defaultValue(0.0001).min(0.00001).max(0.01)
        .visible(() -> mode.get() == Mode.Phase).build());

    private double targetY;
    private boolean grabbed = false;
    private int tick = 0;
    private double phaseY = 0;
    private boolean ignore = false;

    public Hover() {
        super(TianyiAddon.CATEGORY, "悬停", "悬停");
    }

    @Override
    public void onActivate() {
        grabbed = false;
        tick = 0;
        ignore = false;
        if (mc.player != null) {
            phaseY = mc.player.getY();
            if (autoGrab.get()) {
                targetY = mc.player.getY();
                grabbed = true;
            } else {
                targetY = hoverY.get();
            }
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        tick++;

        if (!grabbed && autoGrab.get() && mode.get() == Mode.FakeY) {
            targetY = mc.player.getY();
            grabbed = true;
        }

        switch (mode.get()) {
            case FakeY -> {
                mc.player.setVelocity(mc.player.getVelocity().x, 0, mc.player.getVelocity().z);
            }
            case SpoofGround -> {
                // 保持原有逻辑
            }
            case Bounce -> {
                // ★ 不清零 X/Z 速度，只控制 Y 轴弹跳
                if (tick % bounceInterval.get() == 0) {
                    // 只在需要弹跳时设置 Y 速度，保留 X/Z 的移动速度
                    mc.player.setVelocity(
                        mc.player.getVelocity().x,      // 保留水平移动
                        bounceHeight.get(),              // 弹跳
                        mc.player.getVelocity().z        // 保留水平移动
                    );
                }
                // 不每 tick 清零速度，让自然重力处理下落
            }
            case Phase -> {
                phaseY += (Math.sin(tick * 0.1) * phaseStep.get());
                mc.player.setVelocity(mc.player.getVelocity().x, 0, mc.player.getVelocity().z);
            }
        }
    }

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (mc.player == null || mc.world == null) return;
        if (event.isCancelled()) return;
        if (ignore) return;
        if (!(event.packet instanceof PlayerMoveC2SPacket packet)) return;

        switch (mode.get()) {
            case FakeY, Phase -> {
                // FakeY 和 Phase 依然需要完全替换坐标
                event.cancel();
                ignore = true;

                double x = mc.player.getX();
                double z = mc.player.getZ();
                float yaw = mc.player.getYaw();
                float pitch = mc.player.getPitch();
                boolean onGround = mc.player.isOnGround();
                double y = mode.get() == Mode.FakeY ? targetY : phaseY;

                sendReplacementPacket(x, y, z, yaw, pitch, onGround, packet);

                ignore = false;
            }

            case Bounce -> {
                // ★ Bounce 模式：取消原包，发送修改后的包
                event.cancel();
                ignore = true;

                double x = mc.player.getX();
                double y = mc.player.getY();      // ★ 真实 Y
                double z = mc.player.getZ();
                float yaw = mc.player.getYaw();
                float pitch = mc.player.getPitch();
                boolean onGround = false;          // ★ 永远 false

                sendModifiedPacket(x, y, z, yaw, pitch, onGround, packet);

                ignore = false;
            }

            case SpoofGround -> {
                // SpoofGround：保留真实 X/Z，Y 微调，onGround 发 true
                event.cancel();
                ignore = true;

                double x = mc.player.getX();
                double y = mc.player.getY() + 0.05;
                double z = mc.player.getZ();
                float yaw = mc.player.getYaw();
                float pitch = mc.player.getPitch();
                boolean onGround = true;

                sendModifiedPacket(x, y, z, yaw, pitch, onGround, packet);

                ignore = false;
            }
        }
    }

    /**
     * ★ 发送修改后的移动包（保留原包类型）
     */
    private void sendModifiedPacket(double x, double y, double z, float yaw, float pitch,
                                    boolean onGround, PlayerMoveC2SPacket original) {
        if (original instanceof PlayerMoveC2SPacket.Full) {
            mc.getNetworkHandler().sendPacket(
                new PlayerMoveC2SPacket.Full(x, y, z, yaw, pitch, onGround));
        } else if (original instanceof PlayerMoveC2SPacket.PositionAndOnGround) {
            mc.getNetworkHandler().sendPacket(
                new PlayerMoveC2SPacket.PositionAndOnGround(x, y, z, onGround));
        } else if (original instanceof PlayerMoveC2SPacket.LookAndOnGround) {
            mc.getNetworkHandler().sendPacket(
                new PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch, onGround));
        } else if (original instanceof PlayerMoveC2SPacket.OnGroundOnly) {
            mc.getNetworkHandler().sendPacket(
                new PlayerMoveC2SPacket.OnGroundOnly(onGround));
        }
    }

    /**
     * 旧方法保留用于 FakeY/Phase
     */
    private void sendReplacementPacket(double x, double y, double z, float yaw, float pitch,
                                       boolean onGround, PlayerMoveC2SPacket original) {
        if (original instanceof PlayerMoveC2SPacket.PositionAndOnGround ||
            original instanceof PlayerMoveC2SPacket.Full) {
            mc.getNetworkHandler().sendPacket(
                new PlayerMoveC2SPacket.PositionAndOnGround(x, y, z, onGround));
        }
        if (original instanceof PlayerMoveC2SPacket.Full) {
            mc.getNetworkHandler().sendPacket(
                new PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch, onGround));
        }
        if (original instanceof PlayerMoveC2SPacket.LookAndOnGround) {
            mc.getNetworkHandler().sendPacket(
                new PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch, onGround));
        }
        if (original instanceof PlayerMoveC2SPacket.OnGroundOnly) {
            mc.getNetworkHandler().sendPacket(
                new PlayerMoveC2SPacket.OnGroundOnly(onGround));
        }
    }
}
