package com.example.addon.modules;

import com.example.addon.TianyiAddon;
import com.example.addon.utils.player.InventoryUtil;
import com.example.addon.utils.player.EntityUtil;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;

public class ElytraQuickSwap extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<TriggerMode> triggerMode = sgGeneral.add(new EnumSetting.Builder<TriggerMode>()
        .name("触发模式").defaultValue(TriggerMode.DOUBLE_SPACE).build());

    private final Setting<Integer> doubleTapDelay = sgGeneral.add(new IntSetting.Builder()
        .name("双击延迟").defaultValue(300).min(100).max(500)
        .visible(() -> triggerMode.get() == TriggerMode.DOUBLE_SPACE).build());

    private final Setting<Boolean> autoRocket = sgGeneral.add(new BoolSetting.Builder()
        .name("自动火箭").defaultValue(true).build());

    private final Setting<Integer> rocketInterval = sgGeneral.add(new IntSetting.Builder()
        .name("火箭间隔").defaultValue(20).min(10).max(60).visible(autoRocket::get).build());

    private final Setting<Boolean> autoTakeoff = sgGeneral.add(new BoolSetting.Builder()
        .name("自动起飞").defaultValue(true).build());

    private final Setting<Boolean> autoEquipChestplateOnLand = sgGeneral.add(new BoolSetting.Builder()
        .name("落地自动穿甲").defaultValue(true).build());

    private final Setting<Boolean> disableSwapBack = sgGeneral.add(new BoolSetting.Builder()
        .name("关闭换回").defaultValue(true).build());

    private final Setting<Integer> swapDelay = sgGeneral.add(new IntSetting.Builder()
        .name("切换延迟").defaultValue(2).min(0).max(10).build());

    private enum TriggerMode { DOUBLE_SPACE, SINGLE_SPACE }

    private boolean hasElytraEquipped = false;
    private long lastSpaceTime = 0;
    private int rocketCooldown = 0;
    private int afterSwapDelay = 0;
    private ItemStack savedChestplate = null;
    private boolean wasFlyingLastTick = false;

    public ElytraQuickSwap() {
        super(TianyiAddon.CATEGORY, "飞行切换", "双击空格快速切换鞘翅和胸甲");
    }

    @Override
    public void onActivate() {
        hasElytraEquipped = false;
        rocketCooldown = 0;
        afterSwapDelay = 0;
        savedChestplate = null;
        wasFlyingLastTick = false;
    }

    @Override
    public void onDeactivate() {
        if (disableSwapBack.get() && hasElytraEquipped) {
            swapBackToChestplate();
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null) return;

        if (rocketCooldown > 0) rocketCooldown--;
        if (afterSwapDelay > 0) afterSwapDelay--;

        // 落地自动换胸甲
        if (autoEquipChestplateOnLand.get() && hasElytraEquipped) {
            boolean isCurrentlyFlying = mc.player.isFallFlying();
            if (wasFlyingLastTick && !isCurrentlyFlying) {
                swapBackToChestplate();
            }
            wasFlyingLastTick = isCurrentlyFlying;
        }

        // 飞行时自动使用火箭
        if (autoRocket.get() && hasElytraEquipped && mc.player.isFallFlying() && rocketCooldown == 0 && afterSwapDelay == 0) {
            useRocketInventorySwap();
            rocketCooldown = rocketInterval.get();
        }

        // 检测触发
        if (triggerMode.get() == TriggerMode.DOUBLE_SPACE) {
            if (mc.options.jumpKey.wasPressed()) {
                long currentTime = System.currentTimeMillis();
                if (currentTime - lastSpaceTime <= doubleTapDelay.get()) {
                    executeSwap();
                }
                lastSpaceTime = currentTime;
            }
        } else if (triggerMode.get() == TriggerMode.SINGLE_SPACE && mc.options.jumpKey.wasPressed()) {
            executeSwap();
        }
    }

    private void executeSwap() {
        if (afterSwapDelay > 0) return;
        if (hasElytraEquipped) {
            swapBackToChestplate();
        } else {
            equipElytra();
        }
    }

    private void equipElytra() {
        ItemStack currentArmor = mc.player.getInventory().getArmorStack(2);
        if (currentArmor != null && currentArmor.getItem() == Items.ELYTRA) {
            hasElytraEquipped = true;
            if (autoTakeoff.get()) sendTakeoffPacket();
            return;
        }

        int elytraSlot = InventoryUtil.findItemInventorySlot(Items.ELYTRA);
        if (elytraSlot == -1) return;

        ItemStack currentChestplate = mc.player.getInventory().getArmorStack(2);
        if (currentChestplate != null && !currentChestplate.isEmpty() && isChestplate(currentChestplate.getItem())) {
            savedChestplate = currentChestplate.copy();
        }

        boolean success = equipArmorViaSwap(elytraSlot, 2);
        if (success) {
            hasElytraEquipped = true;
            afterSwapDelay = swapDelay.get();
            if (autoTakeoff.get()) sendTakeoffPacket();
        }
    }

    private void swapBackToChestplate() {
        ItemStack currentArmor = mc.player.getInventory().getArmorStack(2);
        if (currentArmor != null && !currentArmor.isEmpty() && isChestplate(currentArmor.getItem())) {
            hasElytraEquipped = false;
            return;
        }

        int chestplateSlot = -1;
        if (savedChestplate != null && !savedChestplate.isEmpty()) {
            chestplateSlot = InventoryUtil.findItemInventorySlot(savedChestplate.getItem());
        }
        if (chestplateSlot == -1) {
            chestplateSlot = findBestChestplateInventory();
        }
        if (chestplateSlot == -1) return;

        boolean success = equipArmorViaSwap(chestplateSlot, 2);
        if (success) {
            hasElytraEquipped = false;
            afterSwapDelay = swapDelay.get();
        }
    }

    /**
     * ★ 修复：用三次 PICKUP 直接交换背包物品和护甲槽
     */
    private boolean equipArmorViaSwap(int itemSlot, int armorSlot) {
        if (mc.interactionManager == null || mc.player == null) return false;

        // 护甲槽在容器中的索引：0=鞋子, 1=裤子, 2=胸甲, 3=头盔
        int armorContainerSlot = 8 - armorSlot;

        // 1. 拿起背包里的鞘翅/胸甲
        mc.interactionManager.clickSlot(
            mc.player.currentScreenHandler.syncId,
            itemSlot,
            0,
            SlotActionType.PICKUP,
            mc.player
        );

        // 2. 放到护甲槽（同时拿起护甲槽里的物品）
        mc.interactionManager.clickSlot(
            mc.player.currentScreenHandler.syncId,
            armorContainerSlot,
            0,
            SlotActionType.PICKUP,
            mc.player
        );

        // 3. 把原来护甲槽的物品放回背包空位
        mc.interactionManager.clickSlot(
            mc.player.currentScreenHandler.syncId,
            itemSlot,
            0,
            SlotActionType.PICKUP,
            mc.player
        );

        EntityUtil.syncInventory();
        return true;
    }

    private void useRocketInventorySwap() {
        if (mc.interactionManager == null || mc.player == null) return;

        int rocketSlot = InventoryUtil.findItemInventorySlot(Items.FIREWORK_ROCKET);
        if (rocketSlot == -1) return;

        int originalHotbarSlot = mc.player.getInventory().selectedSlot;

        // 用 inventorySwap 把火箭放到当前手持槽再使用
        InventoryUtil.inventorySwap(rocketSlot, originalHotbarSlot);
        EntityUtil.syncInventory();

        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);

        // 换回原位
        InventoryUtil.inventorySwap(rocketSlot, originalHotbarSlot);
        EntityUtil.syncInventory();
    }

    private void sendTakeoffPacket() {
        if (mc.getNetworkHandler() == null) return;
        mc.getNetworkHandler().sendPacket(new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
    }

    private int findBestChestplateInventory() {
        int slot;
        if ((slot = InventoryUtil.findItemInventorySlot(Items.NETHERITE_CHESTPLATE)) != -1) return slot;
        if ((slot = InventoryUtil.findItemInventorySlot(Items.DIAMOND_CHESTPLATE)) != -1) return slot;
        if ((slot = InventoryUtil.findItemInventorySlot(Items.IRON_CHESTPLATE)) != -1) return slot;
        if ((slot = InventoryUtil.findItemInventorySlot(Items.GOLDEN_CHESTPLATE)) != -1) return slot;
        if ((slot = InventoryUtil.findItemInventorySlot(Items.CHAINMAIL_CHESTPLATE)) != -1) return slot;
        return InventoryUtil.findItemInventorySlot(Items.LEATHER_CHESTPLATE);
    }

    private boolean isChestplate(net.minecraft.item.Item item) {
        return item == Items.NETHERITE_CHESTPLATE ||
            item == Items.DIAMOND_CHESTPLATE ||
            item == Items.IRON_CHESTPLATE ||
            item == Items.GOLDEN_CHESTPLATE ||
            item == Items.CHAINMAIL_CHESTPLATE ||
            item == Items.LEATHER_CHESTPLATE;
    }
}
