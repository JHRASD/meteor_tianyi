package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action;

import static com.example.addon.modules.BoatFly.MOVEMENT_CATEGORY;

public class GhostBlockUtil extends Module {
    private final MinecraftClient mc = MinecraftClient.getInstance();

    // Settings group
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // 攀爬步进高度
    private final Setting<Double> step = sgGeneral.add(new DoubleSetting.Builder()
        .name("攀爬的高度步进")
        .description("每次攀爬的高度步进。")
        .defaultValue(1.0)
        .min(0.5)
        .max(3.0)
        .build()
    );

    // 攀爬冷却
    private final Setting<Integer> cooldownTicks = sgGeneral.add(new IntSetting.Builder()
        .name("攀爬模式的冷却")
        .description("攀爬模式的冷却 tick。")
        .defaultValue(2)
        .min(1)
        .max(20)
        .build()
    );

    // 弹射连发次数
    private final Setting<Integer> burst = sgGeneral.add(new IntSetting.Builder()
        .name("弹射模式每次连发的包数")
        .description("弹射模式每次连发的包数。")
        .defaultValue(6)
        .min(1)
        .max(20)
        .build()
    );

    // 弹射高度上限
    private final Setting<Double> maxHeight = sgGeneral.add(new DoubleSetting.Builder()
        .name("弹射模式的最大高度")
        .description("弹射模式的最大高度。")
        .defaultValue(58.0)
        .min(10.0)
        .max(100.0)
        .build()
    );

    // 模式开关
    private final Setting<Boolean> climbMode = sgGeneral.add(new BoolSetting.Builder()
        .name("启用攀爬模式")
        .description("启用攀爬模式。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> launchMode = sgGeneral.add(new BoolSetting.Builder()
        .name("启用弹射模式")
        .description("启用弹射模式。")
        .defaultValue(false)
        .build()
    );

    // 状态追踪
    private boolean inDesync = false;
    private double lastServerY = Double.NaN;
    private int cd;

    public GhostBlockUtil() {
        super(AddonTemplate.CATEGORY,  "弹射", "整合模块：攀爬、弹射、分离态检测、无伤坠落。");
    }

    @Override
    public void onActivate() {
        cd = 0;
        inDesync = false;
    }

    // Tick事件：攀爬/弹射逻辑
    @EventHandler
    private void onTick(TickEvent.Post e) {
        if (mc.player == null || mc.world == null) return;
        if (!(mc.crosshairTarget instanceof BlockHitResult bhr)) return;

        // 攀爬模式
        if (climbMode.get() && cd <= 0) {
            sendComboPackets(bhr);
            mc.player.setPosition(mc.player.getX(), mc.player.getY() + step.get(), mc.player.getZ());
            cd = cooldownTicks.get();
        } else if (cd > 0) cd--;

        // 弹射模式
        if (launchMode.get()) {
            double baseY = mc.player.getY();
            for (int i = 0; i < burst.get(); i++) {
                sendComboPackets(bhr);
                mc.player.setPosition(mc.player.getX(), mc.player.getY() + 0.5, mc.player.getZ());
                if (mc.player.getY() - baseY >= maxHeight.get()) break;
            }
        }
    }

    // 分离态检测
    @EventHandler
    private void onReceivePos(PacketEvent.Receive e) {
        if (e.packet instanceof PlayerPositionLookS2CPacket p) {
            lastServerY = p.getY();
            double clientY = mc.player != null ? mc.player.getY() : lastServerY;
            inDesync = Math.abs(clientY - lastServerY) >= 1.0;
        }
    }

    // 无伤坠落维持
    @EventHandler
    private void onReceiveDamage(PacketEvent.Receive e) {
        if (!(e.packet instanceof EntityDamageS2CPacket dmg)) return;
        if (mc.player == null) return;
        if (dmg.entityId() != mc.player.getId()) return;

        if (inDesync && mc.crosshairTarget instanceof BlockHitResult bhr) {
            sendComboPackets(bhr); // 在伤害同步前刷新幽灵方块
        }
    }

    // 发包组合：副手切换 + 右键交互 + 挥手
    private void sendComboPackets(BlockHitResult bhr) {
        // 副手切换
        mc.player.networkHandler.sendPacket(new PlayerActionC2SPacket(Action.SWAP_ITEM_WITH_OFFHAND, bhr.getBlockPos(), bhr.getSide()));
        // 右键交互
        mc.player.networkHandler.sendPacket(new PlayerInteractBlockC2SPacket(Hand.MAIN_HAND, bhr, 0));
        // 挥手
        mc.player.networkHandler.sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));
    }
}
