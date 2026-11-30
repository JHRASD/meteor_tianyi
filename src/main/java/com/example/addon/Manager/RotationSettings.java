package com.example.addon.Manager;

/**
 * Grim 绕过专用配置，修复旋转速度和恢复延迟。
 */
public class RotationSettings {
    // ── 交互旋转：Grim 下关闭，避免额外的包干扰静默旋转 ──
    public static boolean interactRotation = false;

    // ── Grim 旋转模式：关闭 Full 包 snapBack，改用 Tick 模式 ──
    public static boolean grimRotation = false;

    // ── SnapBack 方式：用 Tick 模式，由下一次 sendMovementPackets 恢复，速度极快 ──
    public static boolean snapBackForce = false;
    public static boolean snapBackTick = true;

    // ── Look 自动瞄准：开 ──
    public static boolean look = true;
    public static double rotateTime = 2.0;

    // ── 平滑步长：0.6，既快又不会被 Grim 检测 ──
    public static float steps = 0.6f;

    // ── 随机抖动：开，模拟人手 ──
    public static boolean random = true;

    // ── MovementSync：开，移动跟随瞄准 ──
    public static boolean movementSync = true;

    // ── 服务器侧平滑：关，用 rotationYaw 而不是 lastYaw 作为平滑起始 ──
    public static boolean serverSide = true;

    // ── 强制同步：开 ──
    public static boolean forceSync = true;

    // ── 客户端渲染同步：开 ──
    public static boolean clientSync = true;
}
