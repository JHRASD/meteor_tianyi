package com.example.addon.modules;

import com.example.addon.Manager.RotationManager;
import com.example.addon.TianyiAddon;
import com.example.addon.events.impl.RotationEvent;
import com.example.addon.utils.combat.CombatUtil;
import com.example.addon.utils.math.Timer;
import com.example.addon.utils.player.EntityUtil;
import com.example.addon.utils.player.InventoryUtil;
import com.example.addon.utils.world.BlockUtil;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import java.util.*;

public class Surround extends Module {
    public static Surround INSTANCE;

    // ── 配置组 ──
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgExtra = settings.createGroup("额外");
    private final SettingGroup sgRotate = settings.createGroup("旋转");
    private final SettingGroup sgRender = settings.createGroup("渲染");

    // ── 通用设置 ──
    private final Setting<Integer> placeDelay = sgGeneral.add(new IntSetting.Builder()
        .name("放置延迟(ms)").defaultValue(50).min(0).sliderMax(500).build());
    private final Setting<Integer> blocksPerTick = sgGeneral.add(new IntSetting.Builder()
        .name("每轮放置数").defaultValue(4).min(1).sliderMax(8).build());
    private final Setting<Boolean> packetPlace = sgGeneral.add(new BoolSetting.Builder()
        .name("发包放置").defaultValue(true).build());
    private final Setting<Boolean> center = sgGeneral.add(new BoolSetting.Builder()
        .name("中心对齐").defaultValue(true).build());
    private final Setting<Boolean> inventorySwap = sgGeneral.add(new BoolSetting.Builder()
        .name("物品栏切换").defaultValue(true).build());
    private final Setting<Boolean> feetBlock = sgGeneral.add(new BoolSetting.Builder()
        .name("脚底方块").defaultValue(true).build());
    private final Setting<Boolean> extend = sgGeneral.add(new BoolSetting.Builder()
        .name("扩展角落").defaultValue(true).build());

    // ★ 新增：双层包围
    private final Setting<Boolean> doubleLayer = sgGeneral.add(new BoolSetting.Builder()
        .name("双层包围").defaultValue(false).build());

    // ── 额外设置 ──
    private final Setting<Boolean> antiBreak = sgExtra.add(new BoolSetting.Builder()
        .name("防止破坏").defaultValue(true).build());
    private final Setting<Boolean> nearEnemy = sgExtra.add(new BoolSetting.Builder()
        .name("靠近敌人放置").defaultValue(false).build());
    private final Setting<Double> enemyDistance = sgExtra.add(new DoubleSetting.Builder()
        .name("敌人距离").defaultValue(3.0).min(1.0).sliderMax(6.0).build());
    private final Setting<Boolean> inAir = sgExtra.add(new BoolSetting.Builder()
        .name("空中").defaultValue(true).build());
    private final Setting<Boolean> moveDisable = sgExtra.add(new BoolSetting.Builder()
        .name("移动关闭").defaultValue(true).build());
    private final Setting<Boolean> eatingPause = sgExtra.add(new BoolSetting.Builder()
        .name("进食暂停").defaultValue(true).build());

    // ── 旋转设置 ──
    private final Setting<Boolean> rotate = sgRotate.add(new BoolSetting.Builder()
        .name("旋转").defaultValue(true).build());
    private final Setting<Boolean> yawStep = sgRotate.add(new BoolSetting.Builder()
        .name("平滑旋转").defaultValue(true).build());
    private final Setting<Double> steps = sgRotate.add(new DoubleSetting.Builder()
        .name("步进步长").defaultValue(0.05).min(0.0).max(1.0).build());
    private final Setting<Double> priority = sgRotate.add(new DoubleSetting.Builder()
        .name("优先级").defaultValue(10).min(0).max(100).build());

