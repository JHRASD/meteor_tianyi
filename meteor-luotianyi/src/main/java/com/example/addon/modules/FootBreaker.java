package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.block.Blocks;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.*;

public class FootBreaker extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("渲染");

    private final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder()
            .name("范围")
            .description("检测敌人的范围")
            .defaultValue(5)
            .min(1)
            .max(10)
            .build()
    );

    private final Setting<Boolean> doubleBreak = sgGeneral.add(new BoolSetting.Builder()
            .name("双挖")
            .description("同时破坏两个方块")
            .defaultValue(true)
            .build()
    );

    private final Setting<Boolean> instantBreak = sgGeneral.add(new BoolSetting.Builder()
            .name("秒挖")
            .description("挖完的方块重新出现时立即破坏")
            .defaultValue(true)
            .build()
    );

    private final Setting<BreakPriority> breakPriority = sgGeneral.add(new EnumSetting.Builder<BreakPriority>()
            .name("挖掘优先级")
            .description("选择方块挖掘顺序")
            .defaultValue(BreakPriority.INSIDE_SIDE)
            .build()
    );

    private final Setting<Boolean> renderProgress = sgRender.add(new BoolSetting.Builder()
            .name("渲染进度")
            .description("显示破坏进度和目标方块")
            .defaultValue(true)
            .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
            .name("渲染模式")
            .description("方块渲染模式")
            .defaultValue(ShapeMode.Both)
            .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
            .name("侧面颜色")
            .description("渲染方块侧面颜色")
            .defaultValue(new SettingColor(255, 0, 0, 50))
            .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
            .name("线条颜色")
            .description("渲染方块边框颜色")
            .defaultValue(new SettingColor(255, 0, 0, 255))
            .build()
    );

    // 模块内部状态
    private final Queue<BlockPos> breakQueue = new ArrayDeque<>();
    private final Set<BlockPos> instantQueue = new HashSet<>();
    private final MinecraftClient mc = MinecraftClient.getInstance();
    private BlockPos currentBlock1 = null;
    private BlockPos currentBlock2 = null;
    private int currentTick1 = 0;
    private int currentTick2 = 0;

    public FootBreaker() {
        super(AddonTemplate.CATEGORY, "脚下破坏Plus", "自动破坏敌人脚下及卡入方块，支持双挖+秒挖。");
    }

    public enum BreakPriority {
        INSIDE_SIDE, // 先体内卡入 + 侧边
        FOOT_FIRST,  // 先脚下
        SIDE_FIRST   // 先敌人左右两侧
    }

    @Override
    public void onActivate() {
        breakQueue.clear();
        instantQueue.clear();
        currentBlock1 = null;
        currentBlock2 = null;
        currentTick1 = 0;
        currentTick2 = 0;
    }

    // 玩家是否在手动挖方块
    private boolean isPlayerBreaking() {
        if (mc.player == null) return false;
        return mc.options.attackKey.isPressed(); // attackKey 是左键攻击/挖掘绑定
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        // 玩家自己在挖方块时暂停模块操作
        if (isPlayerBreaking()) return;

        buildBreakQueue();

        // 普通挖/双挖
        processBreak(currentBlock1, true, true);
        processBreak(currentBlock2, doubleBreak.get(), false);

        // 秒挖逻辑
        processInstantQueue();
    }

    private void buildBreakQueue() {
        breakQueue.clear();
        List<BlockPos> targets = new ArrayList<>();

        for (PlayerEntity target : mc.world.getPlayers()) {
            if (target == mc.player) continue;
            if (mc.player.squaredDistanceTo(target) > range.get() * range.get()) continue;

            BlockPos foot = target.getBlockPos();
            List<BlockPos> insideBlocks = new ArrayList<>();
            List<BlockPos> footBlocks = new ArrayList<>();
            List<BlockPos> sideBlocks = new ArrayList<>();

            // 体内卡入
            for (int y = 0; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    for (int z = -1; z <= 1; z++) {
                        BlockPos pos = foot.add(x, y, z);
                        if (mc.world.getBlockState(pos).getBlock() == Blocks.OBSIDIAN) insideBlocks.add(pos);
                    }
                }
            }

            // 脚下
            BlockState footState = mc.world.getBlockState(foot);
            if (footState.getBlock() != Blocks.BEDROCK) footBlocks.add(foot);

            // 侧方
            sideBlocks.add(foot.add(1,0,0));
            sideBlocks.add(foot.add(-1,0,0));

            switch (breakPriority.get()) {
                case INSIDE_SIDE -> { targets.addAll(insideBlocks); targets.addAll(sideBlocks); targets.addAll(footBlocks); }
                case FOOT_FIRST -> { targets.addAll(footBlocks); targets.addAll(sideBlocks); targets.addAll(insideBlocks); }
                case SIDE_FIRST -> { targets.addAll(sideBlocks); targets.addAll(footBlocks); targets.addAll(insideBlocks); }
            }
        }

        Iterator<BlockPos> iter = targets.iterator();
        currentBlock1 = iter.hasNext() ? iter.next() : null;
        currentBlock2 = doubleBreak.get() && iter.hasNext() ? iter.next() : null;
    }

    private void processBreak(BlockPos pos, boolean shouldBreak, boolean first) {
        if (!shouldBreak || pos == null) return;
        BlockState state = mc.world.getBlockState(pos);
        if (state.isAir() || state.getBlock() == Blocks.BEDROCK) return;

        int tick = first ? currentTick1 : currentTick2;

        if (tick == 0) {
            mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket(
                    net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action.START_DESTROY_BLOCK,
                    pos,
                    Direction.UP
            ));
        }

        tick++;
        if (tick >= 1) {
            mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket(
                    net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK,
                    pos,
                    Direction.UP
            ));
            instantQueue.add(pos);
            if (first) currentBlock1 = null; else currentBlock2 = null;
        }

        if (first) currentTick1 = tick; else currentTick2 = tick;
    }

    private void processInstantQueue() {
        if (!instantBreak.get()) return;
        Set<BlockPos> remove = new HashSet<>();
        for (BlockPos pos : instantQueue) {
            if (mc.world.getBlockState(pos).isAir()) { remove.add(pos); continue; }
            if (BlockUtils.canBreak(pos)) {
                mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket(
                        net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action.START_DESTROY_BLOCK,
                        pos,
                        Direction.UP
                ));
                mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket(
                        net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK,
                        pos,
                        Direction.UP
                ));
                remove.add(pos);
            }
        }
        instantQueue.removeAll(remove);
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!renderProgress.get()) return;
        if (currentBlock1 != null)
            event.renderer.box(currentBlock1, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
        if (currentBlock2 != null)
            event.renderer.box(currentBlock2, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
    }
}
