package com.example.addon.modules;

import com.example.addon.Manager.RotationManager;
import com.example.addon.TianyiAddon;
import com.example.addon.utils.combat.CombatUtil;
import com.example.addon.utils.math.ExplosionUtil;
import com.example.addon.utils.math.Timer;
import com.example.addon.utils.player.EntityUtil;
import com.example.addon.utils.player.InventoryUtil;
import com.example.addon.utils.world.BlockUtil;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.*;

public class AutoCevBreaker extends Module {
    public static AutoCevBreaker INSTANCE;

    private final SettingGroup sgGeneral = settings.createGroup("通用");
    private final SettingGroup sgTarget = settings.createGroup("目标");

    private final Setting<Double> targetRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("目标范围").defaultValue(5.0).min(1.0).max(8.0).build());
    private final Setting<Double> breakRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("破坏范围").defaultValue(5.0).min(1.0).max(8.0).build());
    private final Setting<Integer> actionDelay = sgGeneral.add(new IntSetting.Builder()
        .name("操作延迟(ms)").defaultValue(100).min(0).max(500).build());
    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("旋转").defaultValue(true).build());
    private final Setting<Boolean> onlyGround = sgGeneral.add(new BoolSetting.Builder()
        .name("仅地面").defaultValue(false).build());
    private final Setting<Boolean> inventorySwap = sgGeneral.add(new BoolSetting.Builder()
        .name("物品栏切换").defaultValue(true).build());
    private final Setting<Boolean> topPlace = sgTarget.add(new BoolSetting.Builder()
        .name("顶部破坏").defaultValue(true).build());
    private final Setting<Boolean> bevelPlace = sgTarget.add(new BoolSetting.Builder()
        .name("斜面破坏").defaultValue(true).build());
    private final Setting<Double> minDamage = sgTarget.add(new DoubleSetting.Builder()
        .name("最小伤害").defaultValue(6.0).min(0.0).max(36.0).build());
    private final Setting<Double> maxSelfDamage = sgTarget.add(new DoubleSetting.Builder()
        .name("最大自伤").defaultValue(18.0).min(0.0).max(36.0).build());

    private final Timer timer = new Timer();
    private PacketMine packetMine;
    private PlayerEntity target;
    private BlockPos lockedSupportPos;
    private BlockPos lockedCrystalPos;
    private BlockPos lastTargetPos;
    private int loopCount;

    public AutoCevBreaker() {
        super(TianyiAddon.CATEGORY, "无底座水晶", "自动头顶水晶 (CEV Breaker)");
        INSTANCE = this;
    }

    private void debug(String msg, Object... args) {
        if (mc.player != null)
            mc.player.sendMessage(Text.literal("§b[CEV] §f" + String.format(msg, args)), false);
    }

    @Override public void onActivate() {
        packetMine = Modules.get().get(PacketMine.class);
        if (packetMine == null) { error("需要 PacketMine+ 模块"); toggle(); return; }
        if (!packetMine.isActive()) packetMine.toggle();
        target = null;
        lockedSupportPos = null;
        lockedCrystalPos = null;
        lastTargetPos = null;
        loopCount = 0;
        timer.reset();
        debug("§a启动 范围=%.1f 顶部=%s 斜面=%s", targetRange.get(), topPlace.get(), bevelPlace.get());
    }

    @Override public void onDeactivate() {
        if (packetMine != null && packetMine.isMining()) packetMine.stopMining();
        debug("§c关闭 循环%d次", loopCount);
        target = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        if (onlyGround.get() && !mc.player.isOnGround()) return;
        if (packetMine == null) return;

        // 等待挖掘完成 → 攻击水晶引爆
        if (packetMine.isMining()) {
            BlockPos miningPos = packetMine.getTarget();
            if (miningPos != null && mc.world.getBlockState(miningPos).isAir()) {
                debug("§a支撑已挖掉! 攻击水晶引爆");
                CombatUtil.attackCrystal(lockedCrystalPos, rotate.get(), false);
                packetMine.stopMining();
                timer.reset();
                loopCount++;
            }
            return;
        }

        if (!timer.passedMs(actionDelay.get())) return;
        timer.reset();

        // 检查锁定目标
        if (target == null || !target.isAlive() || lockedSupportPos == null || lockedCrystalPos == null) {
            selectBestTarget();
        } else {
            BlockPos currentFeet = EntityUtil.getEntityPos(target);
            if (lastTargetPos != null && !currentFeet.equals(lastTargetPos)) {
                debug("§e目标移动，重新搜索位置");
                selectBestTarget();
            }
            lastTargetPos = currentFeet;
        }

        if (target == null) return;

        Block supportBlock = mc.world.getBlockState(lockedSupportPos).getBlock();
        boolean hasCrystal = BlockUtil.hasCrystal(lockedCrystalPos);
        debug("状态: 支撑=%s 水晶=%s", supportBlock.getName().getString(), hasCrystal ? "有" : "无");

        if (hasCrystal && supportBlock == Blocks.OBSIDIAN) {
            debug("§a挖支撑: %s", lockedSupportPos.toShortString());
            packetMine.mine(lockedSupportPos);
        } else if (supportBlock == Blocks.OBSIDIAN && !hasCrystal) {
            debug("§a放水晶: %s", lockedCrystalPos.toShortString());
            placeCrystal(lockedCrystalPos);
        } else if (canReplaceOrPlace(supportBlock, lockedSupportPos)) {
            debug("§a放黑曜石: %s", lockedSupportPos.toShortString());
            placeBlock(lockedSupportPos);
        } else {
            debug("§c位置异常: 支撑=%s，不可放置，重新搜索", supportBlock.getName().getString());
            // 清空锁定，避免重复选到同一个异常位置
            lockedSupportPos = null;
            lockedCrystalPos = null;
            selectBestTarget();
        }
    }

    // 检查方块是否可替换或可放置（空气、可替换方块、草、雪等）
    private boolean canReplaceOrPlace(Block block, BlockPos pos) {
        if (mc.world.isAir(pos)) return true;
        if (mc.world.getBlockState(pos).isReplaceable()) return true;
        return BlockUtil.canPlace(pos);
    }

    private void selectBestTarget() {
        target = null;
        lockedSupportPos = null;
        lockedCrystalPos = null;
        lastTargetPos = null;

        List<PlayerEntity> enemies = CombatUtil.getEnemies(targetRange.get());
        if (enemies.isEmpty()) { debug("§7无敌人"); return; }
        enemies.sort(Comparator.comparingDouble(EntityUtil::getHealth));

        for (PlayerEntity enemy : enemies) {
            BlockPos feet = EntityUtil.getEntityPos(enemy);
            Direction bestDir = null;
            float bestDmg = 0;

            for (Direction dir : getValidDirections()) {
                BlockPos crystalPos = feet.up(2).offset(dir);
                BlockPos supportPos = feet.up(1).offset(dir);

                // ★ 支撑位置必须能放置或已经是黑曜石
                Block supportBlock = mc.world.getBlockState(supportPos).getBlock();
                if (supportBlock != Blocks.OBSIDIAN && !canReplaceOrPlace(supportBlock, supportPos)) continue;

                if (!mc.world.isAir(crystalPos)) continue;
                if (BlockUtil.hasEntity(crystalPos, true)) continue;
                if (crystalPos.toCenterPos().distanceTo(mc.player.getEyePos()) > breakRange.get()) continue;

                Vec3d explosionCenter = new Vec3d(crystalPos.getX()+0.5, crystalPos.getY()+1.0, crystalPos.getZ()+0.5);
                float selfDmg = ExplosionUtil.calculateDamage(explosionCenter, mc.player, mc.player, 6.0f);
                if (selfDmg > maxSelfDamage.get()) continue;
                float targetDmg = ExplosionUtil.calculateDamage(explosionCenter, enemy, enemy, 6.0f);
                if (targetDmg < minDamage.get()) continue;

                if (targetDmg > bestDmg) { bestDmg = targetDmg; bestDir = dir; }
            }

            if (bestDir != null) {
                target = enemy;
                lockedSupportPos = feet.up(1).offset(bestDir);
                lockedCrystalPos = lockedSupportPos.up();
                lastTargetPos = feet;
                debug("§a锁定: %s 支撑=%s 水晶=%s 伤害=%.1f", enemy.getName().getString(), lockedSupportPos.toShortString(), lockedCrystalPos.toShortString(), bestDmg);
                return;
            }
        }
        debug("§7无有效位置");
    }

    private List<Direction> getValidDirections() {
        List<Direction> dirs = new ArrayList<>();
        for (Direction dir : Direction.values()) {
            if (dir == Direction.DOWN) continue;
            if (dir == Direction.UP && !topPlace.get()) continue;
            if (dir != Direction.UP && !bevelPlace.get()) continue;
            dirs.add(dir);
        }
        return dirs;
    }

    private void placeBlock(BlockPos pos) {
        int slot = getObsidianSlot();
        if (slot == -1) return;
        Direction side = BlockUtil.getPlaceSide(pos);
        if (side == null) return;
        BlockPos clickPos = pos.offset(side);
        Direction clickSide = side.getOpposite();

        int old = mc.player.getInventory().selectedSlot;
        if (inventorySwap.get()) {
            InventoryUtil.inventorySwap(slot, old);
            BlockUtil.clickBlock(clickPos, clickSide, Hand.MAIN_HAND, rotate.get(), true);
            InventoryUtil.inventorySwap(slot, old);
        } else {
            InventoryUtil.switchToSlot(slot);
            BlockUtil.clickBlock(clickPos, clickSide, Hand.MAIN_HAND, rotate.get(), true);
            InventoryUtil.switchToSlot(old);
        }
    }

    private void placeCrystal(BlockPos pos) {
        int slot = getCrystalSlot();
        if (slot == -1) return;
        BlockPos obs = pos.down();
        Direction side = BlockUtil.getClickSide(obs);
        if (side == null) return;

        int old = mc.player.getInventory().selectedSlot;
        if (inventorySwap.get()) {
            InventoryUtil.inventorySwap(slot, old);
            BlockUtil.clickBlock(obs, side, Hand.MAIN_HAND, rotate.get(), true);
            InventoryUtil.inventorySwap(slot, old);
        } else {
            InventoryUtil.switchToSlot(slot);
            BlockUtil.clickBlock(obs, side, Hand.MAIN_HAND, rotate.get(), true);
            InventoryUtil.switchToSlot(old);
        }
    }

    private int getObsidianSlot() {
        return inventorySwap.get()
            ? InventoryUtil.findItemInventorySlot(Items.OBSIDIAN)
            : InventoryUtil.findItem(Items.OBSIDIAN);
    }
    private int getCrystalSlot() {
        return inventorySwap.get()
            ? InventoryUtil.findItemInventorySlot(Items.END_CRYSTAL)
            : InventoryUtil.findItem(Items.END_CRYSTAL);
    }

    @Override public String getInfoString() {
        if (packetMine != null && packetMine.isMining()) return "挖掘中";
        return target != null ? target.getName().getString() + " #" + loopCount : null;
    }
}
