package com.example.addon.modules;

import com.example.addon.TianyiAddon;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ExplosionS2CPacket;
import net.minecraft.util.math.BlockPos;

public class Velocity extends Module {
    public enum Mode { Simple, Grim }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("模式").defaultValue(Mode.Simple).build());

    private final Setting<Integer> horizontal = sgGeneral.add(new IntSetting.Builder()
        .name("水平减免%").defaultValue(0).min(0).max(100)
        .visible(() -> mode.get() == Mode.Simple).build());
    private final Setting<Integer> vertical = sgGeneral.add(new IntSetting.Builder()
        .name("垂直减免%").defaultValue(0).min(0).max(100)
        .visible(() -> mode.get() == Mode.Simple).build());

    // Grim 模式参数
    private final Setting<Integer> lagPause = sgGeneral.add(new IntSetting.Builder()
        .name("同步延迟(ms)").defaultValue(50).min(0).max(500)
        .visible(() -> mode.get() == Mode.Grim).build());
    private final Setting<Boolean> staticSetting = sgGeneral.add(new BoolSetting.Builder()
        .name("静态模式").defaultValue(false)
        .visible(() -> mode.get() == Mode.Grim).build());

    private final Timer syncTimer = new Timer(); // 用于限制同步包频率

    public Velocity() {
        super(TianyiAddon.CATEGORY, "击退修改", "反击退");
    }

    @EventHandler
    private void onReceivePacket(PacketEvent.Receive event) {
        if (mc.player == null) return;

        if (event.packet instanceof EntityVelocityUpdateS2CPacket packet) {
            if (packet.getEntityId() != mc.player.getId()) return;
            applyVelocity(packet.getVelocityX(), packet.getVelocityY(), packet.getVelocityZ());
            event.cancel();
        }

        if (event.packet instanceof ExplosionS2CPacket packet) {
            applyVelocity(packet.getPlayerVelocityX(), packet.getPlayerVelocityY(), packet.getPlayerVelocityZ());
            event.cancel();
        }
    }

    private void applyVelocity(double x, double y, double z) {
        switch (mode.get()) {
            case Simple -> {
                double h = (100 - horizontal.get()) / 100.0;
                double v = (100 - vertical.get()) / 100.0;
                mc.player.setVelocity(x * h, y * v, z * h);
            }
            case Grim -> {
                // 判断是否应该抵消击退（站在黑曜石/卡墙/静态）
                boolean cond = isInsideBlock() || getObsidianPos() != null || (staticSetting.get() && isStatic());
                if (!cond) return;

                // 限制同步包发送频率，防止刷包
                if (!syncTimer.passedMs(lagPause.get())) return;
                syncTimer.reset();

                // 1. 将击退效果归零
                mc.player.setVelocity(0, 0, 0);

                // 2. ★ 立即发送玩家当前位置包，告诉服务器我们实际没有移动（避免回溯卡顿）
                mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                    mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.isOnGround()
                ));
            }
        }
    }

    private boolean isInsideBlock() {
        return !mc.world.isSpaceEmpty(mc.player, mc.player.getBoundingBox().contract(0.0625));
    }

    private boolean isStatic() {
        return mc.player.getVelocity().length() < 0.001;
    }

    private BlockPos getObsidianPos() {
        BlockPos down = mc.player.getBlockPos().down();
        if (mc.world.getBlockState(down).getBlock() == net.minecraft.block.Blocks.OBSIDIAN) return down;
        return null;
    }

    private static class Timer {
        private long time = System.currentTimeMillis();
        public void reset() { time = System.currentTimeMillis(); }
        public boolean passedMs(long ms) { return System.currentTimeMillis() - time >= ms; }
    }
}
