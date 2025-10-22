package com.example.addon.modules;

import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.meteorclient.events.world.TickEvent;

/**
 * 最基础悬浮模块
 * 说明：
 * - 在空中悬浮，松开按键不掉落。
 * - 不涉及任何发包或滑翔状态，原始逻辑。
 */
public class SafeHoverModule extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // 是否启用悬浮
    private final Setting<Boolean> hoverMode = sgGeneral.add(new BoolSetting.Builder()
        .name("悬浮模式")
        .description("开启后在空中悬浮，松开按键不会下坠。")
        .defaultValue(true)
        .build()
    );

    // 最大悬浮高度，防止掉入虚空
    private final Setting<Double> maxHeight = sgGeneral.add(new DoubleSetting.Builder()
        .name("最大高度")
        .description("悬浮时离地面最大高度，超过此高度不触发悬浮。")
        .defaultValue(120)
        .min(1)
        .max(256)
        .build()
    );

    public SafeHoverModule() {
        super(Categories.Movement, "基础悬浮", "最简单悬浮模块，空中不下落。");
    }

    /**
     * 判断玩家是否正在移动
     */
    private boolean isMoving() {
        return mc.player.input.movementForward != 0 || mc.player.input.movementSideways != 0
            || mc.player.input.jumping || mc.player.input.sneaking;
    }

    /**
     * 获取玩家距离地面的高度
     */
    private double getDistanceToGround() {
        int playerY = (int) mc.player.getY();
        for (int y = playerY; y >= 0; y--) {
            if (!mc.world.getBlockState(mc.player.getBlockPos().down(playerY - y)).isAir()) {
                return mc.player.getY() - y;
            }
        }
        return Double.MAX_VALUE;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!hoverMode.get() || mc.player == null || mc.world == null) return;

        // 计算离地高度
        double distanceToGround = getDistanceToGround();
        if (distanceToGround > maxHeight.get()) return;

        // 松开移动键时悬浮
        if (!isMoving()) {
            // 直接置零 Y 速度，防下落
            mc.player.setVelocity(mc.player.getVelocity().x, 0, mc.player.getVelocity().z);
            mc.player.fallDistance = 0; // 防摔伤害
        }
    }
}
