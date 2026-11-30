package com.example.addon.modules;

import com.example.addon.TianyiAddon;
import com.example.addon.utils.player.InventoryUtil;
import com.example.addon.utils.player.MovementUtil;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.item.FireworkRocketItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

public class ElytraArmorSwap extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgControl = settings.createGroup("飞行控制");

    // ── 火箭设置 ──
    private final Setting<Boolean> autoRocket = sgGeneral.add(new BoolSetting.Builder()
        .name("自动火箭").defaultValue(true).build());
    private final Setting<Double> rocketDelay = sgGeneral.add(new DoubleSetting.Builder()
        .name("火箭间隔(秒)").defaultValue(1.5).min(0.5).max(5).visible(autoRocket::get).build());

    // ── 飞行控制设置（和示例 ElytraFly 完全一致） ──
    private final Setting<Double> horizontalSpeed = sgControl.add(new DoubleSetting.Builder()
        .name("水平速度").defaultValue(1.35).min(0.1).max(5.0).build());
    private final Setting<Double> verticalSpeed = sgControl.add(new DoubleSetting.Builder()
        .name("垂直速度").defaultValue(0.8).min(0.1).max(2.0).build());
    private final Setting<Double> accel = sgControl.add(new DoubleSetting.Builder()
        .name("加速度").defaultValue(0.35).min(0.05).max(1.0).build());
    private final Setting<Boolean> controlFlight = sgControl.add(new BoolSetting.Builder()
        .name("飞行控制").defaultValue(true).build());

    // 保留旧设置（不再用于定时切换）
    private final Setting<Integer> elytraTicks = sgGeneral.add(new IntSetting.Builder()
        .name("鞘翅保持(tick)").defaultValue(1).min(1).max(3).build());
    private final Setting<Integer> chestplateTicks = sgGeneral.add(new IntSetting.Builder()
        .name("胸甲保持(tick)").defaultValue(8).min(4).max(20).build());

    private boolean hasTakenOff = false;
    private long lastRocket = 0;

    public ElytraArmorSwap() {
        super(TianyiAddon.CATEGORY, "盔甲切换飞行", "一次性换装起飞 + 飞行控制");
    }

    @Override
    public void onActivate() {
        hasTakenOff = false;
        lastRocket = System.currentTimeMillis() - 2000; // 允许立即使用烟花
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        boolean isFlying = mc.player.isFallFlying();

        // ── 正在飞行 ──
        if (isFlying) {
            hasTakenOff = true;

            // 飞行控制
            if (controlFlight.get()) {
                applyMotion();
            }

            handleRocket();
            return;
        }

        // ── 飞行刚结束 ──
        if (hasTakenOff) {
            hasTakenOff = false;
        }

        // ── 尝试起飞 ──
        if (canFFlying()) {
            int elytraSlot = InventoryUtil.findItemInventorySlot(Items.ELYTRA);
            int chestSlot = findChestplateSlotInv();

            if (elytraSlot == -1 || chestSlot == -1) return;

            // 鞘翅已经在胸甲槽 → 直接飞
            if (elytraSlot == getChestplateInvSlot()) {
                startFlying();
                hasTakenOff = true;
                handleRocket();
                return;
            }

            // 一次性换装起飞
            swapArmor(elytraSlot, chestSlot);
            startFlying();
            handleRocket();
            swapArmor(elytraSlot, chestSlot);
            hasTakenOff = true;
        }
    }

    // ─────────────────── 飞行控制（和示例 applyMotion 一致） ───────────────────

    private void applyMotion() {
        if (!hasInput()) {
            mc.player.setVelocity(Vec3d.ZERO);
            mc.player.fallDistance = 0;
            return;
        }

        Vec3d moveDir = getMoveDir();
        Vec3d thisMotion = mc.player.getVelocity();

        boolean up = mc.options.jumpKey.isPressed() || mc.player.input.jumping;
        boolean down = mc.options.sneakKey.isPressed();

        double newX = moveDir.x * horizontalSpeed.get();
        double newY = up == down ? 0.0 : (up ? verticalSpeed.get() : -verticalSpeed.get());
        double newZ = moveDir.z * horizontalSpeed.get();

        double factor = Math.max(accel.get(), 0.85);
        newX = MathHelper.lerp(factor, thisMotion.x, newX);
        newY = MathHelper.lerp(factor, thisMotion.y, newY);
        newZ = MathHelper.lerp(factor, thisMotion.z, newZ);

        mc.player.setVelocity(newX, newY, newZ);
        mc.player.fallDistance = 0;
    }

    private Vec3d getMoveDir() {
        float forward = mc.player.input.movementForward;
        float left = mc.player.input.movementSideways;

        if (forward == 0 && left == 0) return Vec3d.ZERO;

        double yawRad = Math.toRadians(mc.player.getYaw());
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);

        double x = forward * -sin + left * cos;
        double z = forward * cos + left * sin;

        double length = Math.sqrt(x * x + z * z);
        if (length <= 0) return Vec3d.ZERO;
        return new Vec3d(x / length, 0, z / length);
    }

    // ─────────────────── 起飞条件 ───────────────────

    private boolean canFFlying() {
        return !mc.player.isFallFlying()
            && !mc.player.isTouchingWater()
            && !mc.player.isOnGround()
            && hasInput();
    }

    private boolean hasInput() {
        return MovementUtil.isMoving()
            || mc.options.jumpKey.isPressed()
            || mc.options.sneakKey.isPressed();
    }

    private void startFlying() {
        mc.getNetworkHandler().sendPacket(
            new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING)
        );
    }

    // ─────────────────── 烟花 ───────────────────

    private void handleRocket() {
        if (!autoRocket.get()) return;
        if (System.currentTimeMillis() - lastRocket < rocketDelay.get() * 1000) return;

        ItemStack main = mc.player.getMainHandStack();
        ItemStack off = mc.player.getOffHandStack();

        if (main.getItem() instanceof FireworkRocketItem) {
            mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            lastRocket = System.currentTimeMillis();
            mc.player.swingHand(Hand.MAIN_HAND);
        } else if (off.getItem() instanceof FireworkRocketItem) {
            mc.interactionManager.interactItem(mc.player, Hand.OFF_HAND);
            lastRocket = System.currentTimeMillis();
            mc.player.swingHand(Hand.OFF_HAND);
        }
    }

    // ─────────────────── 换装（和示例一样的三次 PICKUP） ───────────────────

    private void swapArmor(int elytraInvSlot, int chestplateInvSlot) {
        int syncId = mc.player.playerScreenHandler.syncId;
        int elytraContainer = invSlotToContainerSlot(elytraInvSlot);
        int chestplateContainer = 6;

        mc.interactionManager.clickSlot(syncId, elytraContainer, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(syncId, chestplateContainer, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(syncId, elytraContainer, 0, SlotActionType.PICKUP, mc.player);
    }

    private int invSlotToContainerSlot(int invSlot) {
        if (invSlot >= 0 && invSlot <= 8) return invSlot + 36;
        if (invSlot >= 9 && invSlot <= 35) return invSlot;
        if (invSlot == 37) return 6;
        if (invSlot == 36) return 5;
        if (invSlot == 38) return 7;
        if (invSlot == 39) return 8;
        if (invSlot == 40) return 45;
        return -1;
    }

    private int getChestplateInvSlot() {
        return 37;
    }

    private int findChestplateSlotInv() {
        int slot;
        if ((slot = findFirstChestplateInRange(9, 35)) != -1) return slot;
        if ((slot = findFirstChestplateInRange(0, 8)) != -1) return slot;
        return -1;
    }

    private int findFirstChestplateInRange(int start, int end) {
        for (int i = start; i <= end; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (isChestplate(stack.getItem())) return i;
        }
        return -1;
    }

    private boolean isChestplate(net.minecraft.item.Item item) {
        return item == Items.NETHERITE_CHESTPLATE
            || item == Items.DIAMOND_CHESTPLATE
            || item == Items.IRON_CHESTPLATE
            || item == Items.GOLDEN_CHESTPLATE
            || item == Items.CHAINMAIL_CHESTPLATE
            || item == Items.LEATHER_CHESTPLATE;
    }

    @Override
    public String getInfoString() {
        if (mc.player == null) return null;
        if (mc.player.isFallFlying()) return "飞行中";
        return "就绪";
    }
}
