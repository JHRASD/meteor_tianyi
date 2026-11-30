package com.example.addon.utils.math;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.DamageUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.MaceItem;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.registry.tag.EntityTypeTags;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.BlockView;
import net.minecraft.world.GameMode;
import net.minecraft.world.Heightmap;
import net.minecraft.world.RaycastContext;
import org.joml.Math;

import java.util.Set;
import java.util.function.BiFunction;

public class DamageUtils {
    private static final MinecraftClient mc = MinecraftClient.getInstance();

    public static final RaycastFactory HIT_FACTORY = (context, blockPos) -> {
        BlockState blockState = mc.world.getBlockState(blockPos);
        if (blockState.getBlock().getBlastResistance() < 600.0f) return null;
        return blockState.getCollisionShape(mc.world, blockPos).raycast(context.start(), context.end(), blockPos);
    };

    // ==================== 爆炸伤害（公开入口） ====================

    /**
     * 计算爆炸伤害（使用默认 HIT_FACTORY）
     */
    public static float explosionDamage(LivingEntity target, LivingEntity predict, Vec3d explosionPos, float power) {
        return explosionDamage(target, predict, explosionPos, power, HIT_FACTORY);
    }

    /**
     * 计算爆炸伤害（指定 RaycastFactory）
     */
    public static float explosionDamage(LivingEntity target, LivingEntity predict, Vec3d explosionPos, float power, RaycastFactory raycastFactory) {
        if (target == null) return 0;
        if (target instanceof PlayerEntity player && getGameMode(player) == GameMode.CREATIVE) return 0;
        Vec3d pos = predict != null ? predict.getPos() : target.getPos();
        Box box = predict != null ? predict.getBoundingBox() : target.getBoundingBox();
        return explosionDamage(target, pos, box, explosionPos, power, raycastFactory);
    }

    /**
     * 核心爆炸伤害计算
     */
    private static float explosionDamage(LivingEntity target, Vec3d targetPos, Box targetBox, Vec3d explosionPos,
                                         float power, RaycastFactory raycastFactory) {
        double modDistance = getDistance(targetPos.x, targetPos.y, targetPos.z,
            explosionPos.x, explosionPos.y, explosionPos.z);
        if (modDistance > power) return 0;
        double exposure = getExposure(explosionPos, targetBox, raycastFactory);
        double impact = (1.0 - modDistance / power) * exposure;
        float damage = (int) ((impact * impact + impact) / 2.0 * 7.0 * 12.0 + 1.0);
        return calculateReductionsExplosion(damage, target, mc.world.getDamageSources().explosion(null));
    }

    /**
     * 重生锚爆炸伤害
     */
    public static float anchorDamage(LivingEntity target, LivingEntity predict, Vec3d anchor) {
        return overridingExplosionDamage(target, predict, anchor, 10.0f,
            BlockPos.ofFloored(anchor), Blocks.AIR.getDefaultState());
    }

    /**
     * 覆盖方块爆炸伤害（用于模拟方块状态改变）
     */
    public static float overridingExplosionDamage(LivingEntity target, LivingEntity predict, Vec3d explosionPos,
                                                  float power, BlockPos overridePos, BlockState overrideState) {
        return explosionDamage(target, predict, explosionPos, power,
            getOverridingHitFactory(overridePos, overrideState));
    }

    public static RaycastFactory getOverridingHitFactory(BlockPos overridePos, BlockState overrideState) {
        return (context, blockPos) -> {
            BlockState state = blockPos.equals(overridePos) ? overrideState : mc.world.getBlockState(blockPos);
            if (state.getBlock().getBlastResistance() < 600.0f) return null;
            return state.getCollisionShape(mc.world, blockPos).raycast(context.start(), context.end(), blockPos);
        };
    }

    /**
     * 计算水晶伤害
     */
    public static float calculateDamage(BlockPos pos, LivingEntity entity) {
        return explosionDamage(entity, null,
            new Vec3d(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5), 12.0f);
    }

    public static float calculateDamage(Vec3d pos, LivingEntity entity) {
        return explosionDamage(entity, null, pos, 12.0f);
    }

    // ==================== 伤害减免 ====================

