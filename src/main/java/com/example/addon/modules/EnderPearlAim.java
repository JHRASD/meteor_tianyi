package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

public class EnderPearlAim extends Module {
    private final SettingGroup sg通用 = settings.getDefaultGroup();

    private final Setting<Integer> 最大范围 = sg通用.add(new IntSetting.Builder()
        .name("最大范围")
        .description("自动瞄准的最大距离")
        .defaultValue(50)
        .min(10)
        .max(100)
        .sliderMax(100)
        .build()
    );

    private final Setting<Double> 预判系数 = sg通用.add(new DoubleSetting.Builder()
        .name("预判系数")
        .description("对移动目标的预判程度，值越大预判越多")
        .defaultValue(1.5)
        .min(0.1)
        .max(5.0)
        .sliderMin(0.1)
        .sliderMax(5.0)
        .build()
    );

    private final Setting<Boolean> 自动切换 = sg通用.add(new BoolSetting.Builder()
        .name("自动切换")
        .description("自动切换到末影珍珠")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> 自动瞄准 = sg通用.add(new BoolSetting.Builder()
        .name("自动瞄准")
        .description("自动旋转视角朝向目标")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> 投掷间隔 = sg通用.add(new IntSetting.Builder()
        .name("投掷间隔")
        .description("每次投掷的间隔时间（游戏刻）")
        .defaultValue(10)
        .min(0)
        .max(20)
        .sliderMax(20)
        .build()
    );

    private final Setting<Boolean> 垂直修正 = sg通用.add(new BoolSetting.Builder()
        .name("垂直修正")
        .description("补偿目标的垂直移动")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> 仅瞄准飞行 = sg通用.add(new BoolSetting.Builder()
        .name("仅瞄准飞行玩家")
        .description("只瞄准使用鞘翅飞行的玩家")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> 静默瞄准 = sg通用.add(new BoolSetting.Builder()
        .name("静默瞄准")
        .description("使用客户端旋转，不会发送给服务器")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> 最小高度差 = sg通用.add(new DoubleSetting.Builder()
        .name("最小高度差")
        .description("只瞄准高度比自己高的目标")
        .defaultValue(5.0)
        .min(-50)
        .max(50)
        .sliderMin(-50)
        .sliderMax(50)
        .build()
    );

    private final Setting<Boolean> 忽略队友 = sg通用.add(new BoolSetting.Builder()
        .name("忽略队友")
        .description("忽略同一队伍的玩家")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> 忽略自己 = sg通用.add(new BoolSetting.Builder()
        .name("忽略自己")
        .description("忽略自己（防止误伤）")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> 检查障碍 = sg通用.add(new BoolSetting.Builder()
        .name("检查障碍")
        .description("检查投掷路径上是否有障碍物阻挡")
        .defaultValue(true)
        .build()
    );

    private int 冷却时间 = 0;
    private PlayerEntity 当前目标 = null;

    public EnderPearlAim() {
        super(AddonTemplate.CATEGORY, "珍珠瞄人", "自动投掷末影珍珠追击空中目标，特别适合追击使用鞘翅的玩家");
    }

    @Override
    public void onActivate() {
        冷却时间 = 0;
        当前目标 = null;
        info("珍珠自动瞄准已启用！");
    }

    @EventHandler
    private void 每刻更新(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        if (冷却时间 > 0) {
            冷却时间--;
            return;
        }

        // 查找目标
        当前目标 = 查找目标();
        if (当前目标 == null) return;

        // 检查是否有末影珍珠
        if (!有末影珍珠()) {
            error("没有末影珍珠！");
            toggle();
            return;
        }

        // 切换到末影珍珠
        if (自动切换.get() && !切换到末影珍珠()) {
            error("无法切换到末影珍珠！");
            return;
        }

        // 计算投掷角度
        float[] 旋转角度 = 计算旋转角度(当前目标);
        if (旋转角度 == null) return;

        // 检查障碍物
        if (检查障碍.get() && !路径畅通(旋转角度)) {
            return;
        }

        // 应用旋转
        if (自动瞄准.get()) {
            if (静默瞄准.get()) {
                // 静默旋转（仅客户端）
                mc.player.setYaw(旋转角度[0]);
                mc.player.setPitch(旋转角度[1]);
            } else {
                // 服务器旋转
                mc.player.networkHandler.sendPacket(
                    new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(
                        旋转角度[0], 旋转角度[1], mc.player.isOnGround()
                    )
                );
            }
        }

        // 投掷珍珠
        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
        冷却时间 = 投掷间隔.get();

        info("已向 " + 当前目标.getName().getString() + " 投掷末影珍珠！");
    }

    private PlayerEntity 查找目标() {
        PlayerEntity 最近目标 = null;
        double 最近距离 = 最大范围.get() * 最大范围.get();

        for (Entity 实体 : mc.world.getEntities()) {
            if (!(实体 instanceof PlayerEntity 玩家)) continue;
            if (忽略自己.get() && 玩家 == mc.player) continue;
            if (!玩家.isAlive()) continue;
            if (玩家.isSpectator()) continue;

            // 如果启用了"仅瞄准飞行玩家"选项
            if (仅瞄准飞行.get() && !玩家.isFallFlying()) continue;

            // 高度检查
            double 高度差 = 玩家.getY() - mc.player.getY();
            if (高度差 < 最小高度差.get()) continue;

            // 忽略队友检查
            if (忽略队友.get() && 是队友(玩家)) continue;

            double 距离 = mc.player.squaredDistanceTo(玩家);
            if (距离 < 最近距离) {
                最近目标 = 玩家;
                最近距离 = 距离;
            }
        }

        return 最近目标;
    }

    private boolean 是队友(PlayerEntity 玩家) {
        if (mc.player.getScoreboardTeam() == null) return false;
        return mc.player.getScoreboardTeam().isEqual(玩家.getScoreboardTeam());
    }

    private boolean 路径畅通(float[] 旋转角度) {
        // 简单的视线检查
        Vec3d 起始点 = mc.player.getEyePos();
        Vec3d 方向 = 从角度获取向量(旋转角度[0], 旋转角度[1]);
        Vec3d 终点 = 起始点.add(方向.multiply(最大范围.get()));

        // 使用射线检测
        net.minecraft.util.hit.BlockHitResult 命中结果 = mc.world.raycast(
            new net.minecraft.world.RaycastContext(
                起始点, 终点,
                net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
                net.minecraft.world.RaycastContext.FluidHandling.NONE,
                mc.player
            )
        );

        return 命中结果.getType() == net.minecraft.util.hit.HitResult.Type.MISS;
    }

    private Vec3d 从角度获取向量(float 偏航角, float 俯仰角) {
        float 俯仰角弧度 = (float) Math.toRadians(-俯仰角);
        float 偏航角弧度 = (float) Math.toRadians(-偏航角);

        float 水平长度 = (float) Math.cos(俯仰角弧度);

        return new Vec3d(
            -水平长度 * Math.sin(偏航角弧度),
            Math.sin(俯仰角弧度),
            水平长度 * Math.cos(偏航角弧度)
        );
    }

    private float[] 计算旋转角度(PlayerEntity 目标) {
        Vec3d 玩家位置 = mc.player.getEyePos();
        Vec3d 目标位置 = 目标.getPos().add(0, 目标.getHeight() / 2, 0);

        // 预测目标位置
        Vec3d 目标速度 = 目标.getVelocity();
        Vec3d 预测位置 = 目标位置.add(
            目标速度.x * 预判系数.get(),
            垂直修正.get() ? 目标速度.y * 预判系数.get() * 0.5 : 0,
            目标速度.z * 预判系数.get()
        );

        // 计算到目标的向量
        Vec3d 方向向量 = 预测位置.subtract(玩家位置);
        double 距离 = 方向向量.length();

        if (距离 > 最大范围.get()) return null;

        // 计算角度
        return 计算珍珠角度(方向向量, 距离);
    }

    private float[] 计算珍珠角度(Vec3d 方向向量, double 距离) {
        // 末影珍珠的物理参数
        double 重力 = 0.03;
        double 初始速度 = 1.5;

        // 水平距离
        double 水平距离 = Math.sqrt(方向向量.x * 方向向量.x + 方向向量.z * 方向向量.z);
        double 垂直距离 = 方向向量.y;

        // 计算最佳投掷角度
        double 最佳角度 = 计算最佳投掷角度(水平距离, 垂直距离, 初始速度, 重力);

        if (Double.isNaN(最佳角度)) {
            // 使用默认角度
            最佳角度 = Math.toRadians(45.0);
        }

        // 计算偏航角（左右）
        double 偏航角 = Math.toDegrees(Math.atan2(方向向量.z, 方向向量.x)) - 90;

        // 应用俯仰角（上下）
        double 俯仰角 = -Math.toDegrees(最佳角度);

        // 限制角度范围
        偏航角 = 角度标准化(偏航角);
        俯仰角 = Math.max(-90, Math.min(90, 俯仰角));

        return new float[]{(float) 偏航角, (float) 俯仰角};
    }

    private double 计算最佳投掷角度(double 水平距离, double 垂直距离, double 速度, double 重力) {
        if (水平距离 < 0.1) return Math.toRadians(90.0); // 垂直向上

        double 速度平方 = 速度 * 速度;
        double 判别式 = 速度平方 * 速度平方 - 重力 * (重力 * 水平距离 * 水平距离 + 2 * 垂直距离 * 速度平方);

        if (判别式 < 0) {
            // 无解，使用默认角度
            return Math.toRadians(45.0);
        }

        double 根号判别式 = Math.sqrt(判别式);
        double 角度1 = Math.atan((速度平方 + 根号判别式) / (重力 * 水平距离));
        double 角度2 = Math.atan((速度平方 - 根号判别式) / (重力 * 水平距离));

        // 选择较小的角度（更平的轨迹）
        return Math.min(角度1, 角度2);
    }

    private double 角度标准化(double 角度) {
        角度 %= 360.0;
        if (角度 > 180) 角度 -= 360;
        if (角度 < -180) 角度 += 360;
        return 角度;
    }

    private boolean 有末影珍珠() {
        // 使用Meteor的InvUtils检查物品
        return InvUtils.find(Items.ENDER_PEARL).count() > 0;
    }

    private boolean 切换到末影珍珠() {
        // 使用Meteor的InvUtils查找并切换物品
        int 珍珠槽位 = InvUtils.findInHotbar(Items.ENDER_PEARL).slot();
        if (珍珠槽位 == -1) return false;

        InvUtils.swap(珍珠槽位, false);
        return true;
    }

    @Override
    public String getInfoString() {
        return 当前目标 != null ? 当前目标.getName().getString() : null;
    }

    @Override
    public void onDeactivate() {
        当前目标 = null;
        冷却时间 = 0;
        info("珍珠自动瞄准已禁用！");
    }
}
