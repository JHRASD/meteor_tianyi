package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.VehicleMoveC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Random;

public class BoatFly extends Module {
    public static final Category MOVEMENT_CATEGORY = new Category("移动");

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgSpeed = settings.createGroup("速度设置");
    private final SettingGroup sgAntiCheat = settings.createGroup("反作弊绕过");

    // 速度设置
    private final Setting<Double> speedMultiplier = sgSpeed.add(new DoubleSetting.Builder()
        .name("速度倍数")
        .description("船移动速度的倍数")
        .defaultValue(5.0)
        .min(1.0)
        .max(20.0)
        .sliderMin(1.0)
        .sliderMax(10.0)
        .build()
    );

    // 反作弊绕过设置
    private final Setting<Boolean> maintainRidingState = sgAntiCheat.add(new BoolSetting.Builder()
        .name("保持骑乘状态")
        .description("避免服务器检测到状态不一致")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> realisticPhysics = sgAntiCheat.add(new BoolSetting.Builder()
        .name("真实物理")
        .description("模拟真实的船物理行为")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> waterSurfaceCheck = sgAntiCheat.add(new BoolSetting.Builder()
        .name("水面检测")
        .description("确保船在水面移动")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> maxSpeed = sgAntiCheat.add(new DoubleSetting.Builder()
        .name("最大速度")
        .description("避免速度过快被检测")
        .defaultValue(3.0)
        .min(0.5)
        .max(10.0)
        .build()
    );

    private final Setting<Boolean> showInfo = sgGeneral.add(new BoolSetting.Builder()
        .name("显示信息")
        .description("在聊天栏显示操作信息")
        .defaultValue(true)
        .build()
    );

    // 状态变量
    private BoatEntity currentBoat;
    private boolean isActuallyRiding = false;
    private int operationTimer = 0;
    private Random random = new Random();
    private Vec3d lastValidBoatPos;

    public BoatFly() {
        super(AddonTemplate.CATEGORY, "智能船加速", "绕过服务器检测的船加速");
    }

    @Override
    public void onActivate() {
        currentBoat = null;
        isActuallyRiding = false;
        operationTimer = 0;
        lastValidBoatPos = null;

        if (showInfo.get()) {
            info("智能船加速已启动");
        }
    }

    @Override
    public void onDeactivate() {
        if (isActuallyRiding && currentBoat != null && mc.player != null) {
            // 正常下船
            mc.player.networkHandler.sendPacket(
                PlayerInteractEntityC2SPacket.interact(currentBoat, false, Hand.MAIN_HAND)
            );
        }

        if (showInfo.get()) {
            info("智能船加速已关闭");
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;

        operationTimer++;

        // 每3tick操作一次
        if (operationTimer < 3) return;
        operationTimer = 0;

        performSmartBoost();
    }

    private void performSmartBoost() {
        // 1. 确保有船可用
        if (!ensureBoatAvailable()) return;

        // 2. 确保骑乘状态一致
        if (!ensureRidingStateConsistent()) return;

        // 3. 执行智能加速
        applySmartBoost();
    }

    private boolean ensureBoatAvailable() {
        if (currentBoat == null || currentBoat.isRemoved()) {
            currentBoat = findSuitableBoat();
            if (currentBoat == null) {
                if (showInfo.get()) {
                    error("未找到合适的船");
                }
                return false;
            }
            lastValidBoatPos = currentBoat.getPos();
        }
        return true;
    }

    private boolean ensureRidingStateConsistent() {
        boolean clientRiding = mc.player.getVehicle() == currentBoat;

        if (maintainRidingState.get()) {
            // 保持骑乘状态一致
            if (!clientRiding && isActuallyRiding) {
                // 客户端没骑乘但服务器认为在骑乘，需要上船
                mountBoat();
                return false; // 这tick不加速，等待状态同步
            } else if (clientRiding && !isActuallyRiding) {
                // 客户端在骑乘但服务器认为没骑乘，需要下船
                dismountBoat();
                return false;
            }
        }

        isActuallyRiding = clientRiding;
        return true;
    }

    private void applySmartBoost() {
        if (!isActuallyRiding) {
            // 不在船上，先上船
            if (mountBoat()) {
                isActuallyRiding = true;
            }
            return;
        }

        // 计算智能加速
        Vec3d boostVelocity = calculateSmartBoost();

        // 应用加速
        applyBoatBoost(boostVelocity);

        // 可选：偶尔下船来重置状态
        if (random.nextInt(20) == 0) {
            dismountBoat();
            isActuallyRiding = false;
        }
    }

    private Vec3d calculateSmartBoost() {
        Vec3d lookVector = mc.player.getRotationVec(1.0F);

        // 基础速度计算
        double baseSpeed = 0.3 * speedMultiplier.get();

        // 限制最大速度
        baseSpeed = Math.min(baseSpeed, maxSpeed.get());

        // 应用真实物理
        if (realisticPhysics.get()) {
            baseSpeed = applyRealisticPhysics(baseSpeed, lookVector);
        }

        return new Vec3d(
            lookVector.x * baseSpeed,
            getVerticalComponent(),
            lookVector.z * baseSpeed
        );
    }

    private double applyRealisticPhysics(double baseSpeed, Vec3d direction) {
        // 模拟真实的水阻力
        double waterResistance = 1.0;
        if (currentBoat != null && currentBoat.isTouchingWater()) {
            waterResistance = 0.8; // 水中阻力更大
        }

        // 考虑船的当前速度
        Vec3d currentVelocity = currentBoat.getVelocity();
        double currentSpeed = currentVelocity.length();

        // 加速不能太快，模拟惯性
        double maxAcceleration = 0.5;
        if (baseSpeed - currentSpeed > maxAcceleration) {
            baseSpeed = currentSpeed + maxAcceleration;
        }

        return baseSpeed * waterResistance;
    }

    private double getVerticalComponent() {
        if (!waterSurfaceCheck.get()) {
            return 0.0;
        }

        // 确保船在水面
        BlockPos boatPos = currentBoat.getBlockPos();
        World world = currentBoat.getEntityWorld();

        if (!world.getFluidState(boatPos).isEmpty()) {
            // 船在水中，给一点向上的力
            return 0.05;
        } else {
            // 船在陆地，不给垂直速度
            return 0.0;
        }
    }

    private void applyBoatBoost(Vec3d boostVelocity) {
        // 设置船的速度
        currentBoat.setVelocity(boostVelocity);

        // 同步船的位置到服务器
        syncBoatPosition();

        // 更新最后有效位置
        lastValidBoatPos = currentBoat.getPos();
    }

    private void syncBoatPosition() {
        if (currentBoat == null) return;

        // 发送船移动包
        VehicleMoveC2SPacket packet = new VehicleMoveC2SPacket(currentBoat);
        mc.player.networkHandler.sendPacket(packet);
    }

    private boolean mountBoat() {
        if (currentBoat == null) return false;

        mc.player.networkHandler.sendPacket(
            PlayerInteractEntityC2SPacket.interact(currentBoat, false, Hand.MAIN_HAND)
        );

        if (showInfo.get()) {
            info("上船");
        }
        return true;
    }

    private void dismountBoat() {
        if (currentBoat == null) return;

        mc.player.networkHandler.sendPacket(
            PlayerInteractEntityC2SPacket.interact(currentBoat, false, Hand.MAIN_HAND)
        );

        if (showInfo.get()) {
            info("下船");
        }
    }

    private BoatEntity findSuitableBoat() {
        for (Entity entity : mc.world.getEntities()) {
            if (entity instanceof BoatEntity) {
                double distance = entity.distanceTo(mc.player);
                if (distance <= 5.0) {
                    return (BoatEntity) entity;
                }
            }
        }
        return null;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (isActive()) {
            toggle();
        }
    }

    @Override
    public String getInfoString() {
        if (currentBoat == null) return "无船";
        return isActuallyRiding ? "骑乘中" : "准备";
    }
}
