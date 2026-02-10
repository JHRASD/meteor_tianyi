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
import net.minecraft.block.Block;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;

public class InstantRebreakPlus extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Integer> tickDelay = sgGeneral.add(new IntSetting.Builder()
        .name("延迟")
        .description("延迟多少 tick 后再次发包秒挖")
        .defaultValue(1)
        .min(0)
        .max(20)
        .build()
    );

    private final Setting<Boolean> onlyPick = sgGeneral.add(new BoolSetting.Builder()
        .name("手持镐时尝试秒挖")
        .description("只在手持镐时尝试秒挖")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("旋转朝向方块进行秒挖")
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
        .description("Normal = 正常模式, Silent = 静默快速切换镐。")
        .defaultValue(SwitchMode.Silent)
        .build()
    );

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("渲染")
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

    public InstantRebreakPlus() {
        super(AddonTemplate.CATEGORY, "欺骗秒挖", "通过真实挖掘建立状态，随后秒挖同类方块");
    }

    @Override
    public void onActivate() {
        ticks = 0;
        targetBlock = null;
        breakDirection = null;
    }

    // 玩家开始挖方块时触发，记录目标方块
    @EventHandler
    private void onStartBreakingBlock(StartBreakingBlockEvent event) {
        targetBlock = event.blockPos;
        breakDirection = event.direction;

        // 第一次挖掘，服务端才建立状态

        // 查找镐
        FindItemResult pick = InvUtils.findInHotbar(item -> item.getItem() instanceof PickaxeItem);
        if (!pick.found()) return;

        // 切换到镐（Silent 模式支持）
        boolean silent = switchMode.get() == SwitchMode.Silent;
        InvUtils.swap(pick.slot(), silent);

// 修复后的正确代码 - 直接替换你的发送START包部分
        if (mc.crosshairTarget instanceof BlockHitResult) {
            BlockHitResult hitResult = (BlockHitResult) mc.crosshairTarget;
            BlockPos targetBlock = hitResult.getBlockPos();
            Direction breakDirection = hitResult.getSide(); // 关键修复：从射线检测获取正确方向

            // 发送 START_DESTROY_BLOCK 包，建立服务端挖掘状态
            mc.getNetworkHandler().sendPacket(new PlayerActionC2SPacket(
                PlayerActionC2SPacket.Action.START_DESTROY_BLOCK,
                targetBlock,
                breakDirection  // 现在使用正确的方向
            ));
        }


        // 挥手动画（可选）
        if (swingHand.get()) {
            mc.player.swingHand(Hand.MAIN_HAND);
        } else {
            mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));
        }

        // 恢复工具栏（Silent 模式）
        if (silent) InvUtils.swapBack();
    }

    // 每 Tick 检查是否满足秒挖条件
    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (targetBlock == null) return;

        ClientPlayerEntity player = mc.player;

        if (ticks < tickDelay.get()) {
            ticks++;
            return;
        }
        ticks = 0;

        if (!shouldMine(player, targetBlock)) return;

        mine(true);
    }

    // 判断是否满足秒挖条件
    private boolean shouldMine(ClientPlayerEntity player, BlockPos pos) {
        Block block = mc.world.getBlockState(pos).getBlock();
        if (block == null || mc.world.getBlockState(pos).isAir()) return false;
        if (!BlockUtils.canBreak(pos)) return false;

        if (onlyPick.get()) {
            if (switchMode.get() == SwitchMode.Silent) {
                FindItemResult pickHotbar = InvUtils.findInHotbar(item -> item.getItem() instanceof PickaxeItem);
                if (!pickHotbar.found()) return false;
            } else {
                ItemStack stack = player.getMainHandStack();
                if (!(stack.getItem() instanceof PickaxeItem)) return false;
            }
        }

        return true;
    }

    // 发 STOP 包完成秒挖
    private void mine(boolean done) {
        if (mc.player == null || targetBlock == null) return;

        FindItemResult pick = InvUtils.findInHotbar(item -> item.getItem() instanceof PickaxeItem);
        if (!pick.found()) return;

        InvUtils.swap(pick.slot(), switchMode.get() == SwitchMode.Silent);

        // 修复锁头问题：远离方块或方块消失时不旋转
        if (rotate.get()) {
            double distance = mc.player.getPos().distanceTo(targetBlock.toCenterPos());
            if (distance < 6 && !mc.world.getBlockState(targetBlock).isAir()) {
                Rotations.rotate(Rotations.getYaw(targetBlock), Rotations.getPitch(targetBlock));
            }
        }

        Direction direction = BlockUtils.getDirection(targetBlock);
        if (direction == null) direction = Direction.UP;

        if (done) {
            mc.getNetworkHandler().sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK, targetBlock, direction));
        }

        if (swingHand.get()) {
            mc.player.swingHand(Hand.MAIN_HAND);
        } else {
            mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));
        }

        if (switchMode.get() == SwitchMode.Silent) InvUtils.swapBack();
    }

    // 渲染目标方块
    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get() || targetBlock == null) return;
        event.renderer.box(targetBlock, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
    }

    public enum SwitchMode {
        Normal, Silent
    }
}
