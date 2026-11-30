package com.example.addon.modules;

import com.example.addon.Manager.RotationManager;
import com.example.addon.TianyiAddon;
import com.example.addon.utils.math.Timer;
import com.example.addon.utils.player.InventoryUtil;
import com.example.addon.utils.world.BlockUtil;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class PearlClip extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("检测范围").defaultValue(3.0).min(1.0).max(6.0).build());
    private final Setting<Integer> pearlTimeout = sgGeneral.add(new IntSetting.Builder()
        .name("投掷后等待(ms)").defaultValue(2000).min(500).max(5000).build());
    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("旋转").defaultValue(true).build());
    private final Setting<Boolean> inventorySwap = sgGeneral.add(new BoolSetting.Builder()
        .name("背包切换").defaultValue(true).build());
    private final Setting<Boolean> autoDisable = sgGeneral.add(new BoolSetting.Builder()
        .name("成功后关闭").defaultValue(true).build());
    private final Setting<Boolean> autoMove = sgGeneral.add(new BoolSetting.Builder()
        .name("自动移动").defaultValue(false).build());
    private final Setting<Double> moveSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("移动速度").defaultValue(0.15).min(0.05).max(0.3).visible(autoMove::get).build());

    private final Timer timer = new Timer();
    private final Timer cooldownTimer = new Timer();
    private boolean hasThrown = false;
    private BlockPos targetBlock = null;
    private Vec3d throwDirection = null;
    private int previousSlot = -1;

    public PearlClip() {
        super(TianyiAddon.CATEGORY, "珍珠卡墙", "自动寻找角落并投掷珍珠卡入方块");
    }

    @Override
    public void onActivate() {
        timer.reset();
        cooldownTimer.reset();
        hasThrown = false;
        targetBlock = null;
        throwDirection = null;
        previousSlot = -1;
    }

    @Override
    public void onDeactivate() {
        hasThrown = false;
        targetBlock = null;
        throwDirection = null;
        if (previousSlot != -1 && mc.player != null) {
            InventoryUtil.switchToSlot(previousSlot);
            previousSlot = -1;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        if (hasThrown) {
            if (cooldownTimer.passedMs(pearlTimeout.get())) {
                hasThrown = false;
                targetBlock = null;
                throwDirection = null;
            }
            return;
        }

        if (!timer.passedMs(500)) return;
        timer.reset();

        ClipTarget target = findTarget();
        if (target == null) {
            if (autoDisable.get()) toggle();
            return;
        }

        // 移动到目标站立位置
        if (!isPlayerAtPosition(target.standPos)) {
            if (autoMove.get()) {
                moveTo(target.standPos);
            }
            return;
        }

        // 停止所有移动
        mc.options.forwardKey.setPressed(false);
        mc.options.backKey.setPressed(false);
        mc.options.leftKey.setPressed(false);
        mc.options.rightKey.setPressed(false);

        int pearlSlot = getPearlSlot();
        if (pearlSlot == -1) {
            error("没有末影珍珠");
            if (autoDisable.get()) toggle();
            return;
        }

        previousSlot = mc.player.getInventory().selectedSlot;

        // 切换到珍珠
        if (inventorySwap.get()) {
            if (pearlSlot >= 9) {
                InventoryUtil.inventorySwap(pearlSlot, previousSlot);
            } else {
                InventoryUtil.switchToSlot(pearlSlot);
            }
        } else {
            InventoryUtil.switchToSlot(pearlSlot);
        }

        // 瞄准投掷方向
        if (rotate.get()) {
            // 目标点 = 玩家眼睛位置 + 投掷方向向量
            Vec3d aimPoint = mc.player.getEyePos().add(target.throwVec);
            RotationManager.INSTANCE.lookAt(aimPoint);
        }

        // 投掷珍珠
        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
        mc.player.swingHand(Hand.MAIN_HAND);

        info("投掷珍珠 - 目标卡入: %s, 方向: (%.2f, %.2f, %.2f)",
            target.clipPos, target.throwVec.x, target.throwVec.y, target.throwVec.z);

        hasThrown = true;
        targetBlock = target.clipPos;
        throwDirection = target.throwVec;
        cooldownTimer.reset();

        // 还原视角
        if (rotate.get()) {
            RotationManager.INSTANCE.snapBack();
        }
        // 还原槽位
        if (previousSlot != -1) {
            if (inventorySwap.get() && pearlSlot >= 9) {
                InventoryUtil.inventorySwap(pearlSlot, previousSlot);
            } else {
                InventoryUtil.switchToSlot(previousSlot);
            }
            previousSlot = -1;
        }
    }

    /**
     * 寻找最佳卡墙位置（角落或单面墙）
     */
    private ClipTarget findTarget() {
        if (mc.player == null || mc.world == null) return null;

        BlockPos playerPos = mc.player.getBlockPos();
        List<ClipTarget> candidates = new ArrayList<>();
        int r = (int) Math.ceil(range.get());

        for (int y = -1; y <= 1; y++) {
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    BlockPos clipPos = playerPos.add(x, y, z);
                    if (!mc.world.isAir(clipPos) && !BlockUtil.canReplace(clipPos)) continue;
                    if (!isSolid(clipPos.down())) continue;

                    // 尝试找到两个相邻的固体方块（角落）
                    ClipTarget corner = checkCorner(clipPos);
                    if (corner != null) {
                        candidates.add(corner);
                    }
                    // 尝试单面墙
                    ClipTarget wall = checkSingleWall(clipPos);
                    if (wall != null) {
                        candidates.add(wall);
                    }
                }
            }
        }

        if (candidates.isEmpty()) return null;

        return candidates.stream()
            .min(Comparator.comparingDouble(t -> mc.player.getEyePos().squaredDistanceTo(t.clipPos.toCenterPos())))
            .orElse(null);
    }

    /**
     * 角落检测：clipPos 被两个垂直方向的固体方块夹住
     * 玩家应站在 clipPos 的对角线方向投掷
     */
    private ClipTarget checkCorner(BlockPos clipPos) {
        Direction solid1 = null, solid2 = null;
        for (Direction d1 : Direction.Type.HORIZONTAL) {
            for (Direction d2 : Direction.Type.HORIZONTAL) {
                if (d1 == d2 || d1.getOpposite() == d2) continue;
                if (isSolid(clipPos.offset(d1)) && isSolid(clipPos.offset(d2))) {
                    solid1 = d1;
                    solid2 = d2;
                    break;
                }
            }
            if (solid1 != null) break;
        }
        if (solid1 == null) return null;

        // 投掷方向：从玩家站立位置指向 clipPos 中心（朝角落内部）
        // 玩家站立位置 = clipPos.offset(solid1.getOpposite()).offset(solid2.getOpposite())（角平分线反向）
        BlockPos standPos = clipPos.offset(solid1.getOpposite()).offset(solid2.getOpposite());
        if (!mc.world.isAir(standPos) || !isSolid(standPos.down())) return null;

        // 投掷向量：从眼睛位置指向 clipPos 中心偏上一点（以击中方块表面）
        Vec3d eye = Vec3d.ofCenter(standPos).add(0, mc.player.getStandingEyeHeight(), 0);
        Vec3d target = Vec3d.ofCenter(clipPos).add(
            (solid1.getOffsetX() + solid2.getOffsetX()) * 0.3,
            0.4,
            (solid1.getOffsetZ() + solid2.getOffsetZ()) * 0.3);
        Vec3d throwVec = target.subtract(eye).normalize();
        return new ClipTarget(clipPos, standPos, throwVec);
    }

    /**
     * 单面墙检测：clipPos 相邻有一个固体方块，对面是空气（玩家站立）
     */
    private ClipTarget checkSingleWall(BlockPos clipPos) {
        for (Direction dir : Direction.Type.HORIZONTAL) {
            if (!isSolid(clipPos.offset(dir))) continue;
            BlockPos standPos = clipPos.offset(dir.getOpposite());
            if (!mc.world.isAir(standPos) || !isSolid(standPos.down())) continue;

            Vec3d eye = Vec3d.ofCenter(standPos).add(0, mc.player.getStandingEyeHeight(), 0);
            Vec3d target = Vec3d.ofCenter(clipPos).add(dir.getOffsetX() * 0.3, 0.4, dir.getOffsetZ() * 0.3);
            Vec3d throwVec = target.subtract(eye).normalize();
            return new ClipTarget(clipPos, standPos, throwVec);
        }
        return null;
    }

    private boolean isPlayerAtPosition(BlockPos pos) {
        return mc.player.getBlockPos().equals(pos);
    }

    // 简单的自动移动：持续朝目标位置前进
    private void moveTo(BlockPos target) {
        Vec3d targetVec = Vec3d.ofCenter(target).add(0, -0.5, 0); // 脚部位置
        Vec3d delta = targetVec.subtract(mc.player.getPos());
        if (delta.length() < 0.3) return;

        // 转向目标
        float[] angles = RotationManager.getRotation(targetVec);
        mc.player.setYaw(angles[0]);
        mc.player.setPitch(0);

        // 按下前进键
        mc.options.forwardKey.setPressed(true);
        mc.options.backKey.setPressed(false);
        mc.options.leftKey.setPressed(false);
        mc.options.rightKey.setPressed(false);

        // 如果需要跳跃
        if (delta.y > 0.6 && mc.player.isOnGround()) {
            mc.player.jump();
        }
    }

    private boolean isSolid(BlockPos pos) {
        return BlockUtil.getBlock(pos).getBlastResistance() >= 600 || BlockUtil.getBlock(pos).getHardness() > 0;
    }

    private int getPearlSlot() {
        if (inventorySwap.get()) {
            return InventoryUtil.findItemInventorySlot(Items.ENDER_PEARL);
        } else {
            return InventoryUtil.findItem(Items.ENDER_PEARL);
        }
    }

    private static class ClipTarget {
        BlockPos clipPos;   // 卡入目标方块
        BlockPos standPos;  // 玩家站立位置
        Vec3d throwVec;     // 投掷方向（单位向量）

        ClipTarget(BlockPos clip, BlockPos stand, Vec3d vec) {
            this.clipPos = clip;
            this.standPos = stand;
            this.throwVec = vec;
        }
    }
}
