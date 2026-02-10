package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ElytraItem;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;

public class ElytraDurabilityFreeze extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> interval = sgGeneral.add(new IntSetting.Builder()
        .name("发包间隔")
        .description("每隔多少 tick 发送一次伪滑翔包")
        .defaultValue(2)
        .min(1)
        .sliderRange(1, 20)
        .build()
    );

    private final Setting<Integer> maxGlideTick = sgGeneral.add(new IntSetting.Builder()
        .name("最大滑翔 tick")
        .description("达到该 tick 数时触发滑翔重置，防止耐久扣除。建议 18 以下")
        .defaultValue(5)
        .min(1)
        .max(19)
        .sliderRange(1, 19)
        .build()
    );

    private final Setting<Boolean> onlyWithElytra = sgGeneral.add(new BoolSetting.Builder()
        .name("仅穿鞘翅触发")
        .description("仅在玩家穿戴鞘翅时才发送伪滑翔包")
        .defaultValue(true)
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
        .description("落地时自动关闭模块")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> autoEnableOnFly = sgGeneral.add(new BoolSetting.Builder()
        .name("起飞自动开启")
        .description("起飞时自动开启模块")
        .defaultValue(true)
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
    private boolean shouldSendPacket = true;
    private boolean wasFlying = false;

    public ElytraDurabilityFreeze() {
        super(AddonTemplate.CATEGORY, "鞘翅无限耐久", "自动循环重置滑翔，保持鞘翅耐久不掉");
    }

    @Override
    public void onActivate() {
        tickTimer = 0;
        glideTimer = 0;
        shouldSendPacket = true;
        wasFlying = false;
        if (mc.player != null) sendFlyingPacket();
        if (debug.get()) info("模块已激活");
    }

    @Override
    public void onDeactivate() {
        tickTimer = 0;
        glideTimer = 0;
        shouldSendPacket = false;
        wasFlying = false;
        if (debug.get()) info("模块已关闭");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        ClientPlayerEntity player = mc.player;

        // 起飞自动开启模块
        if (autoEnableOnFly.get() && !this.isActive() && player.isFallFlying()) {
            if (onlyWithElytra.get() && !(player.getInventory().armor.get(2).getItem() instanceof ElytraItem)) return;
            if (debug.get()) info("检测到起飞，自动开启模块");
            toggle();
            return;
        }

        if (!this.isActive()) return;

        // 仅穿鞘翅触发
        if (onlyWithElytra.get() && !(player.getInventory().armor.get(2).getItem() instanceof ElytraItem)) return;

        // 落地时暂停发包
        if (player.isOnGround()) {
            if (shouldSendPacket) {
                shouldSendPacket = false;
                if (debug.get()) info("玩家落地，暂停发包");
            }

            if (autoDisableOnLand.get()) {
                if (debug.get()) info("检测到落地，自动关闭模块");
                toggle();
            }

            return;
        } else {
            // 空中时恢复发包
            if (!shouldSendPacket) {
                shouldSendPacket = true;
                if (debug.get()) info("玩家起飞，恢复发包");
            }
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

        // 发包控制
        if (!shouldSendPacket) return;

        if (glideTimer >= maxGlideTick.get() || !player.isFallFlying()) {
            sendFlyingPacket();
            glideTimer = 0;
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
