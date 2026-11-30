package com.example.addon.modules;

import com.example.addon.TianyiAddon;
import com.mojang.authlib.GameProfile;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.UnbreakableComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.s2c.play.ExplosionS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.lang.reflect.Field;
import java.util.Random;
import java.util.UUID;

public class FakePlayer extends Module {
    public enum MoveMode { None, Random, Circle, Follow, Strafe }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgMovement = settings.createGroup("移动");
    private final SettingGroup sgPhysics = settings.createGroup("物理");
    private final SettingGroup sgTotem = settings.createGroup("图腾");

    private final Setting<Integer> spawnDistance = sgGeneral.add(new IntSetting.Builder()
        .name("生成距离").defaultValue(3).min(1).max(10).build());
    private final Setting<Boolean> copyInventory = sgGeneral.add(new BoolSetting.Builder()
        .name("复制背包").defaultValue(true).build());
    private final Setting<Double> health = sgGeneral.add(new DoubleSetting.Builder()
        .name("血量").defaultValue(20).min(1).max(100).build());

    private final Setting<MoveMode> moveMode = sgMovement.add(new EnumSetting.Builder<MoveMode>()
        .name("移动模式").defaultValue(MoveMode.Random).build());
    private final Setting<Double> moveSpeed = sgMovement.add(new DoubleSetting.Builder()
        .name("移动速度").defaultValue(0.3).min(0.1).max(2.0).build());
    private final Setting<Double> circleRadius = sgMovement.add(new DoubleSetting.Builder()
        .name("环绕半径").defaultValue(3.0).min(1.0).max(10.0)
        .visible(() -> moveMode.get() == MoveMode.Circle).build());
    private final Setting<Double> jumpChance = sgMovement.add(new DoubleSetting.Builder()
        .name("跳跃概率").defaultValue(0.02).min(0.0).max(1.0).build());
    private final Setting<Double> strafeDistance = sgMovement.add(new DoubleSetting.Builder()
        .name("横移距离").defaultValue(2.0).min(1.0).max(5.0)
        .visible(() -> moveMode.get() == MoveMode.Strafe).build());

    private final Setting<Boolean> applyGravity = sgPhysics.add(new BoolSetting.Builder()
        .name("重力").defaultValue(true).build());
    private final Setting<Boolean> collision = sgPhysics.add(new BoolSetting.Builder()
        .name("碰撞检测").defaultValue(true).build());
    private final Setting<Double> groundFriction = sgPhysics.add(new DoubleSetting.Builder()
        .name("地面摩擦").defaultValue(0.6).min(0.1).max(1.0).build());

    private final Setting<Boolean> infiniteTotem = sgTotem.add(new BoolSetting.Builder()
        .name("无限图腾").defaultValue(true).build());
    private final Setting<Boolean> autoRespawn = sgTotem.add(new BoolSetting.Builder()
        .name("自动复活").defaultValue(true)
        .visible(() -> infiniteTotem.get()).build());
    private final Setting<Integer> respawnDelay = sgTotem.add(new IntSetting.Builder()
        .name("复活延迟(tick)").defaultValue(20).min(1).max(100)
        .visible(() -> infiniteTotem.get() && autoRespawn.get()).build());

    private OtherClientPlayerEntity fakePlayer;
    private final Random random = new Random();
    private Vec3d moveDirection = Vec3d.ZERO;
    private int changeDirectionTick = 0;
    private double circleAngle = 0;
    private int deathTick = -1;
    private Vec3d deathPos = Vec3d.ZERO;
    private Vec3d strafeStartPos = null;
    private double strafeAngle = 0;

    private static Field ENTITY_ID_FIELD;

    public FakePlayer() {
        super(TianyiAddon.CATEGORY, "假人", "假人测试");

        if (ENTITY_ID_FIELD == null) {
            try {
                ENTITY_ID_FIELD = PlayerInteractEntityC2SPacket.class.getDeclaredField("entityId");
                ENTITY_ID_FIELD.setAccessible(true);
            } catch (Exception e) {
                try {
                    ENTITY_ID_FIELD = PlayerInteractEntityC2SPacket.class.getDeclaredField("field_12993");
                    ENTITY_ID_FIELD.setAccessible(true);
                } catch (Exception e2) {
                    e2.printStackTrace();
                }
            }
        }
    }

    @Override
    public void onActivate() {
        if (mc.player == null || mc.world == null) return;
        spawnFakePlayer();
    }

