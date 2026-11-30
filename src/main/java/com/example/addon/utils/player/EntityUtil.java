package com.example.addon.utils.player;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public class EntityUtil {
    private static final net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();

    public static boolean inInventory() {
        return mc.currentScreen == null
            || mc.currentScreen instanceof net.minecraft.client.gui.screen.option.GameOptionsScreen
            || mc.currentScreen instanceof net.minecraft.client.gui.screen.option.OptionsScreen
            || mc.currentScreen instanceof net.minecraft.client.gui.screen.ChatScreen
            || mc.currentScreen instanceof net.minecraft.client.gui.screen.ingame.InventoryScreen
            || mc.currentScreen instanceof net.minecraft.client.gui.screen.GameMenuScreen;
    }

    public static boolean isHoldingWeapon(PlayerEntity player) {
        Item item = player.getMainHandStack().getItem();
        return item instanceof SwordItem
            || item instanceof AxeItem
            || item instanceof MaceItem
            || item instanceof TridentItem;
    }

    public static boolean isInsideBlock(PlayerEntity player) {
        return !player.getWorld().isSpaceEmpty(player, player.getBoundingBox().contract(0.0625));
    }

    public static boolean isInsideBlock() {
        return isInsideBlock(mc.player);
    }

    public static int getDamagePercent(ItemStack stack) {
        if (stack.getDamage() == stack.getMaxDamage()) return 100;
        return (int) ((double)(stack.getMaxDamage() - stack.getDamage())
            / Math.max(0.1, (double)stack.getMaxDamage()) * 100.0);
    }

    public static boolean isArmorLow(PlayerEntity player, int durability) {
        for (ItemStack piece : player.getArmorItems()) {
            if (piece == null || piece.isEmpty()) return true;
            if (getDamagePercent(piece) < durability) return true;
        }
        return false;
    }

    public static float getHealth(Entity entity) {
        if (entity instanceof LivingEntity le) {
            return le.getHealth() + le.getAbsorptionAmount();
        }
        return 0.0f;
    }

    public static BlockPos getEntityPos(Entity entity) {
        return BlockPos.ofFloored(entity.getPos());
    }

    public static BlockPos getPlayerPos(boolean fix) {
        return BlockPos.ofFloored(mc.player.getPos());
    }

    public static BlockPos getEntityPos(Entity entity, boolean fix) {
        return BlockPos.ofFloored(entity.getPos());
    }

    public static boolean canSee(BlockPos pos, Direction side) {
        Vec3d testVec = pos.toCenterPos().add(
            side.getVector().getX() * 0.5,
            side.getVector().getY() * 0.5,
            side.getVector().getZ() * 0.5
        );
        BlockHitResult result = mc.world.raycast(new RaycastContext(
            mc.player.getEyePos(), testVec,
            RaycastContext.ShapeType.COLLIDER,
            RaycastContext.FluidHandling.NONE,
            mc.player
        ));
        return result == null || result.getType() == HitResult.Type.MISS;
    }

    public static void swingHand(Hand hand, String side) {
        switch (side) {
            case "All" -> mc.player.swingHand(hand);
            case "Client" -> mc.player.swingHand(hand, false);
            case "Server" -> mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(hand));
        }
    }

    public static void syncInventory() {
        mc.getNetworkHandler().sendPacket(new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
    }
}
