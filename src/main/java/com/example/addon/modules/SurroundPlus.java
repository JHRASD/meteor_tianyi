
/*package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.Hand;
import net.minecraft.block.Blocks;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.client.util.math.MatrixStack;
import java.util.*;
import java.util.stream.Collectors;

/**
 * TianyiSurround - 天依自动包围模块（Meteor 0.5.8 / MC 1.21.1）
 *
 * 特点（自包含，适合放入你自己的 tianyi 插件模块包）：
 * - 检测附近敌人自动放置黑曜石（或你在设置里选的方块）进行简单包围
 * - 在敌人离开后不会额外拆除（避免误拆）；可通过设置控制是否在无敌人时停止放置
 * - 所有设置项与注释均为中文，便于二次开发
 *
 * 注意：
 * - 该模块依赖 Meteor Client 的常用工具类（InvUtils, BlockUtils, Setting* 等）但不依赖 BlackOut 特殊类
 * - 放置逻辑使用 BlockUtils.place(...)（Meteor 常见工具），若你项目里没有，请替换为自己工程的放置实现

public class TianyiSurround extends Module {

    // 设置分组
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgPlace   = settings.createGroup("放置");
    private final SettingGroup sgRender  = settings.createGroup("渲染");

    // 常规设置（中文）
    private final Setting<Boolean> enabled = sgGeneral.add(new BoolSetting.Builder()
        .name("启用")
        .description("是否启用 TianyiSurround 模块")
        .defaultValue(true)
        .build());

    private final Setting<Double> detectRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("检测范围")
        .description("当敌人在此范围内时触发自动包围（格数）")
        .defaultValue(6.0)
        .min(1.0)
        .sliderRange(1.0, 16.0)
        .build());

    private final Setting<Boolean> stopWhenNoEnemy = sgGeneral.add(new BoolSetting.Builder()
        .name("无敌人时停止放置")
        .description("当周围没有敌人时停止继续放置（不会自动拆除已放置方块）")
        .defaultValue(true)
        .build());

    // 放置相关设置
    private final Setting<Integer> placesPerTick = sgPlace.add(new IntSetting.Builder()
        .name("每次放置数量")
        .description("每次触发时最多放置多少个方块（每个 tick 限制）")
        .defaultValue(2)
        .min(1)
        .sliderRange(1, 20)
        .build());

    private final Setting<List<Block>> blockList = sgPlace.add(new BlockListSetting.Builder()
        .name("方块列表")
        .description("用于包围的方块，默认黑曜石")
        .defaultValue(new Block[] { Blocks.OBSIDIAN })
        .build());


    private final Setting<Boolean> silentSwitch = sgPlace.add(new BoolSetting.Builder()
        .name("静默切换")
        .description("是否使用静默切换（尽量减少切换抖动）")
        .defaultValue(true)
        .build());

    // 渲染设置
    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("渲染区域")
        .description("是否在世界中渲染即将放置的方块位置")
        .defaultValue(true)
        .build());

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("形状")
        .description("渲染形态")
        .defaultValue(ShapeMode.Both)
        .build());

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("线颜色")
        .defaultValue(new SettingColor(255, 0, 0, 255))
        .build());

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("面颜色")
        .defaultValue(new SettingColor(255, 0, 0, 50))
        .build());

    // 内部状态
    private final List<BlockPos> toPlace = new ArrayList<>();
    private final Set<BlockPos> placed = new HashSet<>();
    private FindItemResult currentResult = null;
    private boolean switched = false;

    public TianyiSurround() {
        super(Categories.Combat, "tianyi-surround", "天依自动包围：检测到敌人自动放置方块进行包围保护（中文设置）。");
    }

    @Override
    public void onActivate() {
        toPlace.clear();
        placed.clear();
        currentResult = null;
        switched = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        // 基本合法性检查
        if (mc.player == null || mc.world == null) return;
        if (!enabled.get()) return;

        // 检测是否存在敌人
        List<PlayerEntity> enemies = mc.world.getPlayers().stream()
            .filter(p -> !p.equals(mc.player))
            .filter(p -> !mc.player.isTeammate(p))
            .filter(p -> p.distanceTo(mc.player) <= detectRange.get())
            .collect(Collectors.toList());

        if (enemies.isEmpty()) {
            if (stopWhenNoEnemy.get()) {
                // 当没有敌人时，不继续生成放置队列
                toPlace.clear();
                // 回切装备
                if (switched) {
                    InvUtils.swapBack();
                    switched = false;
                }
                return;
            }
            // 否则继续（保留上次的 toPlace）
        } else {
            // 敌人在范围内，生成包围目标（以玩家脚下一格为基准，四周一圈）
            generateSurround(mc.player.getBlockPos());
        }

        // 更新手里可放置的物品
        updateResult();

        // 开始放置（每 tick 限制放置数量）
        int left = Math.max(1, placesPerTick.get());
        if (currentResult == null || !currentResult.found()) return;

        // 如需静默切换，先切换
        if (!switched && silentSwitch.get()) {
            InvUtils.swap(currentResult.slot(), true);
            switched = true;
        }

        Iterator<BlockPos> it = toPlace.iterator();
        while (it.hasNext() && left > 0) {
            BlockPos pos = it.next();

            // 已被放置或位置不再可替换则跳过
            if (placed.contains(pos) || !BlockUtils.canPlace(pos)) {
                it.remove();
                continue;
            }

            // 执行放置
            boolean placedNow = placeAt(pos);
            if (placedNow) {
                placed.add(pos);
                it.remove();
                left--;
            } else {
                // 如果放置失败，移除或留待重试（这里简单移除）
                it.remove();
            }
        }

        // 非静默模式下回切
        if (switched && !silentSwitch.get()) {
            InvUtils.swapBack();
            switched = false;
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get()) return;
        for (BlockPos pos : toPlace) {
            event.renderer.box(pos, new meteordevelopment.meteorclient.utils.render.color.Color(sideColor.get().r, sideColor.get().g, sideColor.get().b, sideColor.get().a),
                new meteordevelopment.meteorclient.utils.render.color.Color(lineColor.get().r, lineColor.get().g, lineColor.get().b, lineColor.get().a),
                shapeMode.get(), 0);
        }
    }

    // 生成玩家周围的包围位置（脚下一层四周）
    private void generateSurround(BlockPos center) {
        toPlace.clear();
        // 四方向（东/西/南/北）在玩家脚下
        BlockPos[] cands = new BlockPos[] {
            center.add(1, -1, 0),
            center.add(-1, -1, 0),
            center.add(0, -1, 1),
            center.add(0, -1, -1)
        };
        for (BlockPos p : cands) {
            if (!placed.contains(p) && BlockUtils.canPlace(p)) {
                toPlace.add(p);
            }
        }
    }

    // 更新当前可用的保护方块（Hotbar / Inventory）
    private void updateResult() {
        // 优先热栏
        currentResult = InvUtils.findInHotbar(this::isValidBlockStack);
        if ((currentResult == null || !currentResult.found())) {
            currentResult = InvUtils.find(this::isValidBlockStack);
        }
    }

    // 判断物品是否为可用的保护方块
    private boolean isValidBlockStack(ItemStack stack) {
        if (stack == null) return false;
        if (stack.getItem() instanceof BlockItem) {
            net.minecraft.block.Block b = ((BlockItem) stack.getItem()).getBlock();
            return Arrays.asList(blockList.get()).contains(b);
        }
        return false;
    }

    // 在指定位置放置方块（使用 BlockUtils.place，若无该方法请替换）
    private boolean placeAt(BlockPos pos) {
        // 如果没有 result 则无法放置
        if (currentResult == null || !currentResult.found()) return false;

        // 调用 BlockUtils 放置（该方法在很多 Meteor forks 中存在）
        // 参数：位置、手、rotate、packet、swing
        try {
            BlockUtils.place(pos, Hand.MAIN_HAND, true, false, true);
            return true;
        } catch (Throwable t) {
            // 如果 BlockUtils.place 不存在或出错，尝试用更基础的方法（写最简回退：直接返回 false）
            return false;
        }
    }
}
*/