    public static float calculateReductionsExplosion(float damage, LivingEntity entity, DamageSource damageSource) {
        if (damageSource.isScaledWithDifficulty()) {
            switch (mc.world.getDifficulty()) {
                case EASY: damage = Math.min(damage / 2.0f + 1.0f, damage); break;
                case HARD: damage *= 1.5f;
            }
        }
        damage = DamageUtil.getDamageLeft(entity, damage, damageSource,
            getArmor(entity), (float) getARMOR_TOUGHNESS(entity));
        damage = resistanceReduction(entity, damage);
        damage = DamageUtil.getInflictedDamage(damage, getProtectionAmount(entity.getArmorItems()));
        return Math.max(damage, 0);
    }

    public static float calculateReductions(float damage, LivingEntity entity, DamageSource damageSource) {
        if (damageSource.isScaledWithDifficulty()) {
            switch (mc.world.getDifficulty()) {
                case EASY: damage = Math.min(damage / 2.0f + 1.0f, damage); break;
                case HARD: damage *= 1.5f;
            }
        }
        damage = DamageUtil.getDamageLeft(entity, damage, damageSource,
            getArmor(entity), (float) getARMOR_TOUGHNESS(entity));
        damage = resistanceReduction(entity, damage);
        damage = protectionReduction(entity, damage, damageSource);
        return Math.max(damage, 0);
    }

    private static float resistanceReduction(LivingEntity player, float damage) {
        StatusEffectInstance resistance = player.getStatusEffect(StatusEffects.RESISTANCE);
        if (resistance != null) {
            int lvl = resistance.getAmplifier() + 1;
            damage *= 1.0f - lvl * 0.2f;
        }
        return Math.max(damage, 0);
    }

    private static float protectionReduction(LivingEntity player, float damage, DamageSource source) {
        if (source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) return damage;
        int protection = 0;
        for (ItemStack stack : player.getAllArmorItems()) {
            protection += getProtectionAmount(stack);
            if (source.isIn(DamageTypeTags.IS_EXPLOSION)) {
                protection += 2 * EnchantmentHelper.getLevel(mc.world.getRegistryManager()
                    .get(Enchantments.BLAST_PROTECTION.getRegistryRef())
                    .getEntry(Enchantments.BLAST_PROTECTION).get(), stack);
            }
        }
        return DamageUtil.getInflictedDamage(damage, protection);
    }

    public static int getProtectionAmount(Iterable<ItemStack> equipment) {
        int amount = 0;
        for (ItemStack stack : equipment) amount += getProtectionAmount(stack);
        return amount;
    }

    public static int getProtectionAmount(ItemStack stack) {
        int blast = EnchantmentHelper.getLevel(mc.world.getRegistryManager()
            .get(Enchantments.BLAST_PROTECTION.getRegistryRef())
            .getEntry(Enchantments.BLAST_PROTECTION).get(), stack);
        int prot = EnchantmentHelper.getLevel(mc.world.getRegistryManager()
            .get(Enchantments.PROTECTION.getRegistryRef())
            .getEntry(Enchantments.PROTECTION).get(), stack);
        return blast * 2 + prot;
    }

    // ==================== 护甲/韧性 ====================

    private static float getArmor(LivingEntity entity) {
        return (float) Math.floor(entity.getAttributeValue(EntityAttributes.GENERIC_ARMOR));
    }

    public static double getARMOR_TOUGHNESS(LivingEntity entity) {
        return entity.getAttributeValue(EntityAttributes.GENERIC_ARMOR_TOUGHNESS);
    }

    // ==================== 暴露度 ====================

