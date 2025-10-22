package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.events.entity.player.StartBreakingBlockEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.BlockItem;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.entity.player.PlayerEntity;

import java.util.ArrayList;
import java.util.List;

public class AntiAnchorRebreak extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("渲染");

    private final Setting<Integer> tickDelay = sgGeneral.add(new IntSetting.Builder()
        .name("延迟")
        .description("延迟多少 tick 后再次发包秒挖")
        .defaultValue(1)
        .min(0)
        .max(20)
        .build()
    );

    private final Setting<Boolean> onlyPick = sgGeneral.add(new BoolSetting.Builder()
        .name("手持镐时秒挖")
        .description("只在手持镐时尝试秒挖")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("旋转")
        .description("旋转朝向方块进行秒挖")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> swingHand = sgGeneral.add(new BoolSetting.Builder()
        .name("挥手动作")
        .description("是否发送挥手动作包")
        .defaultValue(true)
        .build()
    );

    private final Setting<SwitchMode> switchMode = sgGeneral.add(new EnumSetting.Builder<SwitchMode>()
        .name("切换模式")
        .description("Normal = 正常模式, Silent = 静默快速切换镐")
        .defaultValue(SwitchMode.Silent)
        .build()
    );

    private final Setting<Boolean> autoPlaceTopBlock = sgGeneral.add(new BoolSetting.Builder()
        .name("自动放置头顶方块")
        .description("只在玩家在地面且周围被包围时尝试放置方块")
        .defaultValue(true)
        .build()
    );

    // 用 List<Block> 替代 BlockList
    private final Setting<List<Block>> topBlockList = sgGeneral.add(new BlockListSetting.Builder()
        .name("头顶方块列表")
        .description("可自定义头顶放置的方块类型")
        .defaultValue(new ArrayList<>() {{ add(Blocks.OBSIDIAN); }})
        .build()
    );


    private final Setting<Boolean> onlyEnemyAnchor = sgGeneral.add(new BoolSetting.Builder()
        .name("只秒挖敌人头顶锚")
        .description("只秒挖敌人放置的重生锚，自己放置的不会破坏")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("渲染目标方块")
        .description("渲染目标方块")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("渲染模式")
        .description("渲染模式")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("方块侧面颜色")
        .description("方块侧面颜色")
        .defaultValue(new SettingColor(204, 0, 0, 10))
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("边框颜色")
        .description("方块边框颜色")
        .defaultValue(new SettingColor(204, 0, 0, 255))
        .build()
    );

    private BlockPos targetBlock;
    private Direction breakDirection;
    private int ticks;

    public AntiAnchorRebreak() {
        super(AddonTemplate.CATEGORY, "头顶反锚秒挖", "在敌人放置头顶锚时自动秒挖，同时可自动放置头顶方块建立挖掘状态");
    }

    @Override
    public void onActivate() {
        ticks = 0;
        targetBlock = null;
        breakDirection = null;
    }

    @EventHandler
    private void onStartBreakingBlock(StartBreakingBlockEvent event) {
        targetBlock = event.blockPos;
        breakDirection = event.direction;

        // 建立挖掘状态
        mine(false);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity player = mc.player;
        if (player == null) return;

        // 自动放置头顶方块
        if (autoPlaceTopBlock.get()) {
            BlockPos topPos = player.getBlockPos().up();
            if (player.isOnGround() && isSurrounded(player) && mc.world.getBlockState(topPos).isAir()) {
                for (Block block : topBlockList.get()) {
                    FindItemResult result = InvUtils.findInHotbar(b -> b.getItem() instanceof BlockItem && ((BlockItem) b.getItem()).getBlock() == block);
                    if (result.found()) {
                        BlockUtils.place(topPos, result, false, 0, true);
                        break;
                    }
                }
            }
        }

        // 秒挖逻辑
        if (targetBlock == null) return;
        if (ticks < tickDelay.get()) {
            ticks++;
            return;
        }
        ticks = 0;

        if (!shouldMine(player, targetBlock)) return;
        mine(true);
    }

    private boolean isSurrounded(PlayerEntity player) {
        BlockPos pos = player.getBlockPos();
        return !mc.world.getBlockState(pos.north()).isAir()
            && !mc.world.getBlockState(pos.south()).isAir()
            && !mc.world.getBlockState(pos.east()).isAir()
            && !mc.world.getBlockState(pos.west()).isAir();
    }

    private boolean shouldMine(ClientPlayerEntity player, BlockPos pos) {
        Block block = mc.world.getBlockState(pos).getBlock();
        if (block == null || mc.world.getBlockState(pos).isAir()) return false;
        if (!BlockUtils.canBreak(pos)) return false;

        if (onlyPick.get()) {
            if (switchMode.get() == SwitchMode.Silent) {
                FindItemResult pickHotbar = InvUtils.findInHotbar(i -> i.getItem() instanceof PickaxeItem);
                if (!pickHotbar.found()) return false;
            } else {
                ItemStack stack = player.getMainHandStack();
                if (!(stack.getItem() instanceof PickaxeItem)) return false;
            }
        }
        return true;
    }

    private void mine(boolean done) {
        ClientPlayerEntity player = mc.player;
        if (player == null || targetBlock == null) return;

        FindItemResult pick = InvUtils.findInHotbar(i -> i.getItem() instanceof PickaxeItem);
        if (!pick.found()) return;

        InvUtils.swap(pick.slot(), switchMode.get() == SwitchMode.Silent);

        if (rotate.get()) Rotations.rotate(Rotations.getYaw(targetBlock), Rotations.getPitch(targetBlock));

        Direction direction = BlockUtils.getDirection(targetBlock);
        if (direction == null) direction = Direction.UP;

        if (!done) {
            mc.getNetworkHandler().sendPacket(new PlayerActionC2SPacket(
                PlayerActionC2SPacket.Action.START_DESTROY_BLOCK,
                targetBlock,
                direction
            ));
            return;
        }

        mc.getNetworkHandler().sendPacket(new PlayerActionC2SPacket(
            PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK,
            targetBlock,
            direction
        ));

        if (swingHand.get()) player.swingHand(Hand.MAIN_HAND);
        else mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));

        if (switchMode.get() == SwitchMode.Silent) InvUtils.swapBack();
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get() || targetBlock == null) return;
        event.renderer.box(targetBlock, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
    }

    public enum SwitchMode {
        Normal,
        Silent
    }
}
