package com.example.addon.modules;

import com.example.addon.Manager.RotationManager;
import com.example.addon.TianyiAddon;
import com.example.addon.events.impl.RotationEvent;
import com.example.addon.utils.math.Timer;
import com.example.addon.utils.player.EntityUtil;
import com.example.addon.utils.player.InventoryUtil;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;

public class AutoMend extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> rotation = sgGeneral.add(new BoolSetting.Builder()
        .name("旋转").defaultValue(true).build());
    private final Setting<Integer> throwInterval = sgGeneral.add(new IntSetting.Builder()
        .name("投掷间隔(ms)").defaultValue(60).min(20).max(500).build());
    private final Setting<Boolean> onlyOnGround = sgGeneral.add(new BoolSetting.Builder()
        .name("仅地面").defaultValue(true).build());
    private final Setting<Boolean> pauseOnUse = sgGeneral.add(new BoolSetting.Builder()
        .name("使用时暂停").defaultValue(true).build());
    private final Setting<Boolean> inventorySwap = sgGeneral.add(new BoolSetting.Builder()
        .name("物品栏切换").defaultValue(true).build());
    private final Setting<Boolean> autoDisable = sgGeneral.add(new BoolSetting.Builder()
        .name("自动关闭").defaultValue(true).build());

    private final Timer throwTimer = new Timer();
    private boolean throwing = false;

    public AutoMend() {
        super(TianyiAddon.CATEGORY, "修装备", "自动经验修补");
        // ★ 注册旋转回调，与 KillAura 一致
        RotationManager.INSTANCE.on(RotationEvent.class, this::onRotate);
    }

    private void onRotate(RotationEvent event) {
        if (!isActive() || !rotation.get()) return;
        // 低头看向脚下方向（pitch 接近 90 度）
        event.setRotation(mc.player.getYaw(), 88f, 0.4f, 100f);
    }

    @Override
    public void onActivate() {
        throwTimer.reset();
        throwing = false;
    }

    @Override
    public void onDeactivate() {
        throwing = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        if (onlyOnGround.get() && !mc.player.isOnGround()) return;
        if (pauseOnUse.get() && mc.player.isUsingItem()) return;

        throwing = needsRepair();
        if (!throwing) {
            if (autoDisable.get()) toggle();
            return;
        }

        if (!throwTimer.passedMs(throwInterval.get())) return;

        throwXpBottle();
        throwTimer.reset();
    }

    private boolean needsRepair() {
        for (ItemStack armor : mc.player.getInventory().armor) {
            if (armor.isEmpty() || !hasMending(armor)) continue;
            if (armor.isDamaged()) return true;
        }
        return false;
    }

    private void throwXpBottle() {
        int xpSlot = findExpSlot();
        if (xpSlot == -1) return;

        int oldSlot = mc.player.getInventory().selectedSlot;

        if (inventorySwap.get() && xpSlot >= 9 && xpSlot <= 44) {
            InventoryUtil.inventorySwap(xpSlot, oldSlot);
        } else {
            InventoryUtil.switchToSlot(xpSlot);
        }

        // 投掷经验瓶（旋转由 onRotate 回调自动处理）
        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
        mc.player.swingHand(Hand.MAIN_HAND);

        if (inventorySwap.get() && xpSlot >= 9 && xpSlot <= 44) {
            InventoryUtil.inventorySwap(xpSlot, oldSlot);
            EntityUtil.syncInventory();
        } else {
            InventoryUtil.switchToSlot(oldSlot);
        }
    }

    private int findExpSlot() {
        if (mc.player.getMainHandStack().getItem() == Items.EXPERIENCE_BOTTLE) {
            return mc.player.getInventory().selectedSlot;
        }
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).getItem() == Items.EXPERIENCE_BOTTLE) return i;
        }
        if (inventorySwap.get()) {
            return InventoryUtil.findItemInventorySlot(Items.EXPERIENCE_BOTTLE.asItem());
        }
        return -1;
    }

    private boolean hasMending(ItemStack stack) {
        return InventoryUtil.getEnchantmentLevel(stack, Enchantments.MENDING) > 0;
    }

    @Override
    public String getInfoString() {
        return throwing ? "修补中" : null;
    }
}