    private void spawnFakePlayer() {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "FakePlayer_" + random.nextInt(1000));
        fakePlayer = new OtherClientPlayerEntity(mc.world, profile);
        Vec3d look = mc.player.getRotationVec(1.0f);
        Vec3d spawnPos = mc.player.getPos().add(look.multiply(spawnDistance.get()));
        fakePlayer.setPosition(spawnPos.x, spawnPos.y, spawnPos.z);
        float yaw = random.nextFloat() * 360;
        fakePlayer.setYaw(yaw);
        fakePlayer.bodyYaw = yaw;
        fakePlayer.headYaw = yaw;
        fakePlayer.prevYaw = yaw;
        fakePlayer.setHealth(health.get().floatValue());
        if (copyInventory.get()) fakePlayer.getInventory().clone(mc.player.getInventory());
        equipTotems();
        mc.world.addEntity(fakePlayer);
        randomizeDirection();
        deathTick = -1;
    }

    private void equipTotems() {
        ItemStack totem = new ItemStack(Items.TOTEM_OF_UNDYING);
        totem.set(DataComponentTypes.UNBREAKABLE, new UnbreakableComponent(false));
        fakePlayer.getInventory().offHand.set(0, totem);
    }

    @Override
    public void onDeactivate() {
        if (fakePlayer != null && mc.world != null) {
            mc.world.removeEntity(fakePlayer.getId(), Entity.RemovalReason.DISCARDED);
        }
        fakePlayer = null;
        deathTick = -1;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || fakePlayer == null) return;

        if (deathTick >= 0) {
            deathTick--;
            if (deathTick <= 0 && autoRespawn.get()) {
                respawnFakePlayer();
            }
            return;
        }

        if (fakePlayer.getHealth() <= 0 && deathTick < 0) {
            handleDeath();
            return;
        }

        if (infiniteTotem.get() && (fakePlayer.getOffHandStack().isEmpty() || fakePlayer.getOffHandStack().getItem() != Items.TOTEM_OF_UNDYING)) {
            equipTotems();
        }

        updateMovement();
        applyPhysics();
        updatePrevious();
    }

    @EventHandler
    private void onSendPacket(PacketEvent.Send event) {
        if (fakePlayer == null || mc.player == null) return;
        if (event.packet instanceof PlayerInteractEntityC2SPacket packet) {
            try {
                if (ENTITY_ID_FIELD != null) {
                    int entityId = (int) ENTITY_ID_FIELD.get(packet);
                    if (entityId == fakePlayer.getId()) {
                        // 计算伤害
                        float damage = calculateRealDamage(mc.player, fakePlayer);
                        // 直接应用伤害，不依赖任何外部工具
                        applyDamage(damage, mc.player.getDamageSources().playerAttack(mc.player));
                    }
                }
            } catch (Exception ignored) {}
        }
    }

    @EventHandler
    private void onReceivePacket(PacketEvent.Receive event) {
        if (fakePlayer == null) return;
        if (event.packet instanceof ExplosionS2CPacket explosion) {
            Vec3d explosionPos = new Vec3d(explosion.getX(), explosion.getY(), explosion.getZ());
            float damage = calculateExplosionDamage(explosionPos, fakePlayer);
            if (damage > 0) {
                applyDamage(damage, fakePlayer.getDamageSources().explosion(null));
            }
        }
    }

    // 计算攻击伤害
    private float calculateRealDamage(PlayerEntity attacker, LivingEntity target) {
        // 基础攻击力
        double baseDamage = 1.0;
        if (attacker.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE) != null) {
            baseDamage = attacker.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE).getValue();
        }

        // 暴击加成
        if (attacker.fallDistance > 0 && !attacker.isOnGround() &&
            !attacker.isClimbing() && !attacker.isTouchingWater()) {
            baseDamage *= 1.5;
        }

        // 力量药水
        if (attacker.hasStatusEffect(StatusEffects.STRENGTH)) {
            int amp = attacker.getStatusEffect(StatusEffects.STRENGTH).getAmplifier();
            baseDamage += 3 * (amp + 1);
        }

        // 护甲减伤
        double armor = target.getArmor();
        double armorReduction = armor * 0.04;
        armorReduction = Math.min(armorReduction, 0.8);

        float finalDamage = (float) (baseDamage * (1 - armorReduction));
        // 保底1点伤害
        finalDamage = Math.max(1, finalDamage);

        return finalDamage;
    }

    // 计算爆炸伤害
    private float calculateExplosionDamage(Vec3d explosionPos, LivingEntity target) {
        double distance = explosionPos.distanceTo(target.getPos());
        if (distance > 10) return 0;

        // 简单暴露度计算
        Box box = target.getBoundingBox();
        Vec3d center = box.getCenter();
        double dist = explosionPos.distanceTo(center);
        float exposure = (float) Math.max(0, 1 - (dist / 12));

        float damage = (float) ((12 - distance) * exposure);
        damage = Math.max(1, damage);

        return damage;
    }

    // ★★★ 核心：应用伤害方法（修复版）★★★
    private void applyDamage(float damage, DamageSource source) {
        if (fakePlayer == null || mc.world == null) return;

        float currentHealth = fakePlayer.getHealth();
        float newHealth = currentHealth - damage;

        // 添加受伤粒子效果
        spawnDamageParticles(fakePlayer.getPos());

        // 判断是否死亡
        if (newHealth <= 0) {
            // 检查图腾
            ItemStack offhand = fakePlayer.getOffHandStack();
            boolean hasTotem = offhand != null && offhand.getItem() == Items.TOTEM_OF_UNDYING;

            if (hasTotem) {
                // ★★★ 图腾效果：炫酷粒子（替代原版丑图腾）★★★
                spawnTotemParticles(fakePlayer.getPos());
                // 图腾音效
                fakePlayer.getWorld().playSound(null, fakePlayer.getX(), fakePlayer.getY(), fakePlayer.getZ(),
                    SoundEvents.ITEM_TOTEM_USE, fakePlayer.getSoundCategory(), 1.0f, 1.0f);

                // 消耗图腾
                int count = offhand.getCount();
                if (count > 1) {
                    offhand.setCount(count - 1);
                } else {
                    fakePlayer.getInventory().offHand.set(0, ItemStack.EMPTY);
                }

                // 恢复血量
                fakePlayer.setHealth(10.0f);
                fakePlayer.hurtTime = 10;

                info("图腾触发！恢复10血，剩余图腾: " + (count - 1));
                return;
            } else {
                // 死亡
                fakePlayer.setHealth(0);
                fakePlayer.getWorld().playSound(null, fakePlayer.getX(), fakePlayer.getY(), fakePlayer.getZ(),
                    SoundEvents.ENTITY_PLAYER_DEATH, fakePlayer.getSoundCategory(), 1.0f, 1.0f);

                info("假人死亡");
                handleDeath();
                return;
            }
        }

        // 正常扣血
        fakePlayer.setHealth(newHealth);
        fakePlayer.hurtTime = 10;
        fakePlayer.getWorld().playSound(null, fakePlayer.getX(), fakePlayer.getY(), fakePlayer.getZ(),
            SoundEvents.ENTITY_PLAYER_HURT, fakePlayer.getSoundCategory(), 1.0f, 1.0f);

        info("假人受伤: " + damage + ", 剩余血量: " + newHealth);
    }

    // ★★★ 炫酷图腾粒子效果（替换原版）★★★
    private void spawnTotemParticles(Vec3d center) {
        if (mc.world == null) return;

        // 螺旋上升的粒子
        for (int i = 0; i < 80; i++) {
            double t = (double) i / 80;
            double angle = t * Math.PI * 6;
            double radius = 0.8 * (1 - t);
            double x = center.x + Math.cos(angle) * radius;
            double z = center.z + Math.sin(angle) * radius;
            double y = center.y + t * 2.2;

            mc.world.addParticle(ParticleTypes.END_ROD, x, y, z,
                Math.cos(angle) * 0.08, 0.08, Math.sin(angle) * 0.08);
        }

        // 环绕光环
        for (int i = 0; i < 60; i++) {
            double angle = i * Math.PI * 2 / 60;
            double radius = 1.2;
            double x = center.x + Math.cos(angle) * radius;
            double z = center.z + Math.sin(angle) * radius;
            double y = center.y + 0.2;

            mc.world.addParticle(ParticleTypes.GLOW, x, y, z, 0, 0.1, 0);
        }

        // 爆炸式粒子
        for (int i = 0; i < 40; i++) {
            double vx = (random.nextDouble() - 0.5) * 0.8;
            double vz = (random.nextDouble() - 0.5) * 0.8;
            double vy = random.nextDouble() * 0.6;

            mc.world.addParticle(ParticleTypes.TOTEM_OF_UNDYING,
                center.x, center.y + 1.0, center.z, vx, vy, vz);
        }

        // 心形粒子
        for (int i = 0; i < 15; i++) {
            double offset = random.nextDouble() * Math.PI * 2;
            mc.world.addParticle(ParticleTypes.HEART,
                center.x + Math.cos(offset) * 0.5,
                center.y + 1.2 + random.nextDouble() * 0.5,
                center.z + Math.sin(offset) * 0.5,
                0, 0.05, 0);
        }
    }

    // 受伤粒子效果
    private void spawnDamageParticles(Vec3d center) {
        if (mc.world == null) return;

        for (int i = 0; i < 20; i++) {
            double vx = (random.nextDouble() - 0.5) * 0.4;
            double vz = (random.nextDouble() - 0.5) * 0.4;
            double vy = random.nextDouble() * 0.5;

            mc.world.addParticle(ParticleTypes.DAMAGE_INDICATOR,
                center.x + (random.nextDouble() - 0.5) * 0.6,
                center.y + random.nextDouble() * 1.5,
                center.z + (random.nextDouble() - 0.5) * 0.6,
                vx, vy, vz);
        }

        for (int i = 0; i < 10; i++) {
            mc.world.addParticle(ParticleTypes.SWEEP_ATTACK,
                center.x + (random.nextDouble() - 0.5) * 0.8,
                center.y + random.nextDouble() * 1.2,
                center.z + (random.nextDouble() - 0.5) * 0.8,
                0, 0, 0);
        }
    }

    private void handleDeath() {
        if (fakePlayer == null) return;
        fakePlayer.setHealth(0);
        if (autoRespawn.get()) {
            deathPos = fakePlayer.getPos();
            deathTick = respawnDelay.get();
            info("将在 " + deathTick + " tick 后复活");
        }
    }

    private void respawnFakePlayer() {
        if (fakePlayer == null) return;
        fakePlayer.setPosition(deathPos.x, deathPos.y + 1, deathPos.z);
        fakePlayer.setHealth(health.get().floatValue());
        fakePlayer.setVelocity(Vec3d.ZERO);
        fakePlayer.hurtTime = 0;
        equipTotems();
        deathTick = -1;
        info("假人已复活，血量: " + fakePlayer.getHealth());
    }

    private void updatePrevious() {
        fakePlayer.prevX = fakePlayer.getX();
        fakePlayer.prevY = fakePlayer.getY();
        fakePlayer.prevZ = fakePlayer.getZ();
        fakePlayer.prevYaw = fakePlayer.getYaw();
        fakePlayer.prevPitch = fakePlayer.getPitch();
    }

    private void updateMovement() {
        Vec3d vel = fakePlayer.getVelocity();
        boolean isGrounded = fakePlayer.isOnGround();

        switch (moveMode.get()) {
            case None -> fakePlayer.setVelocity(0, vel.y, 0);
            case Random -> {
                if (--changeDirectionTick <= 0) {
                    randomizeDirection();
                    changeDirectionTick = 40 + random.nextInt(40);
                }
                vel = new Vec3d(moveDirection.x * moveSpeed.get(), vel.y, moveDirection.z * moveSpeed.get());
                fakePlayer.setVelocity(vel);
                if (isGrounded && random.nextDouble() < jumpChance.get()) {
                    fakePlayer.setVelocity(fakePlayer.getVelocity().x, 0.42, fakePlayer.getVelocity().z);
                }
                faceDirection(moveDirection);
            }
            case Circle -> {
                circleAngle += moveSpeed.get() * 0.08;
                if (circleAngle > Math.PI * 2) circleAngle -= Math.PI * 2;
                Vec3d center = mc.player.getPos();
                double targetX = center.x + Math.cos(circleAngle) * circleRadius.get();
                double targetZ = center.z + Math.sin(circleAngle) * circleRadius.get();
                Vec3d dir = new Vec3d(targetX - fakePlayer.getX(), 0, targetZ - fakePlayer.getZ()).normalize();
                vel = new Vec3d(dir.x * moveSpeed.get(), vel.y, dir.z * moveSpeed.get());
                fakePlayer.setVelocity(vel);
                if (isGrounded && random.nextDouble() < jumpChance.get()) {
                    fakePlayer.setVelocity(fakePlayer.getVelocity().x, 0.42, fakePlayer.getVelocity().z);
                }
                faceDirection(dir);
            }
            case Follow -> {
                Vec3d toPlayer = mc.player.getPos().subtract(fakePlayer.getPos());
                double dist = toPlayer.length();
                if (dist > 1.5) {
                    Vec3d dir = new Vec3d(toPlayer.x, 0, toPlayer.z).normalize();
                    double speed = moveSpeed.get();
                    if (dist > 5) speed *= 1.2;
                    vel = new Vec3d(dir.x * speed, vel.y, dir.z * speed);
                    fakePlayer.setVelocity(vel);
                    if (isGrounded && dist > 2.5 && random.nextDouble() < jumpChance.get()) {
                        fakePlayer.setVelocity(fakePlayer.getVelocity().x, 0.42, fakePlayer.getVelocity().z);
                    }
                    faceDirection(dir);
                } else {
                    fakePlayer.setVelocity(0, vel.y, 0);
                }
            }
            case Strafe -> {
                if (strafeStartPos == null) strafeStartPos = fakePlayer.getPos();
                if (strafeStartPos.distanceTo(fakePlayer.getPos()) > strafeDistance.get()) {
                    strafeAngle += Math.PI / 2;
                    strafeStartPos = fakePlayer.getPos();
                }
                Vec3d center = strafeStartPos;
                double targetX = center.x + Math.cos(strafeAngle) * strafeDistance.get();
                double targetZ = center.z + Math.sin(strafeAngle) * strafeDistance.get();
                Vec3d dir = new Vec3d(targetX - fakePlayer.getX(), 0, targetZ - fakePlayer.getZ()).normalize();
                vel = new Vec3d(dir.x * moveSpeed.get(), vel.y, dir.z * moveSpeed.get());
                fakePlayer.setVelocity(vel);
                if (isGrounded && random.nextDouble() < jumpChance.get()) {
                    fakePlayer.setVelocity(fakePlayer.getVelocity().x, 0.42, fakePlayer.getVelocity().z);
                }
                faceDirection(dir);
            }
        }
    }

    private void applyPhysics() {
        Vec3d vel = fakePlayer.getVelocity();
        boolean isGrounded = fakePlayer.isOnGround();

        if (applyGravity.get() && !isGrounded) {
            vel = vel.add(0, -0.08, 0);
            vel = vel.multiply(0.98);
        }
        if (isGrounded) {
            double friction = groundFriction.get();
            vel = vel.multiply(friction, 1.0, friction);
        }
        if (!isGrounded && applyGravity.get()) vel = vel.multiply(0.99);

        double newX = fakePlayer.getX() + vel.x;
        double newY = fakePlayer.getY() + vel.y;
        double newZ = fakePlayer.getZ() + vel.z;

        if (collision.get()) {
            Box xBox = fakePlayer.getBoundingBox().offset(vel.x, 0, 0);
            if (!mc.world.isSpaceEmpty(fakePlayer, xBox)) {
                vel = new Vec3d(0, vel.y, vel.z);
                newX = fakePlayer.getX();
            }
            Box zBox = fakePlayer.getBoundingBox().offset(0, 0, vel.z);
            if (!mc.world.isSpaceEmpty(fakePlayer, zBox)) {
                vel = new Vec3d(vel.x, vel.y, 0);
                newZ = fakePlayer.getZ();
            }
            Box yBox = fakePlayer.getBoundingBox().offset(0, vel.y, 0);
            if (!mc.world.isSpaceEmpty(fakePlayer, yBox)) {
                if (vel.y < 0) {
                    fakePlayer.setOnGround(true);
                    vel = new Vec3d(vel.x, 0, vel.z);
                    newY = Math.floor(fakePlayer.getY()) + 0.0001;
                } else {
                    vel = new Vec3d(vel.x, -vel.y * 0.3, vel.z);
                }
            }
        }

        fakePlayer.setPosition(newX, newY, newZ);
        fakePlayer.setVelocity(vel);
        Box feetBox = fakePlayer.getBoundingBox();
        Box groundCheckBox = new Box(feetBox.minX, feetBox.minY - 0.1, feetBox.minZ,
            feetBox.maxX, feetBox.minY, feetBox.maxZ);
        boolean onGround = !mc.world.isSpaceEmpty(fakePlayer, groundCheckBox);
        fakePlayer.setOnGround(onGround);

        if (fakePlayer.getY() < -64) fakePlayer.setPosition(fakePlayer.getX(), 320, fakePlayer.getZ());
        if (fakePlayer.getY() > 320) fakePlayer.setPosition(fakePlayer.getX(), 256, fakePlayer.getZ());
    }

    private void randomizeDirection() {
        double angle = random.nextDouble() * Math.PI * 2;
        moveDirection = new Vec3d(Math.cos(angle), 0, Math.sin(angle));
    }

    private void faceDirection(Vec3d dir) {
        if (dir.length() < 0.01) return;
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        fakePlayer.setYaw(yaw);
        fakePlayer.bodyYaw = yaw;
        fakePlayer.headYaw = yaw;
    }
}
