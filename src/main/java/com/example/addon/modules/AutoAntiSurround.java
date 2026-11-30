package com.example.addon.modules;

import com.example.addon.TianyiAddon;
import com.example.addon.utils.combat.CombatUtil;
import com.example.addon.utils.player.InventoryUtil;
import com.example.addon.utils.world.BlockPosX;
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
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import java.util.*;

public class AutoAntiSurround extends Module {
    public static AutoAntiSurround INSTANCE;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgPlace = settings.createGroup("放置");

    private final Setting<Double> targetRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("目标范围").defaultValue(6.0).min(0).sliderMax(10).build());
    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("挖掘范围").defaultValue(5.0).min(0).sliderMax(8).build());
    private final Setting<Boolean> burrow = sgGeneral.add(new BoolSetting.Builder()
        .name("钻地破坏").defaultValue(true).build());
    private final Setting<Boolean> head = sgGeneral.add(new BoolSetting.Builder()
        .name("头部破坏").defaultValue(true).build());
    private final Setting<Boolean> face = sgGeneral.add(new BoolSetting.Builder()
        .name("面部破坏").defaultValue(true).build());
    private final Setting<Boolean> surround = sgGeneral.add(new BoolSetting.Builder()
        .name("环绕破坏").defaultValue(true).build());
    private final Setting<Boolean> eatingPause = sgGeneral.add(new BoolSetting.Builder()
        .name("进食暂停").defaultValue(true).build());
    private final Setting<Boolean> placeCrystal = sgPlace.add(new BoolSetting.Builder()
        .name("放置水晶").defaultValue(true).build());
    private final Setting<Integer> placeDelay = sgPlace.add(new IntSetting.Builder()
        .name("放置延迟(ms)").defaultValue(200).min(0).sliderMax(500).visible(placeCrystal::get).build());

    private final com.example.addon.utils.math.Timer placeTimer = new com.example.addon.utils.math.Timer();
    private final com.example.addon.utils.math.Timer stuckTimer = new com.example.addon.utils.math.Timer();

    private PacketMine packetMine;
    private BlockPos targetPos;      // 当前正在挖掘或已挖掘的目标位置
    private boolean waitingPlace;    // 挖掘完成，等待放置水晶
    private int stuckCount;

    public AutoAntiSurround() {
        super(TianyiAddon.CATEGORY, "自动挖脚", "挖掘敌人包围并放置水晶");
        INSTANCE = this;
    }

    @Override
    public void onActivate() {
        packetMine = Modules.get().get(PacketMine.class);
        if (packetMine == null || !packetMine.isActive()) {
            error("需要激活 PacketMine+ 模块");
            toggle();
            return;
        }
        targetPos = null;
        waitingPlace = false;
        stuckCount = 0;
        placeTimer.reset();
        stuckTimer.reset();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        if (eatingPause.get() && mc.player.isUsingItem()) return;
        if (packetMine == null) return;

        // ★ 状态1：等待放置水晶
        if (waitingPlace && targetPos != null) {
            if (placeCrystal.get() && placeTimer.passedMs(placeDelay.get())) {
                if (tryPlaceCrystal(targetPos)) {
                    // 放置成功，开始下一轮
                    targetPos = null;
                    waitingPlace = false;
                    placeTimer.reset();
                    return;
                }
                placeTimer.reset();
            }
            return;
        }

        // ★ 状态2：检查挖掘是否完成
        if (targetPos != null && packetMine.isMining()) {
            Block block = mc.world.getBlockState(targetPos).getBlock();
            // 方块已被挖掉
            if (block == Blocks.AIR || block == Blocks.CAVE_AIR || mc.world.getBlockState(targetPos).isReplaceable()) {
                if (placeCrystal.get()) {
                    waitingPlace = true;
                    placeTimer.reset();
                } else {
                    targetPos = null;
                }
                stuckTimer.reset();
                stuckCount = 0;
                return;
            }

            // 卡死检测：挖掘太久没反应
            if (stuckTimer.passedMs(3000)) {
                stuckCount++;
                if (stuckCount >= 3) {
                    // 放弃这个位置
                    packetMine.stopMining();
                    targetPos = null;
                    stuckCount = 0;
                }
                stuckTimer.reset();
            }
            return; // 挖掘中，等待
        }

        // ★ 状态3：找新目标挖掘
        PlayerEntity target = CombatUtil.getClosestEnemy(targetRange.get());
        if (target == null) {
            targetPos = null;
            return;
        }

        BlockPos newTarget = findBestPos(target);
        if (newTarget == null) return;

        // 和当前目标相同就跳过
        if (newTarget.equals(targetPos)) return;

        // 停止旧的，开始新的
        if (targetPos != null) packetMine.stopMining();

        packetMine.startMining(newTarget);
        targetPos = newTarget;
        stuckTimer.reset();
        stuckCount = 0;
    }

    private BlockPos findBestPos(PlayerEntity player) {
        double[] yOffsets = {0.3, 1.1, 2.3};
        boolean[] enabled = {burrow.get(), face.get(), head.get()};
        double[] xz = {0.3, -0.3};

        List<BlockPos> candidates = new ArrayList<>();

        for (int yi = 0; yi < yOffsets.length; yi++) {
            if (!enabled[yi]) continue;
            for (double ox : xz) {
                for (double oz : xz) {
                    BlockPos pos = new BlockPosX(player.getX() + ox, player.getY() + yOffsets[yi], player.getZ() + oz);
                    if (canBreak(pos)) candidates.add(pos);
                }
            }
        }

        if (surround.get()) {
            BlockPos feet = new BlockPosX(player.getX(), player.getY(), player.getZ());
            for (Direction dir : Direction.values()) {
                if (dir == Direction.UP || dir == Direction.DOWN) continue;
                BlockPos pos = feet.offset(dir);
                if (mc.player.getEyePos().squaredDistanceTo(pos.toCenterPos()) > range.get() * range.get()) continue;
                if (canBreak(pos)) candidates.add(pos);
            }
        }

        if (candidates.isEmpty()) return null;

        return candidates.stream()
            .min(Comparator.comparingDouble(p -> mc.player.getEyePos().squaredDistanceTo(p.toCenterPos())))
            .orElse(null);
    }

    private boolean canBreak(BlockPos pos) {
        if (mc.player.getEyePos().distanceTo(pos.toCenterPos()) > range.get()) return false;
        if (!isHardBlock(pos)) return false;
        return BlockUtil.getClickSideStrict(pos) != null;
    }

    private boolean isHardBlock(BlockPos pos) {
        Block b = mc.world.getBlockState(pos).getBlock();
        return b == Blocks.OBSIDIAN || b == Blocks.ENDER_CHEST || b == Blocks.NETHERITE_BLOCK
            || b == Blocks.CRYING_OBSIDIAN || b == Blocks.RESPAWN_ANCHOR
            || b == Blocks.ANCIENT_DEBRIS || b == Blocks.ANVIL || b == Blocks.ENCHANTING_TABLE;
    }

    /**
     * ★ 在挖掉的方块上方或当前位置尝试放置水晶
     */
    private boolean tryPlaceCrystal(BlockPos minedPos) {
        // 先尝试在挖掉的方块上方放置（上方是水晶位置）
        BlockPos crystalPos = minedPos.up();
        BlockPos base = crystalPos.down();
        if (BlockUtil.getBlock(base) != Blocks.BEDROCK && BlockUtil.getBlock(base) != Blocks.OBSIDIAN) {
            // 底座的方块不对，换个位置试
            crystalPos = minedPos;
            base = crystalPos.down();
            if (BlockUtil.getBlock(base) != Blocks.BEDROCK && BlockUtil.getBlock(base) != Blocks.OBSIDIAN) {
                return false;
            }
        }

        // 检查水晶位置是否为空
        if (!mc.world.isAir(crystalPos) && !BlockUtil.canReplace(crystalPos)) return false;
        // 检查水晶位置是否有实体
        if (BlockUtil.hasEntity(crystalPos, false)) return false;

        Direction side = BlockUtil.getClickSide(base);
        if (side == null) return false;

        int old = mc.player.getInventory().selectedSlot;
        boolean offhand = mc.player.getOffHandStack().isOf(Items.END_CRYSTAL);
        boolean mainhand = mc.player.getMainHandStack().isOf(Items.END_CRYSTAL);

        if (!offhand && !mainhand) {
            int cs = InventoryUtil.findItem(Items.END_CRYSTAL);
            if (cs == -1) return false;
            InventoryUtil.switchToSlot(cs);
        }

        BlockUtil.clickBlock(base, side, offhand ? Hand.OFF_HAND : Hand.MAIN_HAND, false, true);

        if (!offhand && !mainhand) InventoryUtil.switchToSlot(old);
        return true;
    }

    @Override
    public String getInfoString() {
        if (targetPos != null) {
            if (waitingPlace) return "放置水晶";
            if (packetMine != null && packetMine.isMining()) return "挖掘中";
        }
        return null;
    }
}
