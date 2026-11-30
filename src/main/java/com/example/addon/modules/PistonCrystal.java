package com.example.addon.modules;

import com.example.addon.Manager.RotationManager;
import com.example.addon.TianyiAddon;
import com.example.addon.utils.combat.CombatUtil;
import com.example.addon.utils.math.DamageUtils;
import com.example.addon.utils.math.Timer;
import com.example.addon.utils.player.EntityUtil;
import com.example.addon.utils.player.InventoryUtil;
import com.example.addon.utils.player.MovementUtil;
import com.example.addon.utils.world.BlockUtil;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.entity.EntityUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;

import java.util.ArrayList;
import java.util.List;

public class PistonCrystal extends Module {
    public static PistonCrystal INSTANCE;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("渲染");

    // ---- 通用 ----
    private final Setting<Double> targetRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("目标范围").defaultValue(6.0).min(1).max(8).build());
    private final Setting<Double> placeRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("放置范围").defaultValue(4.5).min(1).max(6).build());
    private final Setting<Integer> actionDelay = sgGeneral.add(new IntSetting.Builder()
        .name("动作延迟(ms)").defaultValue(50).min(0).max(500).build());
    private final Setting<Integer> breakDelay = sgGeneral.add(new IntSetting.Builder()
        .name("破坏延迟(ms)").defaultValue(300).min(0).max(500).build());
    private final Setting<Double> minDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("最小伤害").defaultValue(4.0).min(0).max(36).build());
    private final Setting<Double> maxSelfDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("最大自伤").defaultValue(12.0).min(0).max(36).build());
    private final Setting<Boolean> noSuicide = sgGeneral.add(new BoolSetting.Builder()
        .name("防自杀").defaultValue(true).build());
    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("旋转").defaultValue(true).build());
    private final Setting<Boolean> inventorySwap = sgGeneral.add(new BoolSetting.Builder()
        .name("物品栏切换").defaultValue(true).build());
    private final Setting<Boolean> fire = sgGeneral.add(new BoolSetting.Builder()
        .name("火焰").defaultValue(true).build());
    private final Setting<Boolean> onlyGround = sgGeneral.add(new BoolSetting.Builder()
        .name("仅地面").defaultValue(true).build());
    private final Setting<Boolean> onlyStatic = sgGeneral.add(new BoolSetting.Builder()
        .name("移动时暂停").defaultValue(true).build());
    private final Setting<Boolean> eatingPause = sgGeneral.add(new BoolSetting.Builder()
        .name("进食暂停").defaultValue(true).build());
    private final Setting<Boolean> yawDeceive = sgGeneral.add(new BoolSetting.Builder()
        .name("偏航欺骗").defaultValue(true).build());

    // ---- 渲染 ----
    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("渲染").defaultValue(true).build());
    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("形状模式").defaultValue(ShapeMode.Both).build());
    private final Setting<SettingColor> crystalColor = sgRender.add(new ColorSetting.Builder()
        .name("水晶颜色").defaultValue(new SettingColor(255, 0, 0, 80)).build());
    private final Setting<SettingColor> pistonColor = sgRender.add(new ColorSetting.Builder()
        .name("活塞颜色").defaultValue(new SettingColor(255, 255, 255, 80)).build());
    private final Setting<SettingColor> redstoneColor = sgRender.add(new ColorSetting.Builder()
        .name("红石颜色").defaultValue(new SettingColor(255, 100, 0, 80)).build());

    // 内部计时器
    private final Timer timer = new Timer();
    private final Timer crystalTimer = new Timer();
    private final Timer breakTimer = new Timer();

    private PlayerEntity target;
    private BlockPos pistonPos, crystalPos, redstonePos;
    private Direction facing;
    private int stage;

    public PistonCrystal() {
        super(TianyiAddon.CATEGORY, "PistonCrystal", "活塞水晶");
        INSTANCE = this;
    }

    @Override public void onDeactivate() {
        pistonPos = null;
        crystalPos = null;
        redstonePos = null;
        target = null;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        target = CombatUtil.getClosestEnemy(targetRange.get());
        if (target == null) return;

        if (eatingPause.get() && mc.player.isUsingItem()) return;
        if (onlyStatic.get() && MovementUtil.isMoving()) return;
        if (onlyGround.get() && !mc.player.isOnGround()) return;

        int pistonSlot = findPistonSlot();
        int crystalSlot = findCrystalSlot();
        int redstoneSlot = findRedstoneSlot();
        if (pistonSlot == -1 || crystalSlot == -1 || redstoneSlot == -1) return;

        BlockPos targetPos = EntityUtil.getEntityPos(target, true);

        // 自动破坏敌人附近的水晶
        if (breakTimer.passedMs(breakDelay.get())) {
            for (BlockPos pos : new BlockPos[]{targetPos.up(), targetPos.up(2)}) {
                for (Entity e : BlockUtil.getEntities(new Box(pos))) {
                    if (e instanceof EndCrystalEntity &&
                        DamageUtils.calculateDamage(e.getPos().add(0, 1, 0), target) >= minDamage.get()) {
                        CombatUtil.attackCrystal(pos, rotate.get(), false);
                        breakTimer.reset();
                        break;
                    }
                }
            }
        }

        // 每 500ms 更新布局
        if (crystalTimer.passedMs(500)) {
            crystalTimer.reset();
            stage = 0;
            searchLayout(targetPos.up(2));
            if (pistonPos == null) searchLayout(targetPos.up());
        }

        if (!timer.passedMs(actionDelay.get())) return;
        if (pistonPos != null && crystalPos != null && redstonePos != null && facing != null) {
            timer.reset();
            executeLayout();
        }
    }

    private void searchLayout(BlockPos crystalBase) {
        for (Direction face : Direction.Type.HORIZONTAL) {
            if (!yawDeceive.get() && face != mc.player.getHorizontalFacing()) continue;
            BlockPos tempCrystal = crystalBase.offset(face);
            if (!BlockUtil.canPlaceCrystal(tempCrystal) && !hasCrystalAt(tempCrystal)) continue;
            if (mc.player.getEyePos().distanceTo(tempCrystal.toCenterPos()) > placeRange.get()) continue;

            Vec3d crystalVec = new Vec3d(tempCrystal.getX() + 0.5, tempCrystal.getY(), tempCrystal.getZ() + 0.5);
            float selfDmg = DamageUtils.calculateDamage(crystalVec, mc.player);
            float targetDmg = DamageUtils.calculateDamage(crystalVec, target);
            if (targetDmg < minDamage.get() || selfDmg > maxSelfDamage.get()) continue;
            if (noSuicide.get() && selfDmg >= EntityUtils.getTotalHealth(mc.player)) continue;

            for (Direction pistonDir : Direction.Type.HORIZONTAL) {
                if (pistonDir == face.getOpposite()) continue;
                BlockPos tempPiston = tempCrystal.offset(face).offset(pistonDir);
                if (!canPlacePiston(tempPiston)) continue;
                if (mc.player.getEyePos().distanceTo(tempPiston.toCenterPos()) > placeRange.get()) continue;

                // 寻找红石位置
                BlockPos tempRedstone = findRedstonePos(tempPiston, face, tempCrystal);
                if (tempRedstone == null) continue;

                pistonPos = tempPiston;
                crystalPos = tempCrystal;
                redstonePos = tempRedstone;
                facing = face;
                return;
            }
        }
    }

    private boolean canPlacePiston(BlockPos pos) {
        // 既可以替换空气，也可以是已经存在的、正确朝向的活塞
        if (BlockUtil.canPlace(pos)) return true;
        if (BlockUtil.getBlock(pos) instanceof PistonBlock) {
            // 检查朝向是否正确（对面为空气或火焰）
            return mc.world.isAir(pos.offset(facing.getOpposite()))
                || BlockUtil.getBlock(pos.offset(facing.getOpposite())) == Blocks.FIRE;
        }
        return false;
    }

    private boolean hasCrystalAt(BlockPos pos) {
        for (Entity e : BlockUtil.getEntities(new Box(pos))) {
            if (e instanceof EndCrystalEntity) return true;
        }
        return false;
    }

    private BlockPos findRedstonePos(BlockPos pistonPos, Direction facing, BlockPos crystalPos) {
        // 先检查已有红石块
        for (Direction dir : Direction.values()) {
            if (dir == facing.getOpposite()) continue;
            BlockPos potential = pistonPos.offset(dir);
            if (potential.equals(crystalPos)) continue;
            if (BlockUtil.getBlock(potential) instanceof RedstoneBlock) return potential;
        }
        // 再寻找可放置红石的位置
        for (Direction dir : Direction.values()) {
            if (dir == facing.getOpposite()) continue;
            BlockPos potential = pistonPos.offset(dir);
            if (potential.equals(crystalPos)) continue;
            if (BlockUtil.canPlace(potential) && mc.player.getEyePos().distanceTo(potential.toCenterPos()) <= placeRange.get())
                return potential;
        }
        return null;
    }

    private void executeLayout() {
        int oldSlot = mc.player.getInventory().selectedSlot;
        stage++;
        if (stage > 4) stage = 1;

        if (stage == 1 && !(BlockUtil.getBlock(pistonPos) instanceof PistonBlock)) {
            // 放置活塞
            if (BlockUtil.canPlace(pistonPos)) {
                Direction side = BlockUtil.getPlaceSide(pistonPos);
                if (side != null) {
                    // 如果需要偏航欺骗，旋转到活塞朝向
                    if (yawDeceive.get() && rotate.get()) {
                        pistonFacing(facing);
                    }
                    doSwap(findPistonSlot());
                    BlockUtil.placeBlock(pistonPos, rotate.get());
                    if (inventorySwap.get()) doSwap(findPistonSlot());
                    else doSwap(oldSlot);
                }
            }
        } else if (stage == 2 && !(BlockUtil.getBlock(redstonePos) instanceof RedstoneBlock)) {
            // 放置红石块
            if (BlockUtil.canPlace(redstonePos)) {
                Direction side = BlockUtil.getPlaceSide(redstonePos);
                if (side != null) {
                    doSwap(findRedstoneSlot());
                    BlockUtil.placeBlock(redstonePos, false);
                    if (inventorySwap.get()) doSwap(findRedstoneSlot());
                    else doSwap(oldSlot);
                }
            } else {
                // 如果红石位置被占用，在活塞周围寻找可用的邻接方块放置红石
                Direction bestNeighbor = findBestNeighbor(pistonPos, facing);
                if (bestNeighbor != null && !pistonPos.offset(bestNeighbor).equals(crystalPos)) {
                    if (BlockUtil.canPlace(pistonPos.offset(bestNeighbor))) {
                        doSwap(findRedstoneSlot());
                        BlockUtil.placeBlock(pistonPos.offset(bestNeighbor), false);
                        if (inventorySwap.get()) doSwap(findRedstoneSlot());
                        else doSwap(oldSlot);
                    }
                }
            }
        } else if (stage == 3 && !hasCrystalAt(crystalPos)) {
            // 放置水晶
            if (BlockUtil.canPlaceCrystal(crystalPos)) {
                BlockPos obsidianPos = crystalPos.down();
                Direction clickSide = BlockUtil.getClickSide(obsidianPos);
                if (clickSide != null) {
                    doSwap(findCrystalSlot());
                    BlockUtil.clickBlock(obsidianPos, clickSide, Hand.MAIN_HAND, rotate.get(), true);
                    if (inventorySwap.get()) doSwap(findCrystalSlot());
                    else doSwap(oldSlot);
                }
            }
        } else if (stage == 4 && fire.get()) {
            // 点火
            if (crystalPos != null) {
                BlockPos firePos = crystalPos.offset(facing);
                if (BlockUtil.canReplace(firePos) && BlockUtil.canClick(firePos.down())) {
                    int flintSlot = inventorySwap.get() ? InventoryUtil.findItemInventorySlot(Items.FLINT_AND_STEEL) : InventoryUtil.findItem(Items.FLINT_AND_STEEL);
                    if (flintSlot != -1) {
                        doSwap(flintSlot);
                        BlockUtil.clickBlock(firePos.down(), Direction.UP, Hand.MAIN_HAND, rotate.get(), true);
                        if (inventorySwap.get()) doSwap(flintSlot);
                        else doSwap(oldSlot);
                    }
                }
            }
        }
    }

    // 寻找最佳邻接方块放置红石（优先选择距离玩家近且不是活塞对面方向的）
    private Direction findBestNeighbor(BlockPos pos, Direction facing) {
        Direction best = null;
        double bestDist = Double.MAX_VALUE;
        for (Direction dir : Direction.values()) {
            if (dir == Direction.DOWN || dir == facing.getOpposite()) continue;
            BlockPos neighbor = pos.offset(dir);
            if (BlockUtil.canReplace(neighbor) && BlockUtil.canPlace(neighbor)) {
                double dist = mc.player.getEyePos().squaredDistanceTo(neighbor.toCenterPos());
                if (dist < bestDist) {
                    bestDist = dist;
                    best = dir;
                }
            }
        }
        return best;
    }

    private void pistonFacing(Direction dir) {
        if (dir == Direction.EAST) RotationManager.INSTANCE.snapAt(-90.0f, 5.0f);
        else if (dir == Direction.WEST) RotationManager.INSTANCE.snapAt(90.0f, 5.0f);
        else if (dir == Direction.NORTH) RotationManager.INSTANCE.snapAt(180.0f, 5.0f);
        else if (dir == Direction.SOUTH) RotationManager.INSTANCE.snapAt(0.0f, 5.0f);
    }

    private int findPistonSlot() {
        return findClass(PistonBlock.class);
    }

    private int findCrystalSlot() {
        return inventorySwap.get() ? InventoryUtil.findItemInventorySlot(Items.END_CRYSTAL) : InventoryUtil.findItem(Items.END_CRYSTAL);
    }

    private int findRedstoneSlot() {
        return inventorySwap.get() ? InventoryUtil.findItemInventorySlot(Items.REDSTONE_BLOCK) : InventoryUtil.findItem(Items.REDSTONE_BLOCK);
    }

    private int findClass(Class<?> clazz) {
        if (inventorySwap.get()) {
            for (int i = 0; i < 36; i++) {
                if (clazz.isInstance(mc.player.getInventory().getStack(i).getItem())) return i;
            }
        } else {
            for (int i = 0; i < 9; i++) {
                if (clazz.isInstance(mc.player.getInventory().getStack(i).getItem())) return i;
            }
        }
        return -1;
    }

    private void doSwap(int slot) {
        if (inventorySwap.get()) {
            InventoryUtil.inventorySwap(slot, mc.player.getInventory().selectedSlot);
        } else {
            InventoryUtil.switchToSlot(slot);
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get()) return;
        if (crystalPos != null) event.renderer.box(crystalPos, crystalColor.get(), crystalColor.get(), shapeMode.get(), 0);
        if (pistonPos != null) event.renderer.box(pistonPos, pistonColor.get(), pistonColor.get(), shapeMode.get(), 0);
        if (redstonePos != null) event.renderer.box(redstonePos, redstoneColor.get(), redstoneColor.get(), shapeMode.get(), 0);
    }

    @Override public String getInfoString() {
        return target != null ? target.getName().getString() : null;
    }
}
