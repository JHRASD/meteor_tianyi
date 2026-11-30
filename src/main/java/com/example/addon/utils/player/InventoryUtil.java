package com.example.addon.utils.player;

import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.slot.SlotActionType;

import java.util.Set;

import static meteordevelopment.meteorclient.MeteorClient.mc;

public class InventoryUtil {
    static int lastSlot = -1;
    static int lastSelect = -1;

    /**
     * 获取玩家装备上指定附魔的最高等级。
     */
    public static int getEquipmentLevel(PlayerEntity player, RegistryKey<Enchantment> enchantmentKey) {
        int maxLevel = 0;
        for (ItemStack stack : player.getArmorItems()) {
            if (!stack.isEmpty()) {
                int level = getEnchantmentLevel(stack, enchantmentKey);
                if (level > maxLevel) {
                    maxLevel = level;
                }
            }
        }
        return maxLevel;
    }

    /**
     * 获取物品栈上指定附魔的等级。
     */
    public static int getEnchantmentLevel(ItemStack itemStack, RegistryKey<Enchantment> enchantment) {
        if (itemStack.isEmpty()) return 0;
        Object2IntMap<RegistryEntry<Enchantment>> itemEnchantments = new Object2IntArrayMap<>();
        getEnchantments(itemStack, itemEnchantments);
        return getEnchantmentLevel(itemEnchantments, enchantment);
    }

    /**
     * 从附魔映射中获取指定附魔的等级。
     */
    public static int getEnchantmentLevel(Object2IntMap<RegistryEntry<Enchantment>> itemEnchantments, RegistryKey<Enchantment> enchantment) {
        for (Object2IntMap.Entry<RegistryEntry<Enchantment>> entry : Object2IntMaps.fastIterable(itemEnchantments)) {
            if (entry.getKey().matchesKey(enchantment)) return entry.getIntValue();
        }
        return 0;
    }

    /**
     * 将物品栈上的所有附魔填入提供的映射中。
     */
    public static void getEnchantments(ItemStack itemStack, Object2IntMap<RegistryEntry<Enchantment>> enchantments) {
        enchantments.clear();
        if (!itemStack.isEmpty()) {
            Set<Object2IntMap.Entry<RegistryEntry<Enchantment>>> itemEnchantments = itemStack.getItem() == Items.ENCHANTED_BOOK
                    ? itemStack.getOrDefault(DataComponentTypes.STORED_ENCHANTMENTS, ItemEnchantmentsComponent.DEFAULT).getEnchantmentEntries()
                    : itemStack.getEnchantments().getEnchantmentEntries();

            for (Object2IntMap.Entry<RegistryEntry<Enchantment>> entry : itemEnchantments) {
                enchantments.put(entry.getKey(), entry.getIntValue());
            }
        }
    }

    /**
     * 在两个槽位之间交换物品（SWAP 动作），并记录状态以实现快速连续交换。
     * 用于在不改变选中槽的情况下将物品换到手中。
     */
    public static void inventorySwap(int slot, int selectedSlot) {
        if (slot == lastSlot) {
            switchToSlot(lastSelect);
            lastSlot = -1;
            lastSelect = -1;
            return;
        }
        if (slot - 36 == selectedSlot) return;
        if (slot - 36 >= 0) {
            lastSlot = slot;
            lastSelect = selectedSlot;
            switchToSlot(slot - 36);
            return;
        }
        mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, slot, selectedSlot, SlotActionType.SWAP, mc.player);
    }

    /**
     * 查找指定物品在完整背包（含热键栏）中的第一个槽位。
     * @return 槽位索引，0-44；未找到返回 -1
     */

    public static int findItemInventorySlot(Item item) {
        for (int i = 0; i < 36; ++i) {  // 只搜热键栏+背包，排除盔甲/副手
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.getItem() == item) return i < 9 ? i + 36 : i;
        }
        return -1;
    }

    /**
     * 获取指定槽位的物品栈。
     */
    public static ItemStack getStackInSlot(int i) {
        return mc.player.getInventory().getStack(i);
    }

    /**
     * 切换选中槽到指定索引，并发送更新包。
     */
    public static void switchToSlot(int slot) {
        mc.player.getInventory().selectedSlot = slot;
        sendPacket(new UpdateSelectedSlotC2SPacket(slot));
    }

    /**
     * 在热键栏中查找指定物品的第一个槽位。
     * @return 槽位索引（0-8），-1 表示未找到
     */
    public static int findItem(Item input) {
        for (int i = 0; i < 9; ++i) {
            Item item = getStackInSlot(i).getItem();
            if (Item.getRawId(item) == Item.getRawId(input)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 在热键栏中查找第一个匹配指定类（物品类或方块类）的槽位。
     * @param clazz 要匹配的类（如 BlockItem.class 或具体方块类）
     * @return 槽位索引，-1 表示未找到
     */
    public static int findClass(Class clazz) {
        for (int i = 0; i < 9; ++i) {
            ItemStack stack = getStackInSlot(i);
            if (stack == ItemStack.EMPTY) continue;
            if (clazz.isInstance(stack.getItem())) {
                return i;
            }
            if (!(stack.getItem() instanceof BlockItem) || !clazz.isInstance(((BlockItem) stack.getItem()).getBlock()))
                continue;
            return i;
        }
        return -1;
    }

    /**
     * 发送任意网络包。
     */
    public static void sendPacket(Packet<?> packet) {
        mc.getNetworkHandler().sendPacket(packet);
    }
}
/**
 * 物品栏工具类，提供物品搜索、切换、附魔等级获取等功能。
 * 绕过原理：通过发包切换物品（UpdateSelectedSlotC2SPacket）模拟正常玩家操作，
 * inventorySwap 实现快速交换而不改变选中槽，适用于 Grim 等反作弊。
 */