    private static float getExposure(Vec3d source, Box box, RaycastFactory raycastFactory) {
        double xDiff = box.maxX - box.minX;
        double yDiff = box.maxY - box.minY;
        double zDiff = box.maxZ - box.minZ;
        double xStep = 1.0 / (xDiff * 2.0 + 1.0);
        double yStep = 1.0 / (yDiff * 2.0 + 1.0);
        double zStep = 1.0 / (zDiff * 2.0 + 1.0);
        if (xStep <= 0 || yStep <= 0 || zStep <= 0) return 0;
        int misses = 0, hits = 0;
        double xOffset = (1.0 - Math.floor(1.0 / xStep) * xStep) * 0.5;
        double zOffset = (1.0 - Math.floor(1.0 / zStep) * zStep) * 0.5;
        xStep *= xDiff; yStep *= yDiff; zStep *= zDiff;
        double startX = box.minX + xOffset, startY = box.minY, startZ = box.minZ + zOffset;
        double endX = box.maxX + xOffset, endY = box.maxY, endZ = box.maxZ + zOffset;
        for (double x = startX; x <= endX; x += xStep)
            for (double y = startY; y <= endY; y += yStep)
                for (double z = startZ; z <= endZ; z += zStep) {
                    Vec3d pos = new Vec3d(x, y, z);
                    if (raycast(new ExposureRaycastContext(pos, source), raycastFactory) == null) misses++;
                    hits++;
                }
        return (float) misses / hits;
    }

    public static BlockHitResult raycast(ExposureRaycastContext context, RaycastFactory factory) {
        return BlockView.raycast(context.start(), context.end(), context, factory, ctx -> null);
    }

    // ==================== 攻击伤害 ====================

    public static float getAttackDamage(LivingEntity attacker, LivingEntity target) {
        float itemDamage = (float) attacker.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        DamageSource source = attacker instanceof PlayerEntity p
            ? mc.world.getDamageSources().playerAttack(p)
            : mc.world.getDamageSources().mobAttack(attacker);
        StatusEffectInstance strength = attacker.getStatusEffect(StatusEffects.STRENGTH);
        if (strength != null) itemDamage += 3.0f * (strength.getAmplifier() + 1);
        float damage = modifyAttackDamage(attacker, target, attacker.getWeaponStack(), source, itemDamage);
        return calculateReductions(damage, target, source);
    }

    private static float modifyAttackDamage(LivingEntity attacker, LivingEntity target, ItemStack weapon,
                                            DamageSource source, float damage) {
        int sharpness = EnchantmentHelper.getLevel(mc.world.getRegistryManager()
            .get(Enchantments.SHARPNESS.getRegistryRef())
            .getEntry(Enchantments.SHARPNESS).get(), weapon);
        float enchantDamage = sharpness > 0 ? 1.0f + 0.5f * (sharpness - 1) : 0;
        if (attacker instanceof PlayerEntity player) {
            float charge = player.getAttackCooldownProgress(0.5f);
            damage *= 0.2f + charge * charge * 0.8f;
            enchantDamage *= charge;
            if (weapon.getItem() instanceof MaceItem mace) {
                float bonus = mace.getBonusAttackDamage(target, damage, source);
                if (bonus > 0 && EnchantmentHelper.getLevel(mc.world.getRegistryManager()
                    .get(Enchantments.DENSITY.getRegistryRef())
                    .getEntry(Enchantments.DENSITY).get(), weapon) > 0)
                    bonus += 0.5f * attacker.fallDistance;
                damage += bonus;
            }
            if (charge > 0.9f && attacker.fallDistance > 0 && !attacker.isOnGround()
                && !attacker.isClimbing() && !attacker.isTouchingWater()
                && !attacker.hasStatusEffect(StatusEffects.BLINDNESS) && !attacker.hasVehicle())
                damage *= 1.5f;
        }
        return damage + enchantDamage;
    }

    // ==================== 工具方法 ====================

    public static double getDistance(double x1, double y1, double z1, double x2, double y2, double z2) {
        return Math.sqrt(squaredDistance(x1, y1, z1, x2, y2, z2));
    }

    public static double squaredDistance(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x1 - x2, dy = y1 - y2, dz = z1 - z2;
        return Math.fma(dx, dx, Math.fma(dy, dy, dz * dz));
    }

    public static GameMode getGameMode(PlayerEntity player) {
        PlayerListEntry entry = mc.getNetworkHandler().getPlayerListEntry(player.getUuid());
        return entry != null ? entry.getGameMode() : null;
    }

    // ==================== 内部类 ====================

    @FunctionalInterface
    public interface RaycastFactory extends BiFunction<ExposureRaycastContext, BlockPos, BlockHitResult> {}

    public record ExposureRaycastContext(Vec3d start, Vec3d end) {}
}

