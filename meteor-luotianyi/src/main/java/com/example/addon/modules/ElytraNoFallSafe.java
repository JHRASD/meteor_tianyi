package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;

public class ElytraNoFallSafe extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // ✅ 发包间隔设置（单位 tick）
    private final Setting<Integer> interval = sgGeneral.add(new IntSetting.Builder()
        .name("发包间隔")
        .description("每隔多少 tick 发送一次伪装飞行包。")
        .defaultValue(5)
        .min(1)
        .sliderRange(1, 20)
        .build()
    );

    // ✅ 仅在空中时工作
    private final Setting<Boolean> onlyAir = sgGeneral.add(new BoolSetting.Builder()
        .name("仅在空中工作")
        .description("仅在玩家离地时才持续伪装飞行状态。")
        .defaultValue(true)
        .build()
    );

    // ✅ 落地自动关闭
    private final Setting<Boolean> autoDisableOnLand = sgGeneral.add(new BoolSetting.Builder()
        .name("落地自动关闭")
        .description("当玩家重新接触地面时自动关闭模块。")
        .defaultValue(true)
        .build()
    );

    private int tickTimer = 0;

    public ElytraNoFallSafe() {
        super(Categories.Movement, "鞘翅免摔", "通过持续伪装飞行防止坠落伤害。");
    }

    @Override
    public void onActivate() {
        if (mc.player == null) return;
        tickTimer = 0;

        // 激活时立即发送一次伪装飞行包
        ClientPlayerEntity player = mc.player;
        mc.player.networkHandler.sendPacket(new ClientCommandC2SPacket(
            player, ClientCommandC2SPacket.Mode.START_FALL_FLYING
        ));
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        ClientPlayerEntity player = mc.player;

        // 若启用落地自动关闭功能，且玩家已着地
        if (autoDisableOnLand.get() && player.isOnGround()) {
            info("检测到落地，自动关闭鞘翅免摔。");
            toggle();
            return;
        }

        // 控制发包间隔
        tickTimer++;
        if (tickTimer < interval.get()) return;
        tickTimer = 0;

        // 若启用仅空中工作，且在地面上，则跳过发包
        if (onlyAir.get() && player.isOnGround()) return;

        // ✅ 持续伪装飞行状态
        mc.player.networkHandler.sendPacket(new ClientCommandC2SPacket(
            player, ClientCommandC2SPacket.Mode.START_FALL_FLYING
        ));
    }

    @Override
    public void onDeactivate() {
        tickTimer = 0;
    }
}
