/*
 * PacketMineModule.java
 * Meteor 客户端模块：多模式发包挖掘模板（适配 Meteor 0.5.8 / MC 1.21.1）
 * - 提供多种发包挖掘逻辑：Classic START/STOP 与 Phase (分段/阶段化)
 * - 可配置等待 tick、分段数量、是否自动换工具、发包时是否旋转、是否随机化间隔等
 *
 * 注意：本模板着重展示实现思路与设置项，部分 API 名称和工具方法可能根据 Meteor 版本/映射不同需要小幅调整（例如 RotationManager、InvUtils 的方法名）。
 * 请在你的开发环境中根据实际 API 做小范围适配。
 */

package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.item.Items;

public class PacketMineModule extends Module {
    public enum Mode {
        CLASSIC,
        PHASE
    }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // 设置项（中文名与描述）
    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("模式")
        .description("发包挖掘模式：CLASSIC (START/STOP) 或 PHASE (分段/阶段化)")
        .defaultValue(Mode.CLASSIC)
        .build()
    );

    private final Setting<Integer> classicWait = sgGeneral.add(new IntSetting.Builder()
        .name("经典等待(tick)")
        .description("Classic 模式：从 START 到 STOP 间等待的 tick 数")
        .defaultValue(2)
        .min(0)
        .max(20)
        .build()
    );

    private final Setting<Integer> phaseStages = sgGeneral.add(new IntSetting.Builder()
        .name("分段数量")
        .description("Phase 模式：分段数量（例如 3 表示 START -> stage1 -> stage2 -> STOP）")
        .defaultValue(3)
        .min(2)
        .max(10)
        .build()
    );

    private final Setting<Integer> phaseTotalTicks = sgGeneral.add(new IntSetting.Builder()
        .name("阶段总耗时(tick)")
        .description("Phase 模式：总耗时（tick），会在各阶段内均摊）")
        .defaultValue(6)
        .min(1)
        .max(200)
        .build()
    );

    private final Setting<Boolean> autoTool = sgGeneral.add(new BoolSetting.Builder()
        .name("自动换工具")
        .description("是否自动切换到合适的挖掘工具（例如镐对石头）")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("发包旋转")
        .description("发包前是否发送 Look 包（只是告诉服务器你面向目标，但客户端视角不变）")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> randomize = sgGeneral.add(new BoolSetting.Builder()
        .name("随机化延迟")
        .description("是否对等待 tick 添加小量随机化，模拟更自然行为")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> randomRange = sgGeneral.add(new IntSetting.Builder()
        .name("随机范围(tick)")
        .description("随机化范围（tick），实际等待 = 基础等待 +/- 随机值")
        .defaultValue(1)
        .min(0)
        .max(5)
        .build()
    );

    private BlockPos currentTarget = null;
    private int tickCounter = 0;
    private int phaseIndex = 0;

    public PacketMineModule() {
        super(AddonTemplate.CATEGORY, "packet-mine", "多模式发包挖掘模板：Classic 与 Phase，可配置化。注释为中文。");
    }

    @Override
    public void onActivate() {
        currentTarget = null;
        tickCounter = 0;
        phaseIndex = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        BlockPos target = mc.player.getBlockPos().down();

        if (!target.equals(currentTarget)) {
            currentTarget = target;
            tickCounter = 0;
            phaseIndex = 0;
        }

        if (currentTarget == null) return;

        switch (mode.get()) {
            case CLASSIC -> handleClassic();
            case PHASE -> handlePhase();
        }

        tickCounter++;
    }

    private void handleClassic() {
        int waitTicks = classicWait.get();
        if (randomize.get()) waitTicks += getRandomOffset(randomRange.get());
        if (waitTicks < 0) waitTicks = 0;

        if (tickCounter == 0) {
            ensureTool();
            sendLookPacket(currentTarget);
            sendStart(currentTarget);
        }

        if (tickCounter >= waitTicks) {
            sendStop(currentTarget);
            tickCounter = 0;
        }
    }

    private void handlePhase() {
        int stages = phaseStages.get();
        int total = phaseTotalTicks.get();
        if (stages < 2) stages = 2;
        if (randomize.get()) {
            total += getRandomOffset(randomRange.get());
            if (total < stages) total = stages;
        }

        int ticksPerStage = Math.max(1, total / stages);

        if (phaseIndex == 0 && tickCounter == 0) {
            ensureTool();
            sendLookPacket(currentTarget);
            sendStart(currentTarget);
        }

        if (tickCounter >= ticksPerStage) {
            phaseIndex++;
            tickCounter = 0;
            if (phaseIndex >= stages) {
                sendStop(currentTarget);
                phaseIndex = 0;
                tickCounter = 0;
            } else {
                sendAnimationSwing();
            }
        }
    }

    private void ensureTool() {
        if (!autoTool.get()) return;

        FindItemResult pick = InvUtils.findInHotbar(Items.NETHERITE_PICKAXE);
        if (!pick.found()) pick = InvUtils.findInHotbar(Items.DIAMOND_PICKAXE);
        if (!pick.found()) pick = InvUtils.findInHotbar(Items.IRON_PICKAXE);

        if (pick.found()) InvUtils.swap(pick.slot(), false); // 第二个参数表示是否立即交换到主手
    }

    private void sendLookPacket(BlockPos pos) {
        if (!rotate.get() || pos == null) return;

        double dx = pos.getX() + 0.5 - mc.player.getX();
        double dz = pos.getZ() + 0.5 - mc.player.getZ();
        double dy = pos.getY() + 0.5 - (mc.player.getY() + mc.player.getEyeHeight(mc.player.getPose()));
        double dist = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, dist));

        // Meteor 0.5.8 / 1.21.1 下使用 PlayerMoveC2SPacket.LookAndOnGround
        mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch, mc.player.isOnGround()));
    }

    private void sendStart(BlockPos pos) {
        mc.getNetworkHandler().sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.START_DESTROY_BLOCK, pos, Direction.UP));
    }

    private void sendStop(BlockPos pos) {
        mc.getNetworkHandler().sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK, pos, Direction.UP));
    }

    private void sendAnimationSwing() {
        mc.player.swingHand(mc.player.getActiveHand());
    }

    private int getRandomOffset(int range) {
        if (range <= 0) return 0;
        return (int) Math.round((Math.random() * 2 * range) - range);
    }
}
