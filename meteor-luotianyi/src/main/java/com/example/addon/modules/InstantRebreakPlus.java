//可以加一个选项，防止秒挖自己放置的方块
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
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;

public class InstantRebreakPlus extends Module {
    // 设置分组
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    // 秒挖延迟 Tick
    private final Setting<Integer> tickDelay = sgGeneral.add(new IntSetting.Builder()
        .name("延迟")
        .description("延迟多少 tick 后再次发包秒挖")
        .defaultValue(1)
        .min(0)
        .max(20)
        .build()
    );

    // 是否要求主手为镐子
    private final Setting<Boolean> onlyPick = sgGeneral.add(new BoolSetting.Builder()
        .name("手持镐时尝试秒挖")
        .description("只在手持镐时尝试秒挖")
        .defaultValue(true)
        .build()
    );

    // 是否旋转朝向方块
    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("旋转朝向方块进行秒挖")
        .description("旋转朝向方块进行秒挖")
        .defaultValue(true)
        .build()
    );

    // 是否发送挥手动作包
    private final Setting<Boolean> swingHand = sgGeneral.add(new BoolSetting.Builder()
        .name("挥手动作")
        .description("是否发送挥手动作包")
        .defaultValue(true)
        .build()
    );

    // 镐子切换模式：正常或静默
    private final Setting<SwitchMode> switchMode = sgGeneral.add(new EnumSetting.Builder<SwitchMode>()
        .name("切换模式")
        .description("Normal = 正常模式, Silent = 静默快速切换镐。")
        .defaultValue(SwitchMode.Silent)
        .build()
    );

    // 渲染设置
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

    // 记录目标方块和方向
    private BlockPos targetBlock;
    private Direction breakDirection;
    private int ticks;

    public InstantRebreakPlus() {
        super(AddonTemplate.CATEGORY, "欺骗秒挖", "只用 START+STOP 发包建立挖掘状态，秒挖完成");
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

        // 第一次挖掘只发 START 包，建立服务器挖掘状态
        mine(false);
    }

    // 每 Tick 检查是否满足秒挖条件
    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (targetBlock == null) return;

        ClientPlayerEntity player = mc.player;

        // 延迟 Tick 控制
        if (ticks < tickDelay.get()) {
            ticks++;
            return;
        }
        ticks = 0;

        // 判断是否可以秒挖
        if (!shouldMine(player, targetBlock)) return;

        // 发 STOP 包完成秒挖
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

    // 发包逻辑：START + STOP 实现秒挖
    private void mine(boolean done) {
        if (mc.player == null || targetBlock == null) return;

        FindItemResult pick = InvUtils.findInHotbar(item -> item.getItem() instanceof PickaxeItem);
        if (!pick.found()) return;

        // 静默切换或正常切换镐
        InvUtils.swap(pick.slot(), switchMode.get() == SwitchMode.Silent);

        // 旋转朝向方块
        if (rotate.get()) Rotations.rotate(Rotations.getYaw(targetBlock), Rotations.getPitch(targetBlock));

        // 获取破坏方向
        Direction direction = BlockUtils.getDirection(targetBlock);
        if (direction == null) direction = Direction.UP;

        // 发 START 包（建立挖掘状态）
        if (!done) {
            mc.getNetworkHandler().sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.START_DESTROY_BLOCK, targetBlock, direction));
        }

        // 发 STOP 包（完成秒挖）
        mc.getNetworkHandler().sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK, targetBlock, direction));

        // 挥手动作包
        if (swingHand.get()) {
            mc.player.swingHand(Hand.MAIN_HAND);
        } else {
            mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));
        }

        // 静默模式恢复手持
        if (switchMode.get() == SwitchMode.Silent) InvUtils.swapBack();
    }

    // 渲染目标方块
    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get() || targetBlock == null) return;
        event.renderer.box(targetBlock, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
    }

    // 枚举：切换模式
    public enum SwitchMode {
        Normal, Silent
    }
}
//模块原理：先正常挖一次，建立服务器挖掘状态 然后立即发送 START + STOP，服务器就认为你已经破坏了方块
// 模块 tick 检查 → 条件满足 → 发 STOP → 秒挖完成
// 先挖一次 → 秒挖逻辑
// 玩家触发 StartBreakingBlockEvent → 记录方块
// 模块 tick 循环 → 延迟 tick 后发送 STOP_DESTROY_BLOCK 包 → 秒挖完成添加注释
