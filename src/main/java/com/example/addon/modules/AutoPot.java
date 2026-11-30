package com.example.addon.modules;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.*;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;

import static meteordevelopment.meteorclient.MeteorClient.mc;

public class AutoPot extends Module {
    // ====================== CamUtils 功能整合 (开始) ======================
    private final ArrayList<Module> camInUse = new ArrayList<>();
    private float camYaw, camPitch, camPrevYaw, camPrevPitch;

    private void camChangeLookDirection(double deltaX, double deltaY) {
        camPrevYaw = camYaw;
        camPrevPitch = camPitch;
        camYaw += deltaX;
        camPitch += deltaY;
        camPitch = MathHelper.clamp(camPitch, -90, 90);
    }

    private void camAdd() {
        if (!camInUse.contains(this)) {
            if (!camIsUsing()) {
                camYaw = mc.player.getYaw();
                camPitch = mc.player.getPitch();
            }
            camInUse.add(this);
        }
    }

    private void camRem() {
        if (camInUse.remove(this) && !camIsUsing()) {
            mc.player.setYaw(camYaw);
            mc.player.setPitch(camPitch);
        }
    }

    private boolean camIsUsing() {
        return !camInUse.isEmpty();
    }

    private float camYaw() {
        if (camIsUsing()) return (float) camGetYaw(0);
        else return mc.player.getYaw();
    }

    private float camPitch() {
        if (camIsUsing()) return camPitch % 360;
        else return mc.player.getPitch();
    }

    private double camGetYaw(float tickDelta) {
        return MathHelper.lerp(tickDelta, camPrevYaw, camYaw);
    }

    private double camGetPitch(float tickDelta) {
        return MathHelper.lerp(tickDelta, camPrevPitch, camPitch);
    }

    private void camUpdateYaw() {
        mc.player.setYaw(camYaw);
    }

    private void camUpdatePitch() {
        mc.player.setPitch(camPitch);
    }
    // ====================== CamUtils 功能整合 (结束) ======================

    // ====================== 模块设置 ======================
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> onlyGround = sgGeneral.add(new BoolSetting.Builder()
        .name("仅在地面使用")
        .description("只有站在地面上时才使用药水")
        .defaultValue(true)
        .build());

    private final Setting<Keybind> resistanceKey = sgGeneral.add(new KeybindSetting.Builder()
        .name("神龟药水按键")
        .description("使用神龟药水（抗性提升）的按键")
        .defaultValue(Keybind.none())
        .build());

    private final Setting<Keybind> strengthKey = sgGeneral.add(new KeybindSetting.Builder()
        .name("力量药水按键")
        .description("使用力量药水的按键")
        .defaultValue(Keybind.none())
        .build());

    private final Setting<Integer> cooldown = sgGeneral.add(new IntSetting.Builder()
        .name("冷却时间")
        .description("使用药水的冷却时间（刻，20刻=1秒）")
        .defaultValue(40)
        .range(20, 200)
        .sliderRange(20, 100)
        .build());

    private final Setting<Boolean> silentSwap = sgGeneral.add(new BoolSetting.Builder()
        .name("静默切换")
        .description("使用无声的背包切换")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> autoReset = sgGeneral.add(new BoolSetting.Builder()
        .name("自动重置冷却")
        .description("松开按键时自动重置冷却")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> splashOnly = sgGeneral.add(new BoolSetting.Builder()
        .name("仅溅射药水")
        .description("只使用溅射型药水")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> checkEffects = sgGeneral.add(new BoolSetting.Builder()
        .name("检查效果")
        .description("使用前检查是否已有相同效果")
        .defaultValue(true)
        .build());

    // 冷却时间计数器
    private int resistanceCooldown = 0;
    private int strengthCooldown = 0;

    public AutoPot() {
        super(Categories.Combat, "auto-pot", "自动药水");
    }

    @Override
    public void onActivate() {
        resistanceCooldown = 0;
        strengthCooldown = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        // 更新冷却时间
        if (resistanceCooldown < cooldown.get()) resistanceCooldown++;
        if (strengthCooldown < cooldown.get()) strengthCooldown++;

        // 检查是否满足使用条件
        if (!onlyGround.get() || mc.player.isOnGround()) {
            if (resistanceCooldown >= cooldown.get() && resistanceKey.get().isPressed()) {
                usePotion(findPotion(StatusEffects.RESISTANCE), "神龟药水");
                resistanceCooldown = 0;
            }
            if (strengthCooldown >= cooldown.get() && strengthKey.get().isPressed()) {
                usePotion(findPotion(StatusEffects.STRENGTH), "力量药水");
                strengthCooldown = 0;
            }
        }

        // 如果启用自动重置，检查按键释放
        if (autoReset.get()) {
            if (!resistanceKey.get().isPressed() && resistanceCooldown > 0) {
                resistanceCooldown = 0;
            }
            if (!strengthKey.get().isPressed() && strengthCooldown > 0) {
                strengthCooldown = 0;
            }
        }
    }

    // 使用药水的方法
    private void usePotion(int slot, String potionName) {
        if (slot == -1) {
            info("未找到" + potionName);
            return;
        }

        // 检查是否已有相同效果
        if (checkEffects.get() && hasEffect(potionName)) {
            info("已有" + potionName + "效果，跳过使用");
            return;
        }

        // 切换到药水槽位
        int originalSlot = mc.player.getInventory().selectedSlot;
        InvUtils.quickSwap().fromId(originalSlot).to(slot);

        // 保存当前视角并设置为向下看（用于扔药水）
        camAdd();
        mc.player.setPitch(90.0F);

        // 使用药水
        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);

        // 切换回原物品并恢复视角
        InvUtils.quickSwap().fromId(mc.player.getInventory().selectedSlot).to(originalSlot);
        camRem();

        info("已使用" + potionName);
    }

    // 查找指定效果的药水
    private int findPotion(RegistryEntry<StatusEffect> targetEffect) {
        for (int i = 0; i < 45; ++i) {
            ItemStack itemStack = mc.player.getInventory().getStack(i);
            Item item = itemStack.getItem();

            // 检查药水类型
            if (splashOnly.get() && Item.getRawId(item) != Item.getRawId(Items.SPLASH_POTION)) {
                continue;
            } else if (!splashOnly.get() &&
                Item.getRawId(item) != Item.getRawId(Items.SPLASH_POTION) &&
                Item.getRawId(item) != Item.getRawId(Items.POTION)) {
                continue;
            }

            // 检查药水效果
            List<StatusEffectInstance> effects = itemStack.get(DataComponentTypes.POTION_CONTENTS)
                .potion().get().value().getEffects();

            for (StatusEffectInstance effect : effects) {
                if (effect.getEffectType() == targetEffect) {
                    return i < 9 ? i + 36 : i; // 转换为玩家背包槽位
                }
            }
        }
        return -1;
    }

    // 检查是否已有相同效果
    private boolean hasEffect(String potionName) {
        if (potionName.contains("神龟") || potionName.contains("抗性")) {
            return mc.player.hasStatusEffect(StatusEffects.RESISTANCE);
        } else if (potionName.contains("力量")) {
            return mc.player.hasStatusEffect(StatusEffects.STRENGTH);
        }
        return false;
    }

    // 获取模块信息
    @Override
    public String getInfoString() {
        return String.format("神龟:%d 力量:%d",
            cooldown.get() - resistanceCooldown,
            cooldown.get() - strengthCooldown);
    }
}
