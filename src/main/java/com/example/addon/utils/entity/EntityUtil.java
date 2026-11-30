package com.example.addon.utils.entity;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import static meteordevelopment.meteorclient.MeteorClient.mc;

public class EntityUtil {

    /**
     * 获取玩家当前的方块位置（向下取整）
     */
    public static BlockPos getEntityPos(PlayerEntity player) {
        return player.getBlockPos();
    }

    /**
     * 获取实体当前的方块位置（向下取整）
     */
    public static BlockPos getEntityPos(Entity entity) {
        return entity.getBlockPos();
    }

    /**
     * 同步库存：关闭当前打开的屏幕（如果有），使服务器更新库存状态
     */
    public static void syncInventory() {
        if (mc.player != null && mc.player.currentScreenHandler != null) {
            mc.getNetworkHandler().sendPacket(
                new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
        }
    }

    /**
     * 判断玩家主手是否持有武器（剑、斧）
     */
    public static boolean isHoldingWeapon(PlayerEntity player) {
        ItemStack mainHand = player.getMainHandStack();
        return mainHand.getItem() instanceof SwordItem || mainHand.getItem() instanceof AxeItem;
    }

    /**
     * 获取实体的血量（包括吸收值）
     */
    public static float getHealth(Entity entity) {
        if (entity instanceof LivingEntity living) {
            return living.getHealth() + living.getAbsorptionAmount();
        }
        return 0;
    }

    /**
     * 获取实体的最大血量
     */
    public static float getMaxHealth(Entity entity) {
        if (entity instanceof LivingEntity living) {
            return living.getMaxHealth();
        }
        return 0;
    }

    /**
     * 获取实体的血量百分比 (0.0 ~ 1.0)
     */
    public static float getHealthPercent(Entity entity) {
        float max = getMaxHealth(entity);
        return max > 0 ? getHealth(entity) / max : 0;
    }

    /**
     * 获取物品的耐久百分比（0-100）
     */
    public static int getDamagePercent(ItemStack stack) {
        if (stack.getMaxDamage() == 0) return 100;
        return (int) ((stack.getMaxDamage() - stack.getDamage()) * 100f / stack.getMaxDamage());
    }

    /**
     * 判断玩家护甲是否低于指定耐久百分比
     */
    public static boolean isArmorLow(PlayerEntity player, int durabilityPercent) {
        for (ItemStack piece : player.getArmorItems()) {
            if (piece.isEmpty()) return true;
            if (getDamagePercent(piece) < durabilityPercent) return true;
        }
        return false;
    }

    /**
     * 获取玩家眼睛位置
     */
    public static Vec3d getEyesPos() {
        return mc.player.getEyePos();
    }

    /**
     * 获取实体的眼睛位置
     */
    public static Vec3d getEyesPos(Entity entity) {
        if (entity instanceof LivingEntity living) {
            return living.getEyePos();
        }
        return entity.getPos().add(0, entity.getHeight() * 0.85, 0);
    }

    /**
     * 获取实体的速度向量
     */
    public static Vec3d getVelocity(Entity entity) {
        return entity.getVelocity();
    }

    /**
     * 获取实体到玩家的距离
     */
    public static double distanceToPlayer(Entity entity) {
        return mc.player.distanceTo(entity);
    }

    /**
     * 获取实体到玩家的距离（平方）
     */
    public static double squaredDistanceToPlayer(Entity entity) {
        return mc.player.squaredDistanceTo(entity);
    }

    /**
     * 判断实体是否在指定距离内
     */
    public static boolean isWithinDistance(Entity entity, double distance) {
        return distanceToPlayer(entity) <= distance;
    }

    /**
     * 判断实体是否为玩家
     */
    public static boolean isPlayer(Entity entity) {
        return entity instanceof PlayerEntity;
    }

    /**
     * 判断实体是否为敌对生物
     */
    public static boolean isHostile(Entity entity) {
        return entity instanceof net.minecraft.entity.mob.HostileEntity;
    }

    /**
     * 判断实体是否为动物
     */
    public static boolean isAnimal(Entity entity) {
        return entity instanceof net.minecraft.entity.passive.AnimalEntity;
    }

    /**
     * 判断实体是否为怪物或玩家（可攻击目标）
     */
    public static boolean isAttackable(Entity entity) {
        return isHostile(entity) || isPlayer(entity) || isAnimal(entity);
    }

    /**
     * 获取实体的名字（用于调试/显示）
     */
    public static String getName(Entity entity) {
        return entity.getName().getString();
    }

    /**
     * 判断两个实体是否为同一个实体
     */
    public static boolean isSameEntity(Entity a, Entity b) {
        return a != null && b != null && a.getId() == b.getId();
    }

    /**
     * 判断实体是否存活
     */
    public static boolean isAlive(Entity entity) {
        return entity != null && entity.isAlive();
    }

    /**
     * 判断实体是否为本地玩家
     */
    public static boolean isLocalPlayer(Entity entity) {
        return entity == mc.player;
    }

    /**
     * 判断玩家是否处于创造模式/旁观模式
     */
    public static boolean isCreativeOrSpectator(PlayerEntity player) {
        return player.isCreative() || player.isSpectator();
    }

    /**
     * 获取玩家当前所在维度 ID
     */
    public static String getDimension(Entity entity) {
        if (entity.getWorld() == null) return "unknown";
        return entity.getWorld().getRegistryKey().getValue().toString();
    }

    /**
     * 判断两个实体是否在同一个维度
     */
    public static boolean isSameDimension(Entity a, Entity b) {
        return a.getWorld() == b.getWorld();
    }

    /**
     * 获取实体的移动速度（公里/小时）
     */
    public static double getSpeedKmh(Entity entity) {
        Vec3d velocity = entity.getVelocity();
        double blocksPerSecond = velocity.length() * 20.0;
        return blocksPerSecond * 3.6;
    }

    /**
     * 获取实体的水平距离（忽略高度差）
     */
    public static double horizontalDistance(Entity a, Entity b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * 获取玩家到实体的水平距离
     */
    public static double horizontalDistanceToPlayer(Entity entity) {
        return horizontalDistance(mc.player, entity);
    }

    /**
     * 让玩家挥舞手臂（主手）
     */
    public static void swingHand(boolean swing) {
        if (swing) {
            mc.player.swingHand(Hand.MAIN_HAND);
        }
    }

    /**
     * 获取实体的 Yaw 角度
     */
    public static float getYaw(Entity entity) {
        return entity.getYaw();
    }

    /**
     * 获取实体的 Pitch 角度
     */
    public static float getPitch(Entity entity) {
        return entity.getPitch();
    }

    /**
     * 获取玩家主手物品
     */
    public static ItemStack getMainHandItem(PlayerEntity player) {
        return player.getMainHandStack();
    }

    /**
     * 获取玩家副手物品
     */
    public static ItemStack getOffHandItem(PlayerEntity player) {
        return player.getOffHandStack();
    }

    /**
     * 判断玩家是否在使用物品（吃东西/喝药/拉弓等）
     */
    public static boolean isUsingItem(PlayerEntity player) {
        return player.isUsingItem();
    }

    /**
     * 判断玩家是否在地面上
     */
    public static boolean isOnGround(PlayerEntity player) {
        return player.isOnGround();
    }

    /**
     * 判断实体是否为凋零或末影龙
     */
    public static boolean isBoss(Entity entity) {
        return entity instanceof net.minecraft.entity.boss.WitherEntity ||
            entity instanceof net.minecraft.entity.boss.dragon.EnderDragonEntity;
    }

    /**
     * 获取实体周围指定范围的实体数量
     */
    public static int getNearbyEntityCount(Entity entity, double range) {
        return entity.getWorld().getEntitiesByClass(
            Entity.class,
            entity.getBoundingBox().expand(range),
            e -> e != entity && e.isAlive()
        ).size();
    }
}






