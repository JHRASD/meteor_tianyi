package com.example.addon.modules;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;

/**
 * 【InfiniteElytraFly 鞘翅无限耐久】
 *
 * 原理：
 * - 服务器在玩家滑翔时间 ≥20 tick 时才扣鞘翅耐久；
 * - 本模块通过发包周期性重置滑翔时间，使服务器认为玩家从未滑翔满 20 tick；
 * - 用户可设置最大滑翔 tick，当临近耐久消耗时自动重置滑翔；
 * - 循环发包保持无限耐久。
 */
public class ElytraDurabilityFreeze extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // 发包间隔（tick）
    private final Setting<Integer> interval = sgGeneral.add(new IntSetting.Builder()
        .name("发包间隔")
        .description("每隔多少 tick 发送一次伪滑翔包")
        .defaultValue(2)
        .min(1)
        .sliderRange(1, 20)
        .build()
    );

    // 最大滑翔 tick
    private final Setting<Integer> maxGlideTick = sgGeneral.add(new IntSetting.Builder()
        .name("最大滑翔 tick")
        .description("达到该 tick 数时触发滑翔重置，防止耐久扣除。建议 18 以下")
        .defaultValue(5)
        .min(1)
        .max(19)
        .sliderRange(1, 19)
        .build()
    );

    private final Setting<Boolean> onlyAir = sgGeneral.add(new BoolSetting.Builder()
        .name("仅空中")
        .description("仅在空中发送伪滑翔包")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoDisableOnLand = sgGeneral.add(new BoolSetting.Builder()
        .name("落地自动关闭")
        .description("落地时自动关闭模块，建议关闭")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> debug = sgGeneral.add(new BoolSetting.Builder()
        .name("调试信息")
        .description("显示当前滑翔 tick 与发包状态")
        .defaultValue(false)
        .build()
    );

    private int tickTimer = 0;
    private int glideTimer = 0;

    public ElytraDurabilityFreeze() {
        super(Categories.Movement, "鞘翅无限耐久", "自动循环重置滑翔，保持鞘翅耐久不掉");
    }

    @Override
    public void onActivate() {
        tickTimer = 0;
        glideTimer = 0;
        if (mc.player != null) sendFlyingPacket();
        if (debug.get()) info("模块已激活");
    }

    @Override
    public void onDeactivate() {
        tickTimer = 0;
        glideTimer = 0;
        if (debug.get()) info("模块已关闭");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        ClientPlayerEntity player = mc.player;

        // 自动关闭
        if (autoDisableOnLand.get() && player.isOnGround()) {
            if (debug.get()) info("检测到落地，自动关闭模块");
            toggle();
            return;
        }

        // 更新滑翔 tick
        if (player.isFallFlying()) {
            glideTimer++;
        } else {
            glideTimer = 0;
        }

        // 发包间隔控制
        tickTimer++;
        if (tickTimer < interval.get()) return;
        tickTimer = 0;

        // 仅空中触发
        if (onlyAir.get() && player.isOnGround()) return;

        // 当滑翔 tick 临近最大值时重置滑翔
        if (glideTimer >= maxGlideTick.get() || !player.isFallFlying()) {
            sendFlyingPacket();
            glideTimer = 0; // 重置滑翔计时
            if (debug.get()) info("发送伪滑翔包，滑翔计时已重置");
        }
    }

    private void sendFlyingPacket() {
        if (mc.player == null) return;
        mc.player.networkHandler.sendPacket(new ClientCommandC2SPacket(
            mc.player,
            ClientCommandC2SPacket.Mode.START_FALL_FLYING
        ));
    }
}
