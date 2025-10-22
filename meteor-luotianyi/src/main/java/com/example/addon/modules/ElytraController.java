package com.example.addon.modules;

import meteordevelopment.meteorclient.events.entity.player.PlayerMoveEvent;
import meteordevelopment.meteorclient.mixininterface.IVec3d;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.math.Vec3d;

/**
 * 鞘翅控制模块（Elytra Controller）
 *
 * 功能与原理：
 * 1. 当玩家处于 isFallFlying 状态时（即滑翔状态），
 *    通过监听 PlayerMoveEvent 修改移动向量 event.movement；
 * 2. 禁用原版重力影响，通过修改 X/Y/Z 速度直接控制飞行；
 * 3. 支持三种模式：
 *      - Wasp 模式（灵活 + 智能坠落）
 *      - Control 模式（平滑稳定控制）
 *      - Constantiam 模式（惯性加速）
 * 4. 这类模块不直接发自定义包，而是通过修改移动事件，
 *    由 Minecraft 自动同步 ClientMoveC2SPacket，
 *    达到伪飞行控制的效果。
 */
public class ElytraController extends Module {
    // ========== 设置组 ==========
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgSpeed = settings.createGroup("速度设置");

    // ========== 通用设置 ==========
    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("模式")
        .description("选择鞘翅飞行模式。")
        .defaultValue(Mode.Wasp)
        .build()
    );

    private final Setting<Boolean> stopWater = sgGeneral.add(new BoolSetting.Builder()
        .name("停在水中")
        .description("如果在水中则停止鞘翅控制。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> stopLava = sgGeneral.add(new BoolSetting.Builder()
        .name("停在岩浆中")
        .description("如果在岩浆中则停止鞘翅控制。")
        .defaultValue(true)
        .build()
    );

    // ========== 速度控制 ==========
    private final Setting<Double> horizontal = sgSpeed.add(new DoubleSetting.Builder()
        .name("水平速度")
        .description("每 tick 水平移动距离。")
        .defaultValue(1.0)
        .min(0)
        .sliderRange(0, 5)
        .visible(() -> mode.get() == Mode.Wasp)
        .build()
    );

    private final Setting<Double> upSpeed = sgSpeed.add(new DoubleSetting.Builder()
        .name("上升速度")
        .description("按跳跃键时每 tick 上升速度。")
        .defaultValue(1.0)
        .min(0)
        .sliderRange(0, 5)
        .visible(() -> mode.get() == Mode.Wasp)
        .build()
    );

    private final Setting<Double> downSpeed = sgSpeed.add(new DoubleSetting.Builder()
        .name("下降速度")
        .description("按下蹲键时每 tick 下降速度。")
        .defaultValue(1.0)
        .min(0)
        .sliderRange(0, 5)
        .visible(() -> mode.get() == Mode.Wasp || mode.get() == Mode.Control)
        .build()
    );

    private final Setting<Double> flySpeed = sgSpeed.add(new DoubleSetting.Builder()
        .name("飞行速度")
        .description("控制模式下的飞行速度。")
        .defaultValue(1.0)
        .min(0)
        .sliderRange(0, 5)
        .visible(() -> mode.get() == Mode.Control)
        .build()
    );

    private final Setting<Double> fallSpeed = sgSpeed.add(new DoubleSetting.Builder()
        .name("坠落速度")
        .description("自然下坠速度，用于智能坠落。")
        .defaultValue(0.05)
        .min(0)
        .sliderRange(0, 1)
        .visible(() -> mode.get() == Mode.Wasp || mode.get() == Mode.Control)
        .build()
    );

    private final Setting<Boolean> smartFall = sgSpeed.add(new BoolSetting.Builder()
        .name("智能坠落")
        .description("仅当玩家视角向下时才下坠。")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Wasp)
        .build()
    );

    // ========== 运行时变量 ==========
    private boolean moving = false;
    private float yaw;
    private float pitch;
    private double velocity;
    private int activeTicks;

    public ElytraController() {
        super(Categories.Movement, "elytra-controller", "在滑翔状态下自由控制鞘翅飞行方向与速度。");
    }

    // ========== 每 tick 移动事件 ==========
    @EventHandler
    private void onMove(PlayerMoveEvent event) {
        if (!isFlyingActive()) return; // ✅ 修复调用（避免与父类 isActive() 冲突）

        activeTicks++;
        if (activeTicks < 5) return; // 前几tick跳过（防止刚开始滑翔时乱动）

        switch (mode.get()) {
            case Wasp -> waspMode(event);
            case Control -> controlMode(event);
            case Constantiam -> constantiamMode(event);
        }
    }

    // ========== 判断是否在飞行状态 ==========
    private boolean isFlyingActive() {
        if (mc.player == null) return false;

        if (stopWater.get() && mc.player.isTouchingWater()) {
            activeTicks = 0;
            return false;
        }
        if (stopLava.get() && mc.player.isInLava()) {
            activeTicks = 0;
            return false;
        }

        return mc.player.isFallFlying(); // 是否展开鞘翅
    }

    // ========== 模式1：Wasp（自由飞行 + 智能坠落） ==========
    private void waspMode(PlayerMoveEvent event) {
        updateMovementDirection(); // 更新方向与 yaw
        pitch = mc.player.getPitch();

        // 朝向向量（Yaw + Pitch）
        double cos = Math.cos(Math.toRadians(yaw + 90));
        double sin = Math.sin(Math.toRadians(yaw + 90));

        double x = moving ? cos * horizontal.get() : 0;
        double z = moving ? sin * horizontal.get() : 0;
        double y = -fallSpeed.get();

        // 智能坠落：仅在视角向下时才坠落
        if (smartFall.get()) {
            y *= Math.abs(Math.sin(Math.toRadians(pitch)));
        }

        // 上升/下降控制
        if (mc.options.jumpKey.isPressed()) y = upSpeed.get();
        if (mc.options.sneakKey.isPressed()) y = -downSpeed.get();

        ((IVec3d) event.movement).set(x, y, z);
        mc.player.setVelocity(Vec3d.ZERO); // 清除原生物理速度
    }

    // ========== 模式2：Control（平滑飞行） ==========
    private void controlMode(PlayerMoveEvent event) {
        updateMovementDirection();

        boolean jump = mc.options.jumpKey.isPressed();
        boolean sneak = mc.options.sneakKey.isPressed();

        velocity = flySpeed.get();
        double cos = Math.cos(Math.toRadians(yaw + 90));
        double sin = Math.sin(Math.toRadians(yaw + 90));

        double x = moving ? cos * velocity : 0;
        double z = moving ? sin * velocity : 0;
        double y = -fallSpeed.get();

        // 上升/下降控制
        if (jump) y = flySpeed.get() * 0.5;
        if (sneak) y = -downSpeed.get();

        ((IVec3d) event.movement).set(x, y, z);
        mc.player.setVelocity(Vec3d.ZERO);
    }

    // ========== 模式3：Constantiam（惯性加速） ==========
    private void constantiamMode(PlayerMoveEvent event) {
        Vec3d vel = mc.player.getVelocity();
        double speed = 0.05; // 可调节为加速值

        double yawRad = Math.toRadians(mc.player.getYaw() + 90);
        double x = vel.x + Math.cos(yawRad) * speed;
        double z = vel.z + Math.sin(yawRad) * speed;

        ((IVec3d) event.movement).set(x, vel.y, z);
    }

    // ========== 辅助：根据按键更新方向 ==========
    private void updateMovementDirection() {
        float baseYaw = mc.player.getYaw();
        float forward = mc.player.input.movementForward;
        float strafe = mc.player.input.movementSideways;

        if (forward > 0) {
            moving = true;
            baseYaw += (strafe > 0) ? -45 : (strafe < 0 ? 45 : 0);
        } else if (forward < 0) {
            moving = true;
            baseYaw += (strafe > 0) ? -135 : (strafe < 0 ? 135 : 180);
        } else {
            moving = (strafe != 0);
            baseYaw += (strafe > 0) ? -90 : (strafe < 0 ? 90 : 0);
        }

        yaw = baseYaw;
    }

    // ========== 模式枚举 ==========
    public enum Mode {
        Wasp,
        Control,
        Constantiam
    }
}