    // ── 渲染设置 ──
    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("渲染").defaultValue(true).build());
    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("侧面颜色").defaultValue(new SettingColor(255, 255, 255, 50)).build());
    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("边框颜色").defaultValue(new SettingColor(255, 255, 255, 255)).build());
    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("形状模式").defaultValue(ShapeMode.Lines).build());

    // ── 状态变量 ──
    private final Timer placeTimer = new Timer();
    private final Timer nearTimer = new Timer();
    private final Timer doneTimer = new Timer();
    private Vec3d rotationTarget;
    private double startX, startY, startZ;
    private int placedThisTick;
    private boolean allPlaced;
    private int obsidianSlot = -1;

    // ── 包围层配置 ──
    private static final Direction[] HORIZONTAL_DIRS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    public Surround() {
        super(TianyiAddon.CATEGORY, "自动包围", "自动在脚下放置黑曜石包围");
        INSTANCE = this;
    }

    @Override
    public void onActivate() {
        if (mc.player == null) return;

        startX = mc.player.getX();
        startY = mc.player.getY();
        startZ = mc.player.getZ();

        placeTimer.reset();
        nearTimer.reset();
        doneTimer.reset();

        allPlaced = false;
        placedThisTick = 0;
        rotationTarget = null;
        obsidianSlot = -1;
    }

    @Override
    public void onDeactivate() {
        rotationTarget = null;
    }

    // ── 主循环 ──
    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        // 前置检查
        if (!canRun()) return;

        // 中心对齐
        if (center.get()) {
            doCenter();
        }

        // 敌人距离检查
        if (!enemyNearby()) return;

        // 放置延迟
        if (!placeTimer.passedMs(placeDelay.get())) return;

        // 获取黑曜石
        obsidianSlot = findObsidian();
        if (obsidianSlot == -1) return;

        // 收集目标
        rotationTarget = null;
        placedThisTick = 0;

        List<BlockPos> targets = collectTargets();

        if (targets.isEmpty()) {
            if (!allPlaced) {
                allPlaced = true;
                doneTimer.reset();
            }
        } else {
            allPlaced = false;

            // ★ 双层包围时，优先放置底层（Y 小的）
            targets.sort(Comparator.comparingInt(BlockPos::getY)
                .thenComparingDouble(pos -> mc.player.getPos().squaredDistanceTo(Vec3d.ofCenter(pos))));

            for (BlockPos pos : targets) {
                if (placedThisTick >= blocksPerTick.get()) break;
                placeBlock(pos);
            }
        }

        placeTimer.reset();
    }

    // ── 前置检查 ──
    private boolean canRun() {
        // 进食暂停
        if (eatingPause.get() && mc.player.isUsingItem()) return false;

        // 空中检查
        if (!inAir.get() && !mc.player.isOnGround()) return false;

        // 移动距离检查
        if (moveDisable.get()) {
            double dist = MathHelper.sqrt((float) mc.player.squaredDistanceTo(startX, startY, startZ));
            if (dist > 1.5) {
                toggle();
                return false;
            }
        }

        return true;
    }

    // ── 中心对齐 ──
    private void doCenter() {
        if (!mc.player.isOnGround()) return;

        BlockPos center = EntityUtil.getPlayerPos(true);
        double dx = mc.player.getX() - center.getX() - 0.5;
        double dz = mc.player.getZ() - center.getZ() - 0.5;

        if (Math.abs(dx) > 0.15 || Math.abs(dz) > 0.15) {
            double angle = Math.atan2(
                center.getZ() + 0.5 - mc.player.getZ(),
                center.getX() + 0.5 - mc.player.getX()
            );
            mc.player.setVelocity(
                Math.cos(angle) * 0.15,
                mc.player.getVelocity().y,
                Math.sin(angle) * 0.15
            );
        }
    }

    // ── 敌人距离检查 ──
    private boolean enemyNearby() {
        if (!nearEnemy.get()) return true;

        if (!nearTimer.passedMs(1000)) return true;

        for (PlayerEntity p : mc.world.getPlayers()) {
            if (p == mc.player) continue;
            if (mc.player.distanceTo(p) <= enemyDistance.get()) {
                nearTimer.reset();
                return true;
            }
        }

        return false;
    }

    // ── 收集目标方块 ──
    private List<BlockPos> collectTargets() {
        Set<BlockPos> targets = new LinkedHashSet<>();
        BlockPos feetPos = EntityUtil.getPlayerPos(false);

        // 脚底方块
        if (feetBlock.get()) {
            addIfReplaceable(targets, feetPos);
        }

        if (doubleLayer.get()) {
            // ★ 双层模式：底层（脚底和脚底-1）、中层（脚底+1）、上层（脚底+2）
            addSurroundLayer(targets, feetPos);           // 脚底层（身体）
            addSurroundLayer(targets, feetPos.up());      // 头部层
            addSurroundLayer(targets, feetPos.down());    // 脚底下一层（底层）
            addSurroundLayer(targets, feetPos.up(2));     // 头顶上一层
        } else {
            // ★ 单层模式：根据 extend 决定层数
            if (extend.get()) {
                // 扩展模式：脚底-1、脚底、脚底+1（三层包围，更安全）
                addSurroundLayer(targets, feetPos.down());
                addSurroundLayer(targets, feetPos);
                addSurroundLayer(targets, feetPos.up());
            } else {
                // 标准模式：仅脚底一层
                addSurroundLayer(targets, feetPos);
            }
        }

        return new ArrayList<>(targets);
    }

    // ── 添加包围层 ──
    private void addSurroundLayer(Set<BlockPos> targets, BlockPos center) {
        for (Direction dir : HORIZONTAL_DIRS) {
            BlockPos pos = center.offset(dir);
            addPosition(targets, pos);

            // 扩展角落
            if (extend.get() || doubleLayer.get()) {
                for (Direction corner : HORIZONTAL_DIRS) {
                    if (corner == dir) continue;
                    addPosition(targets, pos.offset(corner));
                }
            }
        }
    }

    // ── 添加单个位置 ──
    private void addPosition(Set<BlockPos> targets, BlockPos pos) {
        // 检查是否与玩家碰撞
        if (mc.player.getBoundingBox().intersects(new Box(pos))) return;

        // 已经是黑曜石就跳过
        BlockState state = mc.world.getBlockState(pos);
        if (state.getBlock() == Blocks.OBSIDIAN) return;

        // 可替换方块直接添加
        if (state.isReplaceable() && BlockUtil.getPlaceSide(pos) != null) {
            targets.add(pos);
            return;
        }

        // 不可直接放置，尝试找辅助方块
        BlockPos helper = findAdjacentPlaceable(pos);
        if (helper != null) {
            targets.add(helper);
        }
    }

    // ── 添加可替换检查 ──
    private void addIfReplaceable(Set<BlockPos> targets, BlockPos pos) {
        BlockState state = mc.world.getBlockState(pos);
        if (state.getBlock() != Blocks.OBSIDIAN && state.isReplaceable()) {
            targets.add(pos);
        }
    }

    // ── 找相邻可放置位置 ──
    private BlockPos findAdjacentPlaceable(BlockPos pos) {
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.offset(dir);
            if (!BlockUtil.isStrictDirection(neighbor, dir.getOpposite())) continue;
            if (mc.world.getBlockState(neighbor).isReplaceable() && BlockUtil.getPlaceSide(neighbor) != null) {
                return neighbor;
            }
        }
        return null;
    }

    // ── 放置方块 ──
    private void placeBlock(BlockPos pos) {
        if (placedThisTick >= blocksPerTick.get()) return;
        if (mc.world.getBlockState(pos).getBlock() == Blocks.OBSIDIAN) return;
        if (BlockUtil.hasEntity(pos, false)) return;

        Direction side = BlockUtil.getPlaceSide(pos);
        if (side == null) return;

        BlockPos support = pos.offset(side);
        Direction clickSide = side.getOpposite();

        // 检查辅助方块是否可放置
        if (pos.equals(support)) return;

        // 防止破坏检查
        if (antiBreak.get() && BlockUtil.hasCrystal(pos)) {
            CombatUtil.attackCrystal(pos, rotate.get(), eatingPause.get());
            return;
        }

        // 计算点击位置
        Vec3d hitVec = Vec3d.ofCenter(support).add(
            clickSide.getVector().getX() * 0.5,
            clickSide.getVector().getY() * 0.5,
            clickSide.getVector().getZ() * 0.5
        );

        // 旋转处理
        if (rotate.get()) {
            if (yawStep.get()) {
                RotationEvent rotEvent = RotationEvent.get();
                rotEvent.setTarget(hitVec, steps.get().floatValue(), priority.get().floatValue());
                RotationManager.postEvent(rotEvent);
            } else {
                RotationManager.INSTANCE.lookAt(hitVec);
            }
        }

        // 切换物品
        int oldSlot = mc.player.getInventory().selectedSlot;
        doSwap(obsidianSlot);

        // 放置方块
        BlockUtil.clickBlock(support, clickSide, Hand.MAIN_HAND, false, packetPlace.get());

        // 恢复物品
        if (inventorySwap.get()) {
            doSwap(obsidianSlot);
            EntityUtil.syncInventory();
        } else {
            InventoryUtil.switchToSlot(oldSlot);
        }

        placedThisTick++;

        if (rotate.get() && !yawStep.get()) {
            RotationManager.INSTANCE.snapBack();
        }
    }

    // ── 物品切换 ──
    private void doSwap(int slot) {
        if (inventorySwap.get()) {
            InventoryUtil.inventorySwap(slot, mc.player.getInventory().selectedSlot);
        } else {
            InventoryUtil.switchToSlot(slot);
        }
    }

    // ── 找黑曜石 ──
    private int findObsidian() {
        if (inventorySwap.get()) {
            return InventoryUtil.findItemInventorySlot(Items.OBSIDIAN);
        }
        return InventoryUtil.findItem(Items.OBSIDIAN);
    }

    // ── 渲染 ──
    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!render.get()) return;
        if (allPlaced && doneTimer.passedMs(2000)) return;

        List<BlockPos> targets = collectTargets();
        if (targets.isEmpty() && allPlaced) return;

        for (BlockPos pos : targets) {
            Box box = new Box(pos);
            event.renderer.box(box, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
        }
    }

    // ── 状态显示 ──
    @Override
    public String getInfoString() {
        if (allPlaced) return "完成";
        if (placedThisTick > 0) return "放置 " + placedThisTick;
        return null;
    }
}
