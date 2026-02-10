package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.entity.DamageUtils;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;

import net.minecraft.entity.*;
import net.minecraft.entity.mob.*;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import org.apache.commons.lang3.mutable.MutableDouble;

import java.util.List;
import java.util.Set;

/**
 * KillAuraPro - 增强版自动攻击模块
 *
 * ✅ 反作弊兼容（Grim安全）
 * ✅ 实体过滤系统（中立生物判断）
 * ✅ 精确的攻击冷却计算
 * ✅ 事件优先级处理
 * ✅ 武器系统完善
 */
public class KillAuraPlus extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgFilter = settings.createGroup("过滤");
    private final SettingGroup sgWeapon = settings.createGroup("武器");
    private final SettingGroup sgAttack = settings.createGroup("攻击");

    // ========== 通用设置 ==========
    private final Setting<TargetMode> targetMode = sgGeneral.add(new EnumSetting.Builder<TargetMode>()
        .name("目标模式")
        .description("选择优先攻击的目标方式")
        .defaultValue(TargetMode.血量优先)
        .build());

    private final Setting<RotationType> rotationType = sgGeneral.add(new EnumSetting.Builder<RotationType>()
        .name("旋转类型")
        .description("客户端旋转、发包旋转或双旋转")
        .defaultValue(RotationType.发包旋转)
        .build());

    private final Setting<RotationMode> rotationMode = sgGeneral.add(new EnumSetting.Builder<RotationMode>()
        .name("旋转模式")
        .description("攻击时旋转或持续旋转")
        .defaultValue(RotationMode.攻击时旋转)
        .build());

    private final Setting<Double> attackRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("攻击范围")
        .description("最大攻击距离（方块）")
        .defaultValue(4.0)
        .min(2.0)
        .sliderMax(6.0)
        .build());

    private final Setting<Boolean> throughWalls = sgGeneral.add(new BoolSetting.Builder()
        .name("穿墙攻击")
        .description("是否可以通过墙壁攻击")
        .defaultValue(false)
        .build());

    // ========== 过滤设置 ==========
    private final Setting<Set<EntityType<?>>> entities = sgFilter.add(new EntityTypeListSetting.Builder()
        .name("攻击目标")
        .description("选择攻击哪些类型的实体")
        .onlyAttackable()
        .defaultValue(EntityType.PLAYER)
        .build());

    private final Setting<Boolean> ignoreFriends = sgFilter.add(new BoolSetting.Builder()
        .name("无视好友")
        .description("不攻击好友列表中的玩家")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> ignoreInvisible = sgFilter.add(new BoolSetting.Builder()
        .name("无视隐身")
        .description("不攻击隐身的实体")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> ignorePassive = sgFilter.add(new BoolSetting.Builder()
        .name("忽略中立生物")
        .description("不攻击未被激怒的中立生物")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> ignoreNamed = sgFilter.add(new BoolSetting.Builder()
        .name("无视命名生物")
        .description("不攻击有自定义名称的实体")
        .defaultValue(false)
        .build());

    private final Setting<Double> maxHealth = sgFilter.add(new DoubleSetting.Builder()
        .name("最大血量")
        .description("只攻击血量低于此值的实体")
        .defaultValue(36.0)
        .min(0.0)
        .sliderMax(100.0)
        .build());

    // ========== 武器设置 ==========
    private final Setting<WeaponType> weaponType = sgWeapon.add(new EnumSetting.Builder<WeaponType>()
        .name("武器类型")
        .description("使用的武器类型")
        .defaultValue(WeaponType.剑)
        .build());

    private final Setting<SwitchMode> switchMode = sgWeapon.add(new EnumSetting.Builder<SwitchMode>()
        .name("切换模式")
        .description("武器切换方式")
        .defaultValue(SwitchMode.静默切换)
        .build());

    private final Setting<Boolean> autoSwitch = sgWeapon.add(new BoolSetting.Builder()
        .name("自动切换")
        .description("没有合适武器时自动切换")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> checkWeapon = sgWeapon.add(new BoolSetting.Builder()
        .name("检查武器")
        .description("检查当前武器是否适合攻击")
        .defaultValue(true)
        .build());

    // ========== 攻击设置 ==========
    private final Setting<Boolean> useCooldown = sgAttack.add(new BoolSetting.Builder()
        .name("使用冷却")
        .description("基于武器攻击速度计算冷却时间")
        .defaultValue(true)
        .build());

    private final Setting<Double> attackDelay = sgAttack.add(new DoubleSetting.Builder()
        .name("攻击延迟")
        .description("攻击间隔（秒），如果未使用冷却则使用此值")
        .defaultValue(0.5)
        .min(0.0)
        .sliderMax(2.0)
        .visible(() -> !useCooldown.get())
        .build());

    private final Setting<Boolean> swing = sgAttack.add(new BoolSetting.Builder()
        .name("挥动动画")
        .description("显示挥动动画")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> multiHit = sgAttack.add(new BoolSetting.Builder()
        .name("多重攻击")
        .description("一次攻击多个目标")
        .defaultValue(false)
        .build());

    // ========== 内部变量 ==========
    private long lastAttackTime = 0;
    private LivingEntity target = null;
    private boolean swapped = false;
    private int lastSlot = -1;

    public KillAuraPlus() {
        super(AddonTemplate.CATEGORY, "自动攻击专业版", "增强版自动攻击模块，反作弊友好");
    }

    @Override
    public void onActivate() {
        lastAttackTime = 0;
        target = null;
        swapped = false;
        lastSlot = -1;
    }

    @Override
    public void onDeactivate() {
        if (swapped && lastSlot >= 0) {
            InvUtils.swap(lastSlot, false);
        }
        target = null;
    }

    // 高优先级处理tick事件
    @EventHandler(priority = EventPriority.HIGH)
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null || mc.player.isDead()) return;

        updateTarget();

        if (target == null) {
            // 没有目标时重置旋转
            if (swapped && lastSlot >= 0) {
                InvUtils.swap(lastSlot, false);
                swapped = false;
            }
            return;
        }

        // 检查距离
        double distance = mc.player.squaredDistanceTo(target);
        if (distance > attackRange.get() * attackRange.get()) {
            target = null;
            return;
        }

        // 持续旋转处理
        if (rotationMode.get() == RotationMode.持续旋转) {
            float[] rotations = calculateRotations(target);
            float yaw = rotations[0];
            float pitch = rotations[1];

            switch (rotationType.get()) {
                case 发包旋转:
                    sendPacketRotation(yaw, pitch);
                    break;
                case 客户端旋转:
                    Rotations.rotate(yaw, pitch, null);
                    break;
                case 双旋转:
                    Rotations.rotate(yaw, pitch, () -> sendPacketRotation(yaw, pitch));
                    break;
            }
        }

        // 检查攻击冷却
        if (!canAttack()) return;

        // 攻击时处理武器
        if (!handleWeapon()) return;

        // 执行攻击
        performAttack();

        // 处理武器切换回来
        handlePostAttack();
    }

    // ========== 目标选择 ==========
    private void updateTarget() {
        List<LivingEntity> entities = mc.world.getEntitiesByClass(
            LivingEntity.class,
            mc.player.getBoundingBox().expand(attackRange.get()),
            this::isValidTarget
        );

        if (entities.isEmpty()) {
            target = null;
            return;
        }

        // 根据目标模式选择最佳目标
        target = entities.stream()
            .min((a, b) -> {
                double scoreA = calculateTargetScore(a);
                double scoreB = calculateTargetScore(b);
                return Double.compare(scoreA, scoreB);
            })
            .orElse(null);
    }

    private boolean isValidTarget(LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.equals(mc.player)) return false;
        if (entity.isRemoved()) return false;

        // 实体类型过滤
        if (!entities.get().contains(entity.getType())) return false;

        // 距离检查
        if (mc.player.squaredDistanceTo(entity) > attackRange.get() * attackRange.get()) return false;

        // 视野检查（如果不穿墙）
        if (!throughWalls.get() && !mc.player.canSee(entity)) return false;

        // 血量过滤
        if (entity.getHealth() > maxHealth.get()) return false;

        // 隐身检查
        if (ignoreInvisible.get() && entity.isInvisible()) return false;

        // 命名检查
        if (ignoreNamed.get() && entity.hasCustomName()) return false;

        // 中立生物检查
        if (ignorePassive.get() && isPassiveNeutral(entity)) return false;

        // 玩家特殊检查
        if (entity instanceof PlayerEntity player) {
            if (player.isCreative() || player.isSpectator()) return false;
            if (ignoreFriends.get() && Friends.get().isFriend(player)) return false;
        }

        return true;
    }

    private boolean isPassiveNeutral(LivingEntity entity) {
        if (entity instanceof EndermanEntity enderman) {
            return !enderman.isAngry();
        }
        if (entity instanceof ZombifiedPiglinEntity piglin) {
            return !piglin.isAttacking();
        }
        if (entity instanceof WolfEntity wolf) {
            return !wolf.isAttacking();
        }
        if (entity instanceof SpiderEntity spider) {
            return !spider.isAttacking();
        }
        return false;
    }

    private double calculateTargetScore(LivingEntity entity) {
        double distance = mc.player.squaredDistanceTo(entity);
        float health = entity.getHealth();

        return switch (targetMode.get()) {
            case 血量优先 -> health; // 血量越低越好
            case 角度优先 -> {
                float[] rotations = calculateRotations(entity);
                float currentYaw = mc.player.getYaw();
                float diff = Math.abs(MathHelper.wrapDegrees(rotations[0] - currentYaw));
                yield diff;
            }
            case 距离优先 -> distance;
            default -> health * 100 + distance; // 综合评分
        };
    }

    // ========== 攻击冷却计算 ==========
    private boolean canAttack() {
        if (!useCooldown.get()) {
            long currentTime = System.currentTimeMillis();
            return (currentTime - lastAttackTime) >= (attackDelay.get() * 1000);
        }

        // 基于武器攻击速度计算冷却
        ItemStack weaponStack = mc.player.getMainHandStack();
        MutableDouble attackSpeed = new MutableDouble(mc.player.getAttributeBaseValue(EntityAttributes.GENERIC_ATTACK_SPEED));

        // 应用武器属性
        AttributeModifiersComponent attributeModifiers = weaponStack.get(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        if (attributeModifiers != null) {
            attributeModifiers.applyModifiers(EquipmentSlot.MAINHAND, (entry, modifier) -> {
                if (entry == EntityAttributes.GENERIC_ATTACK_SPEED) {
                    attackSpeed.add(modifier.value());
                }
            });
        }

        double attackCooldownTicks = 1.0 / attackSpeed.getValue() * 20.0;
        double attackCooldownMs = attackCooldownTicks * 50.0; // 每tick 50ms

        long currentTime = System.currentTimeMillis();
        return (currentTime - lastAttackTime) >= attackCooldownMs;
    }

    // ========== 武器处理 ==========
    private boolean handleWeapon() {
        if (!checkWeapon.get() && !autoSwitch.get()) return true;

        // 获取最佳武器槽位
        int bestSlot = findBestWeaponSlot();
        if (bestSlot < 0) return false; // 没有合适武器

        // 检查当前武器是否合适
        ItemStack current = mc.player.getMainHandStack();
        ItemStack best = mc.player.getInventory().getStack(bestSlot);

        if (isBetterWeapon(best, current)) {
            switchWeapon(bestSlot);
            return true;
        }

        return isWeaponSuitable(current);
    }

    private int findBestWeaponSlot() {
        int bestSlot = -1;
        double bestDamage = -1;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.isEmpty()) continue;

            if (!isWeaponSuitable(stack)) continue;

            double damage = DamageUtils.getAttackDamage(mc.player, target, stack);
            if (damage > bestDamage) {
                bestDamage = damage;
                bestSlot = i;
            }
        }

        return bestSlot;
    }

    private boolean isWeaponSuitable(ItemStack stack) {
        Item item = stack.getItem();

        return switch (weaponType.get()) {
            case 剑 -> item instanceof SwordItem;
            case 斧 -> item instanceof AxeItem;
            case 锤子 -> item instanceof MaceItem;
            case 任意 ->
                item instanceof SwordItem ||
                    item instanceof AxeItem ||
                    item instanceof MaceItem ||
                    item instanceof TridentItem;
        };
    }

    private boolean isBetterWeapon(ItemStack newWeapon, ItemStack currentWeapon) {
        if (newWeapon.isEmpty()) return false;
        if (currentWeapon.isEmpty()) return true;

        double newDamage = DamageUtils.getAttackDamage(mc.player, target, newWeapon);
        double currentDamage = DamageUtils.getAttackDamage(mc.player, target, currentWeapon);

        return newDamage > currentDamage;
    }

    private void switchWeapon(int slot) {
        if (slot == mc.player.getInventory().selectedSlot) return;

        lastSlot = mc.player.getInventory().selectedSlot;

        switch (switchMode.get()) {
            case 静默切换 -> {
                InvUtils.swap(slot, true);
                swapped = true;
            }
            case 普通切换 -> {
                mc.player.getInventory().selectedSlot = slot;
                swapped = false;
            }
            case 禁用切换 -> {
                // 不切换
            }
        }
    }

    private void handlePostAttack() {
        if (swapped && lastSlot >= 0) {
            InvUtils.swap(lastSlot, false);
            swapped = false;
        }
    }

    // ========== 攻击执行 ==========
    private void performAttack() {
        if (target == null || !target.isAlive()) return;

        float[] rotations = calculateRotations(target);
        float yaw = rotations[0];
        float pitch = rotations[1];

        // 根据旋转类型执行攻击
        switch (rotationType.get()) {
            case 客户端旋转:
                Rotations.rotate(yaw, pitch, () -> attackEntity(target));
                break;
            case 发包旋转:
                sendAttackPacket(yaw, pitch, target);
                break;
            case 双旋转:
                Rotations.rotate(yaw, pitch, () -> sendAttackPacket(yaw, pitch, target));
                break;
        }

        // 更新攻击时间
        lastAttackTime = System.currentTimeMillis();
    }

    private void attackEntity(LivingEntity entity) {
        if (mc.interactionManager == null) return;

        mc.interactionManager.attackEntity(mc.player, entity);
        if (swing.get()) {
            mc.player.swingHand(Hand.MAIN_HAND);
        }
    }

    private void sendAttackPacket(float yaw, float pitch, LivingEntity target) {
        if (mc.getNetworkHandler() == null) return;

        // 先同步旋转
        mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.Full(
            mc.player.getX(),
            mc.player.getY(),
            mc.player.getZ(),
            yaw, pitch,
            mc.player.isOnGround()
        ));

        // 攻击实体
        attackEntity(target);
    }

    private void sendPacketRotation(float yaw, float pitch) {
        if (mc.getNetworkHandler() == null) return;

        mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.LookAndOnGround( // 这里已修改
            yaw, pitch,
            mc.player.isOnGround()
        ));
    }
    // ========== 辅助方法 ==========
    private float[] calculateRotations(LivingEntity entity) {
        Vec3d eyes = mc.player.getEyePos();
        Box box = entity.getBoundingBox();

        // 获取碰撞箱最近点（更精确的攻击点）
        double x = MathHelper.clamp(eyes.x, box.minX, box.maxX);
        double y = MathHelper.clamp(eyes.y, box.minY, box.maxY);
        double z = MathHelper.clamp(eyes.z, box.minZ, box.maxZ);

        Vec3d closestPoint = new Vec3d(x, y, z);

        double dx = closestPoint.x - eyes.x;
        double dy = closestPoint.y - eyes.y;
        double dz = closestPoint.z - eyes.z;
        double distXZ = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, distXZ));

        return new float[]{yaw, pitch};
    }

    // ========== 枚举类型 ==========
    public enum TargetMode {
        血量优先, 角度优先, 距离优先, 综合评分
    }

    public enum RotationMode {
        攻击时旋转, 持续旋转
    }

    public enum RotationType {
        客户端旋转, 发包旋转, 双旋转
    }

    public enum SwitchMode {
        禁用切换, 普通切换, 静默切换
    }

    public enum WeaponType {
        剑, 斧, 锤子, 任意
    }
}
