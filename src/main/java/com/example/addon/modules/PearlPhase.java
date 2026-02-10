package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;

public class PearlPhase extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> silentSwitch = sgGeneral.add(new BoolSetting.Builder()
        .name("静默切换")
        .description("静默切换物品")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> offsetY = sgGeneral.add(new DoubleSetting.Builder()
        .name("Y轴偏移")
        .description("投掷高度偏移")
        .defaultValue(-1.5)
        .min(-5)
        .max(5)
        .build()
    );

    private final Setting<Double> distance = sgGeneral.add(new DoubleSetting.Builder()
        .name("投掷距离")
        .description("投掷距离")
        .defaultValue(3.0)
        .min(1)
        .max(10)
        .build()
    );

    private boolean active = false;
    private int originalSlot = -1;

    public PearlPhase() {
        super(AddonTemplate.CATEGORY, "简易珍珠穿墙", "简单的珍珠穿墙模块");
    }

    @Override
    public void onActivate() {
        active = false;
        originalSlot = mc.player.getInventory().selectedSlot;
    }

    @Override
    public void onDeactivate() {
        if (silentSwitch.get() && originalSlot != -1) {
            InvUtils.swapBack();
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        // 查找末影珍珠
        FindItemResult pearl = silentSwitch.get()
            ? InvUtils.findInHotbar(Items.ENDER_PEARL)
            : InvUtils.find(Items.ENDER_PEARL);

        if (!pearl.found()) {
            error("没有末影珍珠");
            toggle();
            return;
        }

        if (!active) {
            active = true;

            // 切换到珍珠
            if (silentSwitch.get()) {
                InvUtils.swap(pearl.slot(), true);
            } else {
                mc.player.getInventory().selectedSlot = pearl.slot();
            }

            // 计算投掷方向
            Vec3d lookVec = mc.player.getRotationVec(1.0f);
            Vec3d targetPos = new Vec3d(
                mc.player.getX() + lookVec.x * distance.get(),
                mc.player.getY() + offsetY.get(),
                mc.player.getZ() + lookVec.z * distance.get()
            );

            // 计算需要看向的角度
            Vec3d eyesPos = mc.player.getEyePos();
            double diffX = targetPos.x - eyesPos.x;
            double diffY = targetPos.y - eyesPos.y;
            double diffZ = targetPos.z - eyesPos.z;
            double diffXZ = Math.sqrt(diffX * diffX + diffZ * diffZ);

            float yaw = (float) Math.toDegrees(Math.atan2(diffZ, diffX)) - 90f;
            float pitch = (float) -Math.toDegrees(Math.atan2(diffY, diffXZ));

            // 设置视角
            mc.player.setYaw(yaw);
            mc.player.setPitch(pitch);

            // 投掷珍珠
            if (mc.interactionManager != null) {
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            }

            mc.player.swingHand(Hand.MAIN_HAND);
            mc.player.networkHandler.sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));

            // 恢复物品栏
            if (silentSwitch.get()) {
                InvUtils.swapBack();
            } else {
                mc.player.getInventory().selectedSlot = originalSlot;
            }

            toggle(); // 自动关闭
        }
    }
}
