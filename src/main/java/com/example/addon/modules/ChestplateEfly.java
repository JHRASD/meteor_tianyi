package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.events.entity.player.PlayerMoveEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.MathHelper;

public class ChestplateEfly extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgControl = settings.createGroup("飞行控制");
    private final SettingGroup sgSpeed = settings.createGroup("速度设置");

    // ===== 核心设置 =====
    private final Setting<Boolean> instantSwap = sgGeneral.add(new BoolSetting.Builder()
        .name("即时交换")
        .description("启用真正的穿甲交换逻辑")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> swapRate = sgGeneral.add(new IntSetting.Builder()
        .name("交换频率")
        .description("执行穿甲交换的频率（刻）")
        .defaultValue(2)
        .min(1)
        .max(20)
        .visible(instantSwap::get)
        .build()
    );

    private final Setting<Boolean> syncClient = sgGeneral.add(new BoolSetting.Builder()
        .name("客户端同步")
        .description("是否在客户端也设置飞行状态")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoStart = sgGeneral.add(new BoolSetting.Builder()
        .name("自动起飞")
        .description("离地后自动开始飞行")
        .defaultValue(true)
        .build()
    );

    // ===== 飞行模式 =====
    public enum FlightMode {
        Control("控制模式"),
        Boost("加速模式"),
        Bounce("弹跳模式");

        private final String title;
        FlightMode(String title) { this.title = title; }
        public String getTitle() { return title; }
    }

    private final Setting<FlightMode> flightMode = sgControl.add(new EnumSetting.Builder<FlightMode>()
        .name("飞行模式")
        .description("选择飞行控制方式")
        .defaultValue(FlightMode.Control)
        .build()
    );

    // ===== 速度控制 =====
    private final Setting<Double> horizontalSpeed = sgSpeed.add(new DoubleSetting.Builder()
        .name("水平速度")
        .defaultValue(0.8)
        .min(0.0)
        .max(5.0)
        .sliderRange(0.0, 5.0)
        .visible(() -> flightMode.get() == FlightMode.Control)
        .build()
    );

    private final Setting<Double> verticalSpeed = sgSpeed.add(new DoubleSetting.Builder()
        .name("垂直速度")
        .defaultValue(0.4)
        .min(0.0)
        .max(2.0)
        .visible(() -> flightMode.get() == FlightMode.Control)
        .build()
    );

    private final Setting<Double> boostMultiplier = sgSpeed.add(new DoubleSetting.Builder()
        .name("加速倍率")
        .defaultValue(1.5)
        .min(0.5)
        .max(3.0)
        .visible(() -> flightMode.get() == FlightMode.Boost)
        .build()
    );

    private final Setting<Double> bounceStrength = sgSpeed.add(new DoubleSetting.Builder()
        .name("弹跳强度")
        .defaultValue(0.3)
        .min(0.1)
        .max(1.0)
        .visible(() -> flightMode.get() == FlightMode.Bounce)
        .build()
    );

    // ===== 状态变量 =====
    private int tickCounter = 0;
    private boolean isFlying = false;
    private int elytraSlot = -1;
    private int swapCounter = 0;

    public ChestplateEfly() {
        super(AddonTemplate.CATEGORY, "chestplate-efly", "修复版穿甲飞行");
    }

    @Override
    public void onActivate() {
        tickCounter = 0;
        isFlying = false;
        swapCounter = 0;
        findElytraSlot();

        if (mc.player != null) {
            mc.player.setSprinting(true);
        }
    }

    @Override
    public void onDeactivate() {
        isFlying = false;
        if (mc.player != null) {
            mc.player.stopFallFlying();
            mc.player.setSprinting(false);
        }
    }

    // ===== 查找鞘翅槽位 =====
    private void findElytraSlot() {
        elytraSlot = -1;
        if (mc.player == null) return;

        // 优先查找快捷栏（0-8）
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).getItem() == Items.ELYTRA) {
                elytraSlot = i;
                return;
            }
        }

        // 其次查找背包（9-35）
        for (int i = 9; i < 36; i++) {
            if (mc.player.getInventory().getStack(i).getItem() == Items.ELYTRA) {
                elytraSlot = i;
                return;
            }
        }
    }

    // ===== 主tick事件 =====
    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.interactionManager == null) return;

        tickCounter++;

        // 每20tick重新查找鞘翅
        if (tickCounter % 20 == 0) {
            findElytraSlot();
        }

        // 检查当前飞行状态
        isFlying = mc.player.isFallFlying();

        // 如果不是飞行状态，尝试起飞
        if (!isFlying) {
            if (autoStart.get() && shouldStartFlying()) {
                startFlight();
            }
            return;
        }

        // 飞行中：执行穿甲逻辑
        if (instantSwap.get() && isFlying) {
            swapCounter++;
            if (swapCounter >= swapRate.get()) {
                performChestplateFlight();
                swapCounter = 0;
            }
        }
    }

    // ===== 执行穿甲飞行 =====
    private void performChestplateFlight() {
        if (mc.interactionManager == null || mc.player == null) return;

        // 如果已经穿着鞘翅，只发送飞行封包
        if (mc.player.getInventory().getArmorStack(2).getItem() == Items.ELYTRA) {
            sendFlightPacket();
            return;
        }

        // 需要鞘翅才能执行穿甲
        if (elytraSlot == -1) {
            findElytraSlot();
            if (elytraSlot == -1) return;
        }

        try {
            int syncId = mc.player.currentScreenHandler.syncId;

            // 关键：使用 interactionManager.clickSlot 而不是直接发送封包
            // 1. 交换鞘翅到胸甲槽（槽位6）
            mc.interactionManager.clickSlot(syncId, 6, elytraSlot, SlotActionType.SWAP, mc.player);

            // 2. 发送飞行封包
            sendFlightPacket();

            // 3. 立即换回
            mc.interactionManager.clickSlot(syncId, 6, elytraSlot, SlotActionType.SWAP, mc.player);

        } catch (Exception e) {
            error("穿甲飞行失败: " + e.getMessage());
            // 回退到简单模式
            sendFlightPacket();
        }
    }

    // ===== 开始飞行 =====
    private void startFlight() {
        if (mc.player == null) return;

        // 如果启用穿甲模式且有鞘翅
        if (instantSwap.get() && elytraSlot != -1) {
            performChestplateFlight();
        } else {
            // 普通飞行模式
            sendFlightPacket();
        }
    }

    // ===== 发送飞行封包 =====
    private void sendFlightPacket() {
        if (mc.player == null) return;

        mc.player.networkHandler.sendPacket(
            new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING)
        );

        // 客户端状态同步
        if (syncClient.get() && !mc.player.isFallFlying()) {
            mc.player.startFallFlying();
        }
    }

    // ===== 判断是否应该开始飞行 =====
    private boolean shouldStartFlying() {
        if (mc.player == null) return false;

        return !mc.player.isOnGround()
            && mc.player.getVelocity().y < 0
            && (elytraSlot != -1 || mc.player.getInventory().getArmorStack(2).getItem() == Items.ELYTRA)
            && tickCounter > 10;
    }

    // ===== 飞行控制（保持不变）=====
    @EventHandler
    private void onPlayerMove(PlayerMoveEvent event) {
        if (!isActive() || !isFlying) return;
        if (mc.player == null) return;

        Vec3d velocity = mc.player.getVelocity();
        Vec3d newVelocity = velocity;

        switch (flightMode.get()) {
            case Control -> newVelocity = applyControlMode(velocity);
            case Boost -> newVelocity = applyBoostMode(velocity);
            case Bounce -> newVelocity = applyBounceMode(velocity);
        }

        if (!newVelocity.equals(velocity)) {
            mc.player.setVelocity(newVelocity);
            event.movement = newVelocity;
        }
    }

    private Vec3d applyControlMode(Vec3d current) {
        double motionX = 0;
        double motionY = current.y * 0.95;
        double motionZ = 0;

        if (!isMoving()) {
            return new Vec3d(current.x * 0.98, motionY, current.z * 0.98);
        }

        float yawRad = (float) Math.toRadians(mc.player.getYaw());

        // 前后移动
        if (mc.options.forwardKey.isPressed()) {
            motionX -= MathHelper.sin(yawRad) * horizontalSpeed.get();
            motionZ += MathHelper.cos(yawRad) * horizontalSpeed.get();
        }
        if (mc.options.backKey.isPressed()) {
            motionX += MathHelper.sin(yawRad) * horizontalSpeed.get();
            motionZ -= MathHelper.cos(yawRad) * horizontalSpeed.get();
        }

        // 左右移动
        if (mc.options.leftKey.isPressed()) {
            motionX -= MathHelper.cos(yawRad) * horizontalSpeed.get() * 0.7;
            motionZ -= MathHelper.sin(yawRad) * horizontalSpeed.get() * 0.7;
        }
        if (mc.options.rightKey.isPressed()) {
            motionX += MathHelper.cos(yawRad) * horizontalSpeed.get() * 0.7;
            motionZ += MathHelper.sin(yawRad) * horizontalSpeed.get() * 0.7;
        }

        // 垂直移动
        if (mc.options.jumpKey.isPressed()) {
            motionY = verticalSpeed.get();
        }
        if (mc.options.sneakKey.isPressed()) {
            motionY = -verticalSpeed.get();
        }

        return new Vec3d(motionX, motionY, motionZ);
    }

    private Vec3d applyBoostMode(Vec3d current) {
        if (!mc.options.forwardKey.isPressed()) {
            return new Vec3d(current.x * 0.98, current.y * 0.95, current.z * 0.98);
        }

        float yawRad = (float) Math.toRadians(mc.player.getYaw());
        double boostX = -MathHelper.sin(yawRad) * 0.1 * boostMultiplier.get();
        double boostZ = MathHelper.cos(yawRad) * 0.1 * boostMultiplier.get();

        return new Vec3d(
            current.x + boostX,
            current.y * 0.95,
            current.z + boostZ
        );
    }

    private Vec3d applyBounceMode(Vec3d current) {
        // 每15tick弹跳一次
        if (tickCounter % 15 == 0) {
            return new Vec3d(
                current.x * 0.9,
                bounceStrength.get(),
                current.z * 0.9
            );
        }
        return new Vec3d(current.x * 0.98, current.y * 0.95, current.z * 0.98);
    }

    // ===== 检查是否在移动 =====
    private boolean isMoving() {
        return mc.player != null && mc.player.input != null &&
            (mc.options.forwardKey.isPressed() ||
                mc.options.backKey.isPressed() ||
                mc.options.leftKey.isPressed() ||
                mc.options.rightKey.isPressed());
    }

    // ===== 模块信息 =====
    public String getInfo() {
        if (!isActive()) return "";
        String info = flightMode.get().getTitle();
        if (instantSwap.get()) info += " [穿甲]";
        if (isFlying) info += " ✓";
        return info;
    }
}
