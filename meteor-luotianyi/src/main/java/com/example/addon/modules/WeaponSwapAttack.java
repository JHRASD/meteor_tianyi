package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.entity.player.AttackEntityEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;

import net.minecraft.entity.Entity;
import net.minecraft.item.Item;
import net.minecraft.util.Hand;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;

import java.util.Random;

/**
 * InstantSwitchPlus 模块 - 秒切增强版
 *
 * 功能说明：
 * 1. 使用主武器触发攻击动画，攻击冷却条按主武器计算。
 * 2. 快速切换到副武器，并向服务器发送选槽包，确保服务器读取副武器附魔和基础伤害。
 * 3. 支持双判定模式：一次攻击触发主武器 + 副武器伤害。
 * 4. 支持 Grim 安全微扰动，降低反作弊检测风险。
 */
public class WeaponSwapAttack extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Item> mainWeapon = sgGeneral.add(new ItemSetting.Builder()
        .name("主武器")
        .description("主要攻击用武器，例如下界合金剑")
        .defaultValue(net.minecraft.item.Items.NETHERITE_SWORD)
        .build()
    );

    private final Setting<Item> swapWeapon = sgGeneral.add(new ItemSetting.Builder()
        .name("副武器")
        .description("用于继承附魔或高伤害的武器，例如带破甲的重锤")
        .defaultValue(net.minecraft.item.Items.NETHERITE_AXE)
        .build()
    );

    private final Setting<Boolean> dualAttack = sgGeneral.add(new BoolSetting.Builder()
        .name("双判定模式")
        .description("开启后一次攻击触发主武器 + 副武器两次伤害")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> grimSafe = sgGeneral.add(new BoolSetting.Builder()
        .name("Grim安全模式")
        .description("添加微扰动防反作弊检测")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreCooldown = sgGeneral.add(new BoolSetting.Builder()
        .name("忽略攻击冷却")
        .description("开启后无视攻击冷却条，保证副武器附魔触发")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoWithKillAura = sgGeneral.add(new BoolSetting.Builder()
        .name("与KillAura联动")
        .description("KillAura攻击时自动触发秒切")
        .defaultValue(true)
        .build()
    );

    private final Random random = new Random();

    // tick 分步状态
    private int tickStage = 0; // 0 = 空闲, 1 = 秒切副武器发送包, 2 = 回切主武器
    private Entity pendingTarget = null;
    private int savedMainSlot = -1;

    public WeaponSwapAttack() {
        super(Categories.Combat, "瞬间切换攻击", "主武器触发攻击动画后秒切副武器，保证附魔结算，支持双判定和 Grim 安全");
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (mc.player == null || mc.world == null) return;
        Entity target = event.entity;
        if (target == null) return;

        if (autoWithKillAura.get() && Modules.get().isActive(KillAura.class)) {
            startSwapAttack(target);
        } else {
            startSwapAttack(target);
        }
    }

    private void startSwapAttack(Entity target) {
        if (!ignoreCooldown.get() && mc.player.getAttackCooldownProgress(0f) < 1.0f) return;
        if (mc.player.getMainHandStack().getItem() != mainWeapon.get()) return;

        FindItemResult mainSlot = InvUtils.findInHotbar(mainWeapon.get());
        FindItemResult swapSlot = InvUtils.findInHotbar(swapWeapon.get());
        if (!mainSlot.found() || !swapSlot.found()) return;

        savedMainSlot = mainSlot.slot();

        Rotations.rotate(Rotations.getYaw(target), Rotations.getPitch(target), 5, () -> {
            // 主武器攻击
            mc.interactionManager.attackEntity(mc.player, target);
            mc.player.swingHand(Hand.MAIN_HAND);

            if (dualAttack.get()) {
                pendingTarget = target;
                tickStage = 1;
            } else {
                doServerSelectHotbarAndAttack(swapSlot.slot(), target);
                mc.execute(() -> InvUtils.swap(savedMainSlot, false));
            }
        });
    }

    private void doServerSelectHotbarAndAttack(int hotbarSlot, Entity target) {
        if (mc.player == null || mc.player.networkHandler == null) return;

        mc.player.getInventory().selectedSlot = hotbarSlot;
        mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(hotbarSlot));

        mc.interactionManager.attackEntity(mc.player, target);
        mc.player.swingHand(Hand.MAIN_HAND);
    }

    @EventHandler
    private void onTick(meteordevelopment.meteorclient.events.world.TickEvent.Pre event) {
        if (tickStage == 0 || pendingTarget == null) return;

        switch (tickStage) {
            case 1 -> {
                FindItemResult swapSlot = InvUtils.findInHotbar(swapWeapon.get());
                if (swapSlot.found()) {
                    doServerSelectHotbarAndAttack(swapSlot.slot(), pendingTarget);
                    if (grimSafe.get() && random.nextBoolean()) mc.player.swingHand(Hand.OFF_HAND);
                }
                tickStage = 2;
            }
            case 2 -> {
                if (savedMainSlot >= 0) mc.execute(() -> InvUtils.swap(savedMainSlot, false));
                tickStage = 0;
                pendingTarget = null;
                savedMainSlot = -1;
            }
        }
    }

    @Override
    public void onDeactivate() {
        if (mc.player != null) {
            if (savedMainSlot >= 0) InvUtils.swap(savedMainSlot, false);
            else {
                FindItemResult mainSlot = InvUtils.findInHotbar(mainWeapon.get());
                if (mainSlot.found()) InvUtils.swap(mainSlot.slot(), false);
            }
        }
        tickStage = 0;
        pendingTarget = null;
        savedMainSlot = -1;
    }
}
