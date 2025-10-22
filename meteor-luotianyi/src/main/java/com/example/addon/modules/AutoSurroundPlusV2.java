package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.*;

public class AutoSurroundPlusV2 extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // 放置方块数量限制
    private final Setting<Integer> blocksPerTick = sgGeneral.add(new IntSetting.Builder()
            .name("每Tick放置数量")
            .description("每 Tick 最多放置多少个方块")
            .defaultValue(10)
            .min(1)
            .max(20)
            .build()
    );

    // 自动补墙
    private final Setting<Boolean> autoRepair = sgGeneral.add(new BoolSetting.Builder()
            .name("自动补墙")
            .description("方块被挖掉后自动补上")
            .defaultValue(true)
            .build()
    );

    // 跟随玩家
    private final Setting<Boolean> followPlayer = sgGeneral.add(new BoolSetting.Builder()
            .name("移动跟随")
            .description("玩家移动时自动重建围墙")
            .defaultValue(true)
            .build()
    );

    // 支撑方块
    private final Setting<Boolean> supportBlocks = sgGeneral.add(new BoolSetting.Builder()
            .name("支撑检测")
            .description("空中放置时自动加支撑方块")
            .defaultValue(true)
            .build()
    );

    // 敌人触发
    private final Setting<Boolean> enemyTrigger = sgGeneral.add(new BoolSetting.Builder()
            .name("敌人触发")
            .description("只有敌人靠近时才启动围墙")
            .defaultValue(true)
            .build()
    );

    private final Setting<Integer> triggerRange = sgGeneral.add(new IntSetting.Builder()
            .name("触发距离")
            .description("敌人靠近多少格时触发围墙")
            .defaultValue(6)
            .min(1)
            .max(20)
            .build()
    );

    // 方块类型
    private final Setting<Block> blockType = sgGeneral.add(new BlockSetting.Builder()
            .name("方块类型")
            .description("用于围墙的方块类型")
            .defaultValue(Blocks.OBSIDIAN)
            .build()
    );

    // 包围模式
    public enum SurroundMode {
        SINGLE,          // 单层包围
        DOUBLE,          // 双层包围
        DOUBLE_TOP,      // 双层包围 + 头顶
        DOUBLE_TOP_BOTTOM; // 双层包围 + 头顶 + 脚底

        @Override
        public String toString() {
            switch (this) {
                case SINGLE: return "单层包围";
                case DOUBLE: return "双层包围";
                case DOUBLE_TOP: return "双层包围 + 头顶";
                case DOUBLE_TOP_BOTTOM: return "双层包围 + 头顶 + 脚底";
            }
            return super.toString();
        }
    }

    private final Setting<SurroundMode> surroundMode = sgGeneral.add(new EnumSetting.Builder<SurroundMode>()
            .name("包围模式")
            .description("选择包围类型")
            .defaultValue(SurroundMode.DOUBLE_TOP)
            .build()
    );

    // 内部状态
    private BlockPos lastPlayerPos = null;
    private final Set<BlockPos> surroundBlocks = new LinkedHashSet<>();
    private final Set<BlockPos> placedBlocks = new HashSet<>();
    private boolean enemyNearby = false;
    private int enemyCheckTick = 0;

    public AutoSurroundPlusV2() {
        super(AddonTemplate.CATEGORY, "包围增强V3", "Meteor 0.5.8 兼容版自动围墙，支持敌人触发、支撑检测、放置顺序优化");
    }

    @Override
    public void onActivate() {
        if (mc.player == null || mc.world == null) return;
        lastPlayerPos = mc.player.getBlockPos();
        buildStructure(lastPlayerPos);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        // 敌人触发检查
        if (enemyTrigger.get()) {
            if (enemyCheckTick++ >= 10) {
                enemyNearby = mc.world.getPlayers().stream()
                        .anyMatch(p -> !p.isTeammate(mc.player) && p.distanceTo(mc.player) <= triggerRange.get());
                enemyCheckTick = 0;
            }
            if (!enemyNearby) return;
        }

        // 玩家移动
        if (followPlayer.get()) {
            BlockPos currentPos = mc.player.getBlockPos();
            if (!currentPos.equals(lastPlayerPos)) {
                lastPlayerPos = currentPos;
                buildStructure(currentPos);
            }
        }

        // 放置方块
        int placed = 0;
        for (BlockPos pos : surroundBlocks) {
            if (placed >= blocksPerTick.get()) break;

            if (autoRepair.get() && mc.world.getBlockState(pos).isReplaceable()) {
                if (placeWithSupport(pos)) {
                    placedBlocks.add(pos);
                    placed++;
                }
            }
        }
    }

    // 构建围墙结构（优化放置顺序：先底部 -> 上半身 -> 头顶）
    private void buildStructure(BlockPos center) {
        surroundBlocks.clear();
        placedBlocks.clear();

        List<BlockPos> temp = new ArrayList<>();

        int heightBottom = 1;
        int heightTop = 2;

        switch (surroundMode.get()) {
            case SINGLE:
                heightBottom = 1; heightTop = 1;
                break;
            case DOUBLE:
                heightBottom = 1; heightTop = 2;
                break;
            case DOUBLE_TOP:
                heightBottom = 1; heightTop = 2;
                temp.add(center.up(3)); // 头顶方块
                break;
            case DOUBLE_TOP_BOTTOM:
                heightBottom = 0; heightTop = 2;
                temp.add(center.up(3)); // 头顶方块
                temp.add(center.down()); // 脚底方块
                break;
        }

        // 先放脚底和底部方块
        for (int y = heightBottom; y <= heightTop; y++) {
            for (Direction dir : Direction.Type.HORIZONTAL) {
                BlockPos offset = center.offset(dir).up(y);
                surroundBlocks.add(offset);
            }
        }

        // 放置中心上半身
        for (int y = heightBottom; y <= heightTop; y++) {
            surroundBlocks.add(center.up(y));
        }

        // 添加额外方块（头顶、脚底）
        surroundBlocks.addAll(temp);
    }

    // 放置方块（带支撑逻辑）
    private boolean placeWithSupport(BlockPos pos) {
        if (mc.player == null || mc.world == null) return false;

        FindItemResult item = InvUtils.findInHotbar(i -> i.getItem() == blockType.get().asItem());
        if (!item.found()) return false;

        if (supportBlocks.get()) {
            BlockPos below = pos.down();
            if (mc.world.isAir(below) && !placedBlocks.contains(below)) {
                // 放置支撑方块
                BlockUtils.place(below, item, 3, true);
            }
        }

        return BlockUtils.place(pos, item, 3, true);
    }
}
