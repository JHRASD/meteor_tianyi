package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.entity.DamageUtils;
import meteordevelopment.meteorclient.utils.entity.SortPriority;
import meteordevelopment.meteorclient.utils.entity.TargetUtils;
import meteordevelopment.meteorclient.utils.player.*;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.*;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AnchorAuraPlus extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgTarget = settings.createGroup("目标");
    private final SettingGroup sgPlace = settings.createGroup("放置");
    private final SettingGroup sgBreak = settings.createGroup("破坏");
    private final SettingGroup sgDamage = settings.createGroup("伤害计算");
    private final SettingGroup sgRotation = settings.createGroup("旋转");
    private final SettingGroup sgRender = settings.createGroup("渲染");

    // General - 参考原版
    private final Setting<Boolean> inventorySwap = sgGeneral.add(new BoolSetting.Builder()
        .name("背包交换")
        .description("允许从背包中交换物品")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> breakCrystals = sgGeneral.add(new BoolSetting.Builder()
        .name("破坏水晶")
        .description("自动破坏锚上的水晶")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> spamMode = sgGeneral.add(new BoolSetting.Builder()
        .name("快速模式")
        .description("快速连续放置和激活锚")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> updateDelay = sgGeneral.add(new IntSetting.Builder()
        .name("更新延迟")
        .description("位置重新计算的延迟(毫秒)")
        .defaultValue(200)
        .range(50, 1000)
        .sliderMax(500)
        .build()
    );

    private final Setting<Boolean> usingPause = sgGeneral.add(new BoolSetting.Builder()
        .name("使用时暂停")
        .description("使用物品时暂停模块")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> silentSwap = sgGeneral.add(new BoolSetting.Builder()
        .name("静默切换")
        .description("静默切换物品栏，不显示切换动画")
        .defaultValue(true)
        .build()
    );

    // Target - 参考原版
    private final Setting<Double> targetRange = sgTarget.add(new DoubleSetting.Builder()
        .name("目标范围")
        .description("选择目标的最大范围")
        .defaultValue(8.0)
        .min(0)
        .sliderMax(12)
        .build()
    );

    private final Setting<SortPriority> targetPriority = sgTarget.add(new EnumSetting.Builder<SortPriority>()
        .name("目标优先级")
        .description("选择目标的优先级")
        .defaultValue(SortPriority.LowestHealth)
        .build()
    );

    private final Setting<Double> placeRange = sgTarget.add(new DoubleSetting.Builder()
        .name("放置范围")
        .description("允许放置锚的最大距离")
        .defaultValue(5.0)
        .min(0)
        .sliderMax(6)
        .build()
    );

    private final Setting<Boolean> targetPredict = sgTarget.add(new BoolSetting.Builder()
        .name("目标预测")
        .description("预测目标移动")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> predictTicks = sgTarget.add(new IntSetting.Builder()
        .name("预测帧数")
        .description("预测目标移动的帧数")
        .defaultValue(4)
        .range(0, 10)
        .sliderMax(5)
        .visible(targetPredict::get)
        .build()
    );

    // Place - 参考原版
    private final Setting<Integer> placeDelay = sgPlace.add(new IntSetting.Builder()
        .name("放置延迟")
        .description("放置锚的延迟(毫秒)")
        .defaultValue(100)
        .range(0, 500)
        .sliderMax(250)
        .build()
    );

    private final Setting<Boolean> requireSupport = sgPlace.add(new BoolSetting.Builder()
        .name("需要支撑")
        .description("锚需要支撑方块")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> smartSupport = sgPlace.add(new BoolSetting.Builder()
        .name("智能支撑")
        .description("智能选择支撑方块位置")
        .defaultValue(true)
        .visible(requireSupport::get)
        .build()
    );

    private final Setting<Boolean> packetPlace = sgPlace.add(new BoolSetting.Builder()
        .name("数据包放置")
        .description("使用数据包放置，绕过客户端检查")
        .defaultValue(false)
        .build()
    );

    // Break - 参考原版
    private final Setting<Integer> breakDelay = sgBreak.add(new IntSetting.Builder()
        .name("破坏延迟")
        .description("破坏锚的延迟(毫秒)")
        .defaultValue(100)
        .range(0, 500)
        .sliderMax(250)
        .build()
    );

    private final Setting<Integer> fillDelay = sgBreak.add(new IntSetting.Builder()
        .name("充能延迟")
        .description("给锚充能的延迟(毫秒)")
        .defaultValue(100)
        .range(0, 500)
        .sliderMax(250)
        .build()
    );

    // Damage - 参考原版
    private final Setting<Double> minDamage = sgDamage.add(new DoubleSetting.Builder()
        .name("最小伤害")
        .description("对目标的最小伤害要求")
        .defaultValue(4.0)
        .min(0)
        .sliderMax(36)
        .build()
    );

    private final Setting<Double> breakMinDamage = sgDamage.add(new DoubleSetting.Builder()
        .name("破坏最小伤害")
        .description("破坏锚的最小伤害要求")
        .defaultValue(4.0)
        .min(0)
        .sliderMax(36)
        .build()
    );

    private final Setting<Double> headDamage = sgDamage.add(new DoubleSetting.Builder()
        .name("头部伤害阈值")
        .description("强制头部位置的伤害阈值")
        .defaultValue(7.0)
        .min(0)
        .sliderMax(36)
        .build()
    );

    private final Setting<Double> maxSelfDamage = sgDamage.add(new DoubleSetting.Builder()
        .name("最大自伤")
        .description("允许的最大自身伤害")
        .defaultValue(8.0)
        .min(0)
        .sliderMax(36)
        .build()
    );

    private final Setting<Double> preferDamage = sgDamage.add(new DoubleSetting.Builder()
        .name("优先伤害")
        .description("优先选择的伤害值")
        .defaultValue(7.0)
        .min(0)
        .sliderMax(36)
        .build()
    );

    private final Setting<Boolean> terrainIgnore = sgDamage.add(new BoolSetting.Builder()
        .name("忽略地形")
        .description("伤害计算时忽略地形阻挡")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> noSuicide = sgDamage.add(new BoolSetting.Builder()
        .name("防止自杀")
        .description("防止伤害超过自身血量")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> smartCheck = sgDamage.add(new BoolSetting.Builder()
        .name("智能检查")
        .description("自伤大于对敌伤害时跳过")
        .defaultValue(true)
        .build()
    );

    // Rotation - 参考原版
    private final Setting<RotationMode> rotationMode = sgRotation.add(new EnumSetting.Builder<RotationMode>()
        .name("旋转模式")
        .description("旋转的实现方式")
        .defaultValue(RotationMode.Hybrid)
        .build()
    );

    private final Setting<Boolean> yawStep = sgRotation.add(new BoolSetting.Builder()
        .name("Yaw步进")
        .description("平滑旋转yaw轴")
        .defaultValue(true)
        .visible(() -> rotationMode.get() == RotationMode.Client || rotationMode.get() == RotationMode.Hybrid)
        .build()
    );

    private final Setting<Double> stepSize = sgRotation.add(new DoubleSetting.Builder()
        .name("步进大小")
        .description("每帧旋转的最大角度")
        .defaultValue(5.0)
        .min(0.01)
        .max(45.0)
        .visible(() -> rotationMode.get() == RotationMode.Client || rotationMode.get() == RotationMode.Hybrid)
        .build()
    );

    private final Setting<Boolean> checkFov = sgRotation.add(new BoolSetting.Builder()
        .name("FOV检查")
        .description("只在视野内操作")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> fov = sgRotation.add(new DoubleSetting.Builder()
        .name("FOV范围")
        .description("视野范围")
        .defaultValue(20.0)
        .min(0)
        .max(360)
        .visible(checkFov::get)
        .build()
    );

    private final Setting<Double> rotationSpeed = sgRotation.add(new DoubleSetting.Builder()
        .name("旋转速度")
        .description("旋转到目标的速度")
        .defaultValue(180.0)
        .min(1)
        .max(360)
        .build()
    );

    // Render - 参考原版
    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("渲染")
        .description("渲染锚的位置")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("形状模式")
        .description("渲染方式")
        .defaultValue(ShapeMode.Both)
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> placeSideColor = sgRender.add(new ColorSetting.Builder()
        .name("放置侧面颜色")
        .description("放置方块的填充颜色")
        .defaultValue(new SettingColor(255, 0, 0, 75))
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> placeLineColor = sgRender.add(new ColorSetting.Builder()
        .name("放置线条颜色")
        .description("放置方块的边框颜色")
        .defaultValue(new SettingColor(255, 0, 0, 255))
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> breakSideColor = sgRender.add(new ColorSetting.Builder()
        .name("破坏侧面颜色")
        .description("破坏方块的填充颜色")
        .defaultValue(new SettingColor(255, 100, 0, 75))
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> breakLineColor = sgRender.add(new ColorSetting.Builder()
        .name("破坏线条颜色")
        .description("破坏方块的边框颜色")
        .defaultValue(new SettingColor(255, 100, 0, 255))
        .visible(render::get)
        .build()
    );

    // 私有变量
    private PlayerEntity target;
    private PlayerEntity displayTarget;
    private BlockPos currentPos;
    private BlockPos renderPos;
    private BlockPos breakPos;
    private double lastDamage;
    private int placeTimer;
    private int breakTimer;
    private int fillTimer;
    private int updateTimer;
    private final List<BlockPos> chargedAnchors = new ArrayList<>();
    private final Map<BlockPos, Long> miningStartTime = new HashMap<>();

    // 旋转相关
    private Vec3d directionVec = null;
    private float targetYaw = 0;
    private float targetPitch = 0;
    private float currentYaw = 0;
    private float currentPitch = 0;
    private boolean isRotating = false;
    private float serverYaw = 0;
    private float serverPitch = 0;

    // 旋转模式枚举
    public enum RotationMode {
        Client("客户端"),
        Packet("数据包"),
        Hybrid("混合"),
        None("无");

        private final String title;

        RotationMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public AnchorAuraPlus() {
        super(AddonTemplate.CATEGORY, "重生锚光环增强版", "自动放置并引爆重生锚以伤害敌人 - 修复版");
    }

    @Override
    public void onActivate() {
        target = null;
        displayTarget = null;
        currentPos = null;
        renderPos = null;
        breakPos = null;
        placeTimer = 0;
        breakTimer = 0;
        fillTimer = 0;
        updateTimer = 0;
        chargedAnchors.clear();
        miningStartTime.clear();
        lastDamage = 0;
        directionVec = null;
        isRotating = false;
        serverYaw = mc.player != null ? mc.player.getYaw() : 0;
        serverPitch = mc.player != null ? mc.player.getPitch() : 0;
    }

    @Override
    public void onDeactivate() {
        target = null;
        displayTarget = null;
        currentPos = null;
        renderPos = null;
        breakPos = null;
        directionVec = null;
        isRotating = false;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.world == null || mc.player == null) return;

        // 检查维度
        if (mc.world.getDimension().respawnAnchorWorks()) {
            error("下界无法使用锚，模块已关闭。");
            toggle();
            return;
        }

        // 检查暂停条件
        if (mc.player.isSneaking()) {
            currentPos = null;
            return;
        }

        if (usingPause.get() && mc.player.isUsingItem()) {
            currentPos = null;
            return;
        }

        // 更新目标
        if (TargetUtils.isBadTarget(target, targetRange.get())) {
            target = TargetUtils.getPlayerTarget(targetRange.get(), targetPriority.get());
            if (TargetUtils.isBadTarget(target, targetRange.get())) {
                currentPos = null;
                displayTarget = null;
                renderPos = null;
                return;
            }
        }

        // 检查物品
        if (!hasRequiredItems()) {
            currentPos = null;
            renderPos = null;
            return;
        }

        // 更新计时器
        updateTimer++;
        placeTimer++;
        breakTimer++;
        fillTimer++;

        // 重新计算最佳位置
        if (updateTimer * 50 >= updateDelay.get()) {
            updateTimer = 0;
            calculateBestPosition();
        }

        // 执行操作
        if (currentPos != null) {
            executeOperations();
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get() || mc.world.getDimension().respawnAnchorWorks()) return;

        // 渲染放置位置
        if (renderPos != null && currentPos != null) {
            event.renderer.box(renderPos, placeSideColor.get(), placeLineColor.get(), shapeMode.get(), 0);
        }

        // 渲染破坏位置
        if (breakPos != null) {
            event.renderer.box(breakPos, breakSideColor.get(), breakLineColor.get(), shapeMode.get(), 0);
        }
    }

    @Override
    public String getInfoString() {
        if (displayTarget != null && currentPos != null && !mc.world.getDimension().respawnAnchorWorks()) {
            return String.format("%.1f", lastDamage);
        }
        return null;
    }

    // ============== 核心方法 ===============

    private boolean hasRequiredItems() {
        // 需要重生锚、荧石
        FindItemResult anchor = inventorySwap.get() ?
            InvUtils.find(Items.RESPAWN_ANCHOR) :
            InvUtils.findInHotbar(Items.RESPAWN_ANCHOR);

        FindItemResult glowstone = inventorySwap.get() ?
            InvUtils.find(Items.GLOWSTONE) :
            InvUtils.findInHotbar(Items.GLOWSTONE);

        return anchor.found() && glowstone.found();
    }

    private void calculateBestPosition() {
        if (target == null) {
            currentPos = null;
            displayTarget = null;
            return;
        }

        // 先检查已有锚
        for (BlockPos anchorPos : findNearbyAnchors()) {
            if (anchorPos.toCenterPos().distanceTo(mc.player.getPos()) > placeRange.get()) {
                continue;
            }

            double targetDamage = calculateDamage(anchorPos, target);
            double selfDamage = calculateDamage(anchorPos, mc.player);

            if (!passDamageCheck(targetDamage, selfDamage, false)) {
                continue;
            }

            if (targetDamage >= preferDamage.get()) {
                currentPos = anchorPos;
                lastDamage = targetDamage;
                displayTarget = target;
                renderPos = anchorPos;
                breakPos = chargedAnchors.contains(anchorPos) ? anchorPos : null;
                return;
            }
        }

        double bestDamage = minDamage.get();
        BlockPos bestPos = null;
        boolean bestIsExisting = false;

        // 获取预测位置
        Vec3d targetPos = getPredictedPosition(target);

        // 搜索范围
        int radius = (int) Math.ceil(placeRange.get());
        BlockPos center = mc.player.getBlockPos();
        Vec3d playerPos = mc.player.getPos();

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    BlockPos pos = center.add(dx, dy, dz);

                    // 检查距离
                    if (pos.toCenterPos().distanceTo(playerPos) > placeRange.get()) continue;

                    // 检查是否可见
                    if (!canSee(pos.toCenterPos(), targetPos)) continue;

                    // 伤害计算
                    double targetDamage = calculateDamage(pos, target);
                    double selfDamage = calculateDamage(pos, mc.player);

                    if (!passDamageCheck(targetDamage, selfDamage, false)) continue;

                    // 检查是否可放置
                    boolean isExisting = mc.world.getBlockState(pos).getBlock() == Blocks.RESPAWN_ANCHOR;
                    boolean canPlace = isExisting || canPlaceAt(pos);

                    if (!canPlace) continue;

                    if (targetDamage > bestDamage) {
                        bestDamage = targetDamage;
                        bestPos = pos;
                        bestIsExisting = isExisting;
                    }
                }
            }
        }

        if (bestPos != null) {
            currentPos = bestPos;
            lastDamage = bestDamage;
            displayTarget = target;
            renderPos = bestIsExisting ? bestPos : getSmartSupportPosition(bestPos);
            breakPos = bestIsExisting && chargedAnchors.contains(bestPos) ? bestPos : null;
        } else {
            currentPos = null;
            displayTarget = null;
            renderPos = null;
            breakPos = null;
        }
    }

    private void executeOperations() {
        // 破坏水晶
        if (breakCrystals.get()) {
            breakCrystalsOnAnchor(currentPos);
        }

        // 检查方块状态
        BlockState state = mc.world.getBlockState(currentPos);
        boolean isAnchor = state.getBlock() == Blocks.RESPAWN_ANCHOR;

        if (isAnchor) {
            handleExistingAnchor();
        } else {
            handleNewAnchor();
        }
    }

    private void handleExistingAnchor() {
        boolean isCharged = chargedAnchors.contains(currentPos);

        if (isCharged) {
            // 破坏锚
            if (breakTimer * 50 >= breakDelay.get()) {
                breakTimer = 0;

                if (!canBreakSafely(currentPos)) {
                    currentPos = null;
                    return;
                }

                breakAnchor(currentPos);

                chargedAnchors.remove(currentPos);
                breakPos = null;

                if (spamMode.get()) {
                    updateTimer = updateDelay.get();
                }
            }
        } else {
            // 充能锚（修复的关键！）
            if (fillTimer * 50 >= fillDelay.get()) {
                fillTimer = 0;

                // 使用静默切换
                if (silentSwapToItem(getGlowstone())) {
                    // 充能锚（使用正确的交互方式）
                    activateAnchor(currentPos);

                    chargedAnchors.add(currentPos);
                    breakPos = currentPos;
                }
            }
        }
    }

    private void handleNewAnchor() {
        // 检查支撑
        if (requireSupport.get()) {
            BlockPos supportPos = getSmartSupportPosition(currentPos);
            if (supportPos != null && mc.world.getBlockState(supportPos).isAir()) {
                if (placeTimer * 50 >= placeDelay.get()) {
                    placeTimer = 0;

                    FindItemResult supportBlock = getSupportBlock();
                    if (silentSwapToItem(supportBlock)) {
                        placeBlock(supportPos, supportBlock, true);
                    }
                }
                return;
            }
        }

        // 放置锚
        if (placeTimer * 50 >= placeDelay.get()) {
            placeTimer = 0;

            FindItemResult anchor = getAnchor();
            if (silentSwapToItem(anchor)) {
                placeBlock(currentPos, anchor, true);
            }
        }
    }

    // ============== 修复的关键方法 ===============

    // 1. 修复支撑方块逻辑
    private BlockPos getSmartSupportPosition(BlockPos anchorPos) {
        if (!smartSupport.get()) {
            // 简单支撑：检查下方
            BlockPos below = anchorPos.down();
            if (mc.world.getBlockState(below).isAir() && canPlaceAt(below)) {
                return below;
            }
            return null;
        }

        // 智能支撑：寻找最佳支撑位置
        List<BlockPos> possibleSupports = new ArrayList<>();

        // 检查下方
        BlockPos below = anchorPos.down();
        if (mc.world.getBlockState(below).isAir() && canPlaceAt(below)) {
            possibleSupports.add(below);
        }

        // 检查周围
        for (Direction dir : Direction.values()) {
            if (dir == Direction.UP) continue;

            BlockPos supportPos = anchorPos.offset(dir);
            if (mc.world.getBlockState(supportPos).isAir() && canPlaceAt(supportPos)) {
                possibleSupports.add(supportPos);
            }
        }

        // 选择离玩家最近的支撑位置
        BlockPos bestSupport = null;
        double closestDistance = Double.MAX_VALUE;

        for (BlockPos support : possibleSupports) {
            double distance = support.toCenterPos().distanceTo(mc.player.getEyePos());
            if (distance < closestDistance) {
                closestDistance = distance;
                bestSupport = support;
            }
        }

        return bestSupport;
    }

    // 2. 修复充能锚的方法
    private void activateAnchor(BlockPos pos) {
        // 修复：正确的锚充能方法
        if (mc.world.getBlockState(pos).getBlock() != Blocks.RESPAWN_ANCHOR) {
            return;
        }

        // 获取锚的放置面
        Direction side = getPlaceSide(pos);
        if (side == null) {
            // 尝试默认方向
            side = Direction.UP;
        }

        // 将变量复制为final
        final Direction finalSide = side;
        final BlockPos finalPos = pos;
        final Vec3d hitVec = new Vec3d(
            finalPos.getX() + 0.5,
            finalPos.getY() + 0.5,
            finalPos.getZ() + 0.5
        );

        // 旋转并交互
        rotateAndAct(hitVec, finalSide, finalPos, new Runnable() {
            @Override
            public void run() {
                // 发送数据包交互
                BlockHitResult hitResult = new BlockHitResult(hitVec, finalSide, finalPos, false);
                if (mc.getNetworkHandler() != null) {
                    mc.getNetworkHandler().sendPacket(new PlayerInteractBlockC2SPacket(
                        Hand.MAIN_HAND,
                        hitResult,
                        0
                    ));

                    // 客户端摆动
                    mc.player.swingHand(Hand.MAIN_HAND);
                }
            }
        });
    }

    // 3. 静默切换物品栏（缺失的方法）
    private boolean silentSwapToItem(FindItemResult item) {
        if (!item.found()) return false;

        int oldSlot = mc.player.getInventory().selectedSlot;

        if (silentSwap.get()) {
            // 静默切换：使用数据包
            if (item.isHotbar()) {
                // 切换快捷栏
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(item.slot()));
                mc.player.getInventory().selectedSlot = item.slot();
            } else {
                // 交换物品
                InvUtils.move().from(item.slot()).toHotbar(oldSlot);
            }
        } else {
            // 普通切换
            if (inventorySwap.get() && !item.isHotbar()) {
                InvUtils.swap(item.slot(), true);
            } else {
                InvUtils.swap(item.slot(), false);
            }
        }

        return true;
    }

    // 4. 旋转系统（缺失的方法）
    private void rotateAndAct(Vec3d targetPos, Direction side, BlockPos pos, Runnable action) {
        if (rotationMode.get() == RotationMode.None) {
            action.run();
            return;
        }

        // 计算旋转角度
        float yaw = (float) Rotations.getYaw(targetPos);
        float pitch = (float) Rotations.getPitch(targetPos);

        switch (rotationMode.get()) {
            case Packet:
                // 纯数据包旋转
                sendPacketRotation(yaw, pitch);
                // 延迟执行动作
                new Thread(() -> {
                    try {
                        Thread.sleep(50); // 50ms延迟
                        mc.execute(action);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
                }).start();
                break;

            case Client:
                // 纯客户端旋转
                if (yawStep.get()) {
                    smoothClientRotate(yaw, pitch, action);
                } else {
                    Rotations.rotate(yaw, pitch, action);
                }
                break;

            case Hybrid:
                // 混合模式：客户端平滑旋转+数据包确认
                smoothClientRotate(yaw, pitch, new Runnable() {
                    @Override
                    public void run() {
                        // 发送数据包确认旋转
                        sendPacketRotation(yaw, pitch);
                        action.run();
                    }
                });
                break;
        }
    }

    // 发送数据包旋转（缺失的方法）
    private void sendPacketRotation(float yaw, float pitch) {
        // Minecraft 1.21.1 的数据包格式
        double x = mc.player.getX();
        double y = mc.player.getY();
        double z = mc.player.getZ();
        boolean onGround = mc.player.isOnGround();

        // 发送完整移动数据包
        PlayerMoveC2SPacket.Full packet = new PlayerMoveC2SPacket.Full(x, y, z, yaw, pitch, onGround);
        mc.getNetworkHandler().sendPacket(packet);

        // 更新服务器角度记录
        serverYaw = yaw;
        serverPitch = pitch;
    }

    // 客户端平滑旋转（缺失的方法）
    private void smoothClientRotate(float targetYaw, float targetPitch, Runnable action) {
        float currentYaw = mc.player.getYaw();
        float currentPitch = mc.player.getPitch();

        // 计算角度差
        float yawDiff = angleDiff(currentYaw, targetYaw);
        float pitchDiff = angleDiff(currentPitch, targetPitch);

        // 计算步进
        float step = stepSize.get().floatValue();
        float yawStepSize = Math.min(Math.abs(yawDiff), step) * Math.signum(yawDiff);
        float pitchStepSize = Math.min(Math.abs(pitchDiff), step) * Math.signum(pitchDiff);

        // 应用旋转
        mc.player.setYaw(currentYaw + yawStepSize);
        mc.player.setPitch(currentPitch + pitchStepSize);

        // 执行动作
        if (action != null) {
            action.run();
        }
    }

    // 角度差计算（缺失的方法）
    private float angleDiff(float a, float b) {
        float diff = b - a;
        while (diff < -180) diff += 360;
        while (diff > 180) diff -= 360;
        return diff;
    }

    // 5. 放置方块方法（支持数据包放置）
    private void placeBlock(BlockPos pos, FindItemResult item, boolean checkRotation) {
        if (!canPlaceAt(pos)) {
            return;
        }

        // 获取放置面
        Direction side = getPlaceSide(pos);
        if (side == null) return;

        final BlockPos finalPos = pos;
        final Direction finalSide = side;
        final FindItemResult finalItem = item;

        BlockPos neighbor = finalPos.offset(finalSide.getOpposite());
        final BlockPos finalNeighbor = neighbor;
        final Vec3d hitVec = new Vec3d(
            finalNeighbor.getX() + 0.5 + (double)finalSide.getVector().getX() * 0.5,
            finalNeighbor.getY() + 0.5 + (double)finalSide.getVector().getY() * 0.5,
            finalNeighbor.getZ() + 0.5 + (double)finalSide.getVector().getZ() * 0.5
        );

        // 静默切换物品
        if (!silentSwapToItem(finalItem)) return;

        // 旋转并放置
        rotateAndAct(hitVec, finalSide, finalPos, new Runnable() {
            @Override
            public void run() {
                if (packetPlace.get()) {
                    // 数据包放置
                    BlockHitResult hitResult = new BlockHitResult(hitVec, finalSide, finalNeighbor, false);
                    if (mc.getNetworkHandler() != null) {
                        mc.getNetworkHandler().sendPacket(new PlayerInteractBlockC2SPacket(
                            Hand.MAIN_HAND,
                            hitResult,
                            0
                        ));
                        mc.player.swingHand(Hand.MAIN_HAND);
                    }
                } else {
                    // 普通放置
                    BlockUtils.place(finalPos, finalItem, false, 0, true, false);
                }
            }
        });
    }

    // 6. 破坏锚方法
    private void breakAnchor(BlockPos pos) {
        final BlockPos finalPos = pos;
        final Vec3d center = finalPos.toCenterPos();
        final float yaw = (float) Rotations.getYaw(center);
        final float pitch = (float) Rotations.getPitch(center);

        rotateAndAct(center, Direction.UP, finalPos, new Runnable() {
            @Override
            public void run() {
                mc.interactionManager.attackBlock(finalPos, Direction.UP);
                mc.player.swingHand(Hand.MAIN_HAND);
            }
        });
    }

    // ============== 辅助方法 ===============

    private Vec3d getPredictedPosition(PlayerEntity player) {
        if (!targetPredict.get() || predictTicks.get() <= 0) {
            return player.getPos();
        }

        double motionX = player.getX() - player.prevX;
        double motionZ = player.getZ() - player.prevZ;

        return new Vec3d(
            player.getX() + motionX * predictTicks.get(),
            player.getY(),
            player.getZ() + motionZ * predictTicks.get()
        );
    }

    private double calculateDamage(BlockPos anchorPos, PlayerEntity player) {
        return DamageUtils.anchorDamage(player, anchorPos.toCenterPos());
    }

    private boolean canSee(Vec3d from, Vec3d to) {
        if (terrainIgnore.get()) return true;

        HitResult result = mc.world.raycast(new RaycastContext(
            from, to,
            RaycastContext.ShapeType.COLLIDER,
            RaycastContext.FluidHandling.NONE,
            mc.player
        ));

        return result.getType() == HitResult.Type.MISS;
    }

    private boolean canPlaceAt(BlockPos pos) {
        if (mc.world.getBlockState(pos).getBlock() == Blocks.RESPAWN_ANCHOR) {
            return getPlaceSide(pos) != null;
        }

        if (!mc.world.getBlockState(pos).isAir()) {
            return false;
        }

        return getPlaceSide(pos) != null;
    }

    private Direction getPlaceSide(BlockPos pos) {
        double closestDistance = Double.MAX_VALUE;
        Direction closestSide = null;

        for (Direction direction : Direction.values()) {
            BlockPos neighbor = pos.offset(direction);
            BlockState neighborState = mc.world.getBlockState(neighbor);

            if (!neighborState.isAir() && neighborState.isSolidBlock(mc.world, neighbor)) {
                double distance = mc.player.getEyePos().distanceTo(neighbor.toCenterPos());
                if (distance < closestDistance) {
                    closestDistance = distance;
                    closestSide = direction;
                }
            }
        }

        return closestSide;
    }

    private boolean passDamageCheck(double targetDamage, double selfDamage, boolean isExisting) {
        if (selfDamage > maxSelfDamage.get()) return false;

        if (noSuicide.get() && selfDamage >= mc.player.getHealth() + mc.player.getAbsorptionAmount()) {
            return false;
        }

        if (smartCheck.get() && selfDamage > targetDamage) {
            return false;
        }

        if (isExisting) {
            return targetDamage >= breakMinDamage.get();
        } else {
            return targetDamage >= minDamage.get();
        }
    }

    private boolean canBreakSafely(BlockPos pos) {
        double selfDamage = calculateDamage(pos, mc.player);

        if (selfDamage > maxSelfDamage.get()) return false;

        if (noSuicide.get() && selfDamage >= mc.player.getHealth() + mc.player.getAbsorptionAmount()) {
            return false;
        }

        return true;
    }

    private FindItemResult getAnchor() {
        return inventorySwap.get() ?
            InvUtils.find(Items.RESPAWN_ANCHOR) :
            InvUtils.findInHotbar(Items.RESPAWN_ANCHOR);
    }

    private FindItemResult getGlowstone() {
        return inventorySwap.get() ?
            InvUtils.find(Items.GLOWSTONE) :
            InvUtils.findInHotbar(Items.GLOWSTONE);
    }

    private FindItemResult getSupportBlock() {
        FindItemResult obsidian = InvUtils.findInHotbar(Items.OBSIDIAN);
        FindItemResult endstone = InvUtils.findInHotbar(Items.END_STONE);
        return obsidian.found() ? obsidian : endstone;
    }

    private void breakCrystalsOnAnchor(BlockPos pos) {
        Box box = new Box(pos);
        for (Entity entity : mc.world.getEntities()) {
            if (entity instanceof EndCrystalEntity && box.intersects(entity.getBoundingBox())) {
                mc.player.networkHandler.sendPacket(
                    PlayerInteractEntityC2SPacket.attack(entity, mc.player.isSneaking()));
                mc.player.swingHand(Hand.MAIN_HAND);
                break;
            }
        }
    }

    private List<BlockPos> findNearbyAnchors() {
        List<BlockPos> anchors = new ArrayList<>();
        int radius = (int) Math.ceil(placeRange.get());

        if (mc.player == null) return anchors;

        BlockPos center = mc.player.getBlockPos();

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    BlockPos pos = center.add(dx, dy, dz);

                    if (pos.toCenterPos().distanceTo(mc.player.getPos()) > placeRange.get()) {
                        continue;
                    }

                    if (mc.world.getBlockState(pos).getBlock() == Blocks.RESPAWN_ANCHOR) {
                        anchors.add(pos);
                    }
                }
            }
        }

        return anchors;
    }
}
