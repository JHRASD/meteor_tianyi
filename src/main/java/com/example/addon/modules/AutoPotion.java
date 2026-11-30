package com.example.addon.modules;

import com.example.addon.Manager.RotationManager;
import com.example.addon.TianyiAddon;
import com.example.addon.utils.math.Timer;
import com.example.addon.utils.player.InventoryUtil;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;

public class AutoPotion extends Module {
    private final SettingGroup sgStrength = settings.createGroup("力量");
    private final SettingGroup sgResistance = settings.createGroup("神龟");

    private final Setting<Keybind> strengthKey = sgStrength.add(new KeybindSetting.Builder()
        .name("力量按键").defaultValue(Keybind.none()).build());
    private final Setting<Integer> strengthInterval = sgStrength.add(new IntSetting.Builder()
        .name("力量投掷间隔(ms)").defaultValue(500).min(100).max(3000).build());
    private final Setting<Boolean> removeTurtleFov = sgResistance.add(new BoolSetting.Builder()
        .name("移除神龟FOV效果").defaultValue(true).build());
    private final Setting<Keybind> resistanceKey = sgResistance.add(new KeybindSetting.Builder()
        .name("神龟按键").defaultValue(Keybind.none()).build());
    private final Setting<Integer> resistanceInterval = sgResistance.add(new IntSetting.Builder()
        .name("神龟投掷间隔(ms)").defaultValue(500).min(100).max(3000).build());

    private final Timer strengthTimer = new Timer();
    private final Timer resistanceTimer = new Timer();

    public AutoPotion() {
        super(TianyiAddon.CATEGORY, "一键药水", "一键喷药");
    }

    @Override
    public void onActivate() {
        strengthTimer.reset();
        resistanceTimer.reset();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        if (strengthKey.get().isPressed() && strengthTimer.passedMs(strengthInterval.get())) {
            handlePotion(StatusEffects.STRENGTH.value(), strengthTimer);
        }

        if (resistanceKey.get().isPressed() && resistanceTimer.passedMs(resistanceInterval.get())) {
            // 移除神龟带来的视角变窄效果
            if (removeTurtleFov.get() && mc.player.hasStatusEffect(StatusEffects.RESISTANCE)) {
                StatusEffectInstance effect = mc.player.getStatusEffect(StatusEffects.RESISTANCE);
                if (effect != null) {
                    try {
                        var field = StatusEffectInstance.class.getDeclaredField("showParticles");
                        field.setAccessible(true);
                        field.setBoolean(effect, false);
                    } catch (Exception ignored) {}
                }
            }
            handlePotion(StatusEffects.RESISTANCE.value(), resistanceTimer);
        }
    }

    private void handlePotion(StatusEffect effect, Timer timer) {
        // 1. 确保有对应药水可用
        int potionSlot = findPotionSlot(effect);
        if (potionSlot == -1) return;

        int oldSlot = mc.player.getInventory().selectedSlot;
        boolean needSwap = (oldSlot == potionSlot);

        // 2. 交换物品 (如果药水不在主手)
        if (!needSwap) {
            InventoryUtil.inventorySwap(potionSlot, oldSlot);
        }

        // 3. 强制视角向下 (通过交互旋转)
        RotationManager.fixYaw = mc.player.getYaw();
        RotationManager.fixPitch = 90.0f;

        // 4. 原版右键投掷
        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);

        // 5. 还原物品
        if (!needSwap) {
            InventoryUtil.inventorySwap(potionSlot, oldSlot);
        }

        timer.reset();
    }

    private int findPotionSlot(StatusEffect effect) {
        // 1. 找整个背包（包括快捷栏），只要包含目标效果的喷溅或滞留药水
        for (int i = 0; i < 45; i++) {
            ItemStack stack = InventoryUtil.getStackInSlot(i);
            if (stack == null || stack.isEmpty()) continue;
            if (stack.getItem() != Items.SPLASH_POTION && stack.getItem() != Items.LINGERING_POTION) continue;
            if (hasEffect(stack, effect)) return i;
        }
        return -1;
    }

    private boolean hasEffect(ItemStack stack, StatusEffect effect) {
        var contents = stack.get(DataComponentTypes.POTION_CONTENTS);
        if (contents == null) return false;
        for (StatusEffectInstance instance : contents.getEffects()) {
            if (instance.getEffectType().value() == effect) return true;
        }
        return false;
    }
}
