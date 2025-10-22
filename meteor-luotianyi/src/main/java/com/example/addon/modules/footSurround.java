package com.example.addon.modules;

import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.meteorclient.events.world.TickEvent;

import net.minecraft.block.Blocks;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

public class footSurround extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();

    // ---------- 设置 ----------
    private final Setting<Boolean> eatPause = sg.add(new BoolSetting.Builder()
        .name("吃东西暂停")
        .description("吃东西时暂停围脚。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> jumpDisable = sg.add(new BoolSetting.Builder()
        .name("离地关闭")
        .description("跳跃或被击飞时自动关闭模块。")
        .defaultValue(true)
        .build());

    private final Setting<Double> jumpHeight = sg.add(new DoubleSetting.Builder()
        .name("高度阈值")
        .description("跳跃或被击飞高度阈值。")
        .defaultValue(0.5)
        .min(0)
        .max(5)
        .sliderMax(2)
        .build());

    private final Setting<Double> enemyRange = sg.add(new DoubleSetting.Builder()
        .name("enemy-range")
        .description("敌人触发围脚的检测范围。")
        .defaultValue(5)
        .min(0)
        .max(20)
        .sliderMax(10)
        .build());

    public enum SelfTrapMode {None, Smart, Always}

    private final Setting<SelfTrapMode> selfTrap = sg.add(new EnumSetting.Builder<SelfTrapMode>()
        .name("包围模式")
        .description("玩家自我包围模式。")
        .defaultValue(SelfTrapMode.Smart)
        .build());

    private final Setting<Boolean> headTrap = sg.add(new BoolSetting.Builder()
        .name("头顶方块")
        .description("在玩家头顶放置方块。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> extend = sg.add(new BoolSetting.Builder()
        .name("扩展周围")
        .description("扩展周围方块，防止推进。")
        .defaultValue(true)
        .build());

    private final Setting<Integer> placeDelay = sg.add(new IntSetting.Builder()
        .name("放置间隔")
        .description("两次放置方块的间隔 (tick)")
        .defaultValue(2)
        .min(0)
        .sliderMax(10)
        .build());

    private int tickSinceLastPlace = 0;
    private BlockPos lastPlayerPos = null;

    public footSurround() {
        super(Categories.Combat, "围脚1", "自动围住玩家脚下，保护自己。");
    }

    @Override
    public void onActivate() {
        lastPlayerPos = null;
        tickSinceLastPlace = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        ClientPlayerEntity player = mc.player;

        tickSinceLastPlace++;

        // ---------- 跳跃判断 ----------
        if (jumpDisable.get() && player.getY() - player.prevY > jumpHeight.get()) {
            toggle();
            return;
        }

        // ---------- 吃东西暂停 ----------
        if (eatPause.get() && player.isUsingItem()) return;

        // ---------- 敌人检测 ----------
        boolean enemyNearby = false;
        if (selfTrap.get() == SelfTrapMode.Smart) {
            PlayerEntity closestEnemy = null;
            double closestDistance = Double.MAX_VALUE;
            for (PlayerEntity p : mc.world.getPlayers()) {
                if (p == player || p.isDead()) continue;
                double dist = player.squaredDistanceTo(p);
                if (dist < enemyRange.get() * enemyRange.get() && dist < closestDistance) {
                    closestEnemy = p;
                    closestDistance = dist;
                }
            }
            enemyNearby = closestEnemy != null;
            if (!enemyNearby) return;
        }

        // ---------- 获取围脚方块位置 ----------
        List<BlockPos> targetPositions = getSurroundPositions(player);

        // ---------- 放置方块 ----------
        for (BlockPos pos : targetPositions) {
            if (tickSinceLastPlace >= placeDelay.get()) {
                placeBlock(pos);
                tickSinceLastPlace = 0;
            }
        }

        // ---------- 自动补方块 ----------
        if (lastPlayerPos == null || !player.getBlockPos().equals(lastPlayerPos)) {
            lastPlayerPos = player.getBlockPos();
            for (BlockPos pos : getSurroundPositions(player)) {
                placeBlock(pos);
            }
        }
    }

    private List<BlockPos> getSurroundPositions(ClientPlayerEntity player) {
        BlockPos pos = player.getBlockPos();
        List<BlockPos> positions = new ArrayList<>();

        // 脚下
        positions.add(pos.down());

        // 四周水平
        positions.add(pos.north());
        positions.add(pos.south());
        positions.add(pos.east());
        positions.add(pos.west());

        // 自我包围模式
        if (selfTrap.get() == SelfTrapMode.Always || selfTrap.get() == SelfTrapMode.Smart) {
            positions.add(pos.up());
        }

        // 头顶包围
        if (headTrap.get()) positions.add(pos.up(2));

        // 扩展
        if (extend.get()) {
            positions.add(pos.north().north());
            positions.add(pos.south().south());
            positions.add(pos.east().east());
            positions.add(pos.west().west());
        }

        return positions;
    }

    private void placeBlock(BlockPos pos) {
        if (!BlockUtils.canPlace(pos)) return;

        // 0.5.8 找热栏方块
        FindItemResult blockSlot = InvUtils.findInHotbar(Blocks.OBSIDIAN.asItem());
        if (!blockSlot.found()) return;

        // 切换到主手
        InvUtils.swap(blockSlot.slot(), false);

        // 放置方块（自动旋转 + 发包）
        BlockUtils.place(pos, blockSlot, true, 0);
    }
}
