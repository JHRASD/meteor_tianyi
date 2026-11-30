package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.meteorclient.events.world.TickEvent;
import net.minecraft.util.math.BlockPos;

/**
 * 增强版悬浮模块
 * 提供多种悬浮模式和精细控制
 */
public class SafeHoverModule extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgAdvanced = settings.createGroup("高级设置");

    // 基本设置
    private final Setting<Boolean> autoEnable = sgGeneral.add(new BoolSetting.Builder()
        .name("自动启用")
        .description("当玩家离开地面时自动启用悬浮")
        .defaultValue(false)
        .build()
    );

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("悬浮模式")
        .description("选择悬浮的工作模式")
        .defaultValue(Mode.STATIC)
        .build()
    );

    private final Setting<Double> hoverHeight = sgGeneral.add(new DoubleSetting.Builder()
        .name("悬浮高度")
        .description("距离地面的悬浮高度")
        .defaultValue(3.0)
        .min(0.1)
        .max(10.0)
        .visible(() -> mode.get() == Mode.HEIGHT_LOCK)
        .build()
    );

    private final Setting<Double> slowFallSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("缓慢下降速度")
        .description("缓慢下降模式下的下降速度")
        .defaultValue(-0.02)
        .min(-0.1)
        .max(0)
        .sliderMin(-0.05)
        .sliderMax(0)
        .visible(() -> mode.get() == Mode.SLOW_FALL)
        .build()
    );

    // 触发条件设置
    private final Setting<Boolean> onlyWhenNotMoving = sgGeneral.add(new BoolSetting.Builder()
        .name("仅静止时悬浮")
        .description("只在玩家不移动时触发悬浮")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> sneakToDisable = sgGeneral.add(new BoolSetting.Builder()
        .name("潜行禁用")
        .description("潜行时临时禁用悬浮")
        .defaultValue(true)
        .build()
    );

    // 高级设置
    private final Setting<Double> maxActivationHeight = sgAdvanced.add(new DoubleSetting.Builder()
        .name("最大激活高度")
        .description("超过此高度不触发悬浮")
        .defaultValue(120.0)
        .min(5)
        .max(256)
        .build()
    );

    private final Setting<Double> minActivationHeight = sgAdvanced.add(new DoubleSetting.Builder()
        .name("最小激活高度")
        .description("低于此高度不触发悬浮")
        .defaultValue(1.5)
        .min(0.5)
        .max(10)
        .build()
    );

    private final Setting<Boolean> preventFallDamage = sgAdvanced.add(new BoolSetting.Builder()
        .name("防摔伤")
        .description("重置摔落伤害计数")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showHudInfo = sgAdvanced.add(new BoolSetting.Builder()
        .name("显示HUD信息")
        .description("在屏幕上显示悬浮状态信息")
        .defaultValue(true)
        .build()
    );

    // 状态变量
    private boolean wasInAir = false;
    private double originalY = 0;

    public SafeHoverModule() {
        super(AddonTemplate.CATEGORY, "智能悬浮", "增强版悬浮模块，提供多种悬浮模式和精细控制");
    }

    @Override
    public void onActivate() {
        wasInAir = false;
        originalY = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        // 检查自动启用条件
        if (autoEnable.get() && !isActive()) {
            if (shouldAutoEnable()) {
                toggle();
                info("自动启用悬浮");
            }
            return;
        }

        if (!isActive()) return;

        // 检查潜行禁用
        if (sneakToDisable.get() && mc.player.isSneaking()) {
            return;
        }

        // 检查移动条件
        if (onlyWhenNotMoving.get() && isMoving()) {
            return;
        }

        // 检查高度条件
        double distanceToGround = getDistanceToGround();
        if (distanceToGround > maxActivationHeight.get() || distanceToGround < minActivationHeight.get()) {
            return;
        }

        // 执行悬浮逻辑
        performHover(distanceToGround);

        // 显示HUD信息
        if (showHudInfo.get()) {
            displayHudInfo(distanceToGround);
        }
    }

    /**
     * 判断是否应该自动启用悬浮
     */
    private boolean shouldAutoEnable() {
        if (mc.player.isOnGround()) {
            wasInAir = false;
            return false;
        }

        double distanceToGround = getDistanceToGround();
        boolean shouldEnable = distanceToGround >= minActivationHeight.get() &&
            distanceToGround <= maxActivationHeight.get();

        if (shouldEnable && !wasInAir) {
            wasInAir = true;
            return true;
        }

        return false;
    }

    /**
     * 执行悬浮逻辑
     */
    private void performHover(double distanceToGround) {
        switch (mode.get()) {
            case STATIC:
                // 完全静止悬浮
                mc.player.setVelocity(mc.player.getVelocity().x, 0, mc.player.getVelocity().z);
                break;

            case SLOW_FALL:
                // 缓慢下降
                mc.player.setVelocity(mc.player.getVelocity().x, slowFallSpeed.get(), mc.player.getVelocity().z);
                break;

            case HEIGHT_LOCK:
                // 高度锁定
                handleHeightLock(distanceToGround);
                break;
        }

        // 防摔伤
        if (preventFallDamage.get()) {
            mc.player.fallDistance = 0;
        }
    }

    /**
     * 处理高度锁定模式
     */
    private void handleHeightLock(double currentDistance) {
        double targetHeight = hoverHeight.get();
        double difference = currentDistance - targetHeight;

        if (Math.abs(difference) > 0.1) {
            // 微调速度回到目标高度
            double adjustSpeed = Math.max(-0.05, Math.min(0.05, -difference * 0.1));
            mc.player.setVelocity(mc.player.getVelocity().x, adjustSpeed, mc.player.getVelocity().z);
        } else {
            // 保持在目标高度
            mc.player.setVelocity(mc.player.getVelocity().x, 0, mc.player.getVelocity().z);
        }
    }

    /**
     * 判断玩家是否正在移动
     */
    private boolean isMoving() {
        return mc.player.input.movementForward != 0 ||
            mc.player.input.movementSideways != 0 ||
            mc.player.input.jumping;
    }

    /**
     * 获取玩家距离地面的高度
     */
    private double getDistanceToGround() {
        BlockPos playerPos = mc.player.getBlockPos();
        for (int y = playerPos.getY(); y >= mc.world.getBottomY(); y--) {
            BlockPos checkPos = new BlockPos(playerPos.getX(), y, playerPos.getZ());
            if (!mc.world.getBlockState(checkPos).isAir()) {
                return mc.player.getY() - y;
            }
        }
        return Double.MAX_VALUE;
    }

    /**
     * 显示HUD信息
     */
    private void displayHudInfo(double distanceToGround) {
        // 这里可以添加HUD显示逻辑
        // 在实际使用中，你可能需要创建单独的HUD元素
        String status = String.format("悬浮: %s | 高度: %.1f | 模式: %s",
            isActive() ? "激活" : "未激活",
            distanceToGround,
            mode.get().toString());

        // 在实际实现中，这里应该调用Meteor Client的HUD系统
        // info(status); // 临时用聊天信息显示
    }

    /**
     * 悬浮模式枚举
     */
    public enum Mode {
        STATIC("完全静止"),
        SLOW_FALL("缓慢下降"),
        HEIGHT_LOCK("高度锁定");

        private final String title;

        Mode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }
}
