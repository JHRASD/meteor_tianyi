package com.example.addon.modules;

import com.example.addon.Manager.RotationManager;
import com.example.addon.TianyiAddon;
import com.example.addon.events.impl.RotationEvent;
import com.example.addon.utils.combat.CombatUtil;
import com.example.addon.utils.entity.PlayerEntityPredict;
import com.example.addon.utils.player.InventoryUtil;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.passive.WanderingTraderEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.Items;
import net.minecraft.item.SwordItem;
import net.minecraft.util.math.Vec3d;

public class KillAura extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgTarget = settings.createGroup("目标");
    private final SettingGroup sgRotate = settings.createGroup("旋转");
    private final SettingGroup sgPredict = settings.createGroup("预测");
    private final SettingGroup sgMace = settings.createGroup("重锤秒切");

    public enum TargetMode { Distance, Health }

    // ---- 通用 ----
    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("攻击范围").defaultValue(3.0).min(1.0).max(7.0).build());
    private final Setting<Double> cooldown = sgGeneral.add(new DoubleSetting.Builder()
        .name("攻击间隔（秒）").defaultValue(0.65).min(0.5).max(2.0).build());
    private final Setting<Boolean> weaponOnly = sgGeneral.add(new BoolSetting.Builder()
        .name("仅武器").defaultValue(true).build());
    private final Setting<Boolean> autoSword = sgGeneral.add(new BoolSetting.Builder()
        .name("自动切剑").defaultValue(true).build());

    // ---- 目标 ----
    private final Setting<Boolean> players = sgTarget.add(new BoolSetting.Builder()
        .name("玩家").defaultValue(true).build());
    private final Setting<Boolean> mobs = sgTarget.add(new BoolSetting.Builder()
        .name("怪物").defaultValue(true).build());
    private final Setting<Boolean> animals = sgTarget.add(new BoolSetting.Builder()
        .name("动物").defaultValue(false).build());
    private final Setting<Boolean> villagers = sgTarget.add(new BoolSetting.Builder()
        .name("村民").defaultValue(false).build());
    private final Setting<Boolean> slimes = sgTarget.add(new BoolSetting.Builder()
        .name("史莱姆").defaultValue(true).build());
    private final Setting<TargetMode> targetMode = sgTarget.add(new EnumSetting.Builder<TargetMode>()
        .name("目标模式").defaultValue(TargetMode.Distance).build());

    // ---- 旋转 ----
    private final Setting<Boolean> rotate = sgRotate.add(new BoolSetting.Builder()
        .name("旋转").defaultValue(true).build());
    private final Setting<Boolean> yawStep = sgRotate.add(new BoolSetting.Builder()
        .name("平滑旋转").defaultValue(true).build());
    private final Setting<Double> steps = sgRotate.add(new DoubleSetting.Builder()
        .name("步进").defaultValue(0.3).range(0.0, 1.0).visible(() -> yawStep.get()).build());
    private final Setting<Double> priority = sgRotate.add(new DoubleSetting.Builder()
        .name("优先级").defaultValue(100).range(0, 200).visible(() -> yawStep.get()).build());

    // ---- 预测 ----
    private final Setting<Boolean> predict = sgPredict.add(new BoolSetting.Builder()
        .name("启用预测").defaultValue(true).build());
    private final Setting<Integer> predictTicks = sgPredict.add(new IntSetting.Builder()
        .name("预测tick").defaultValue(10).min(1).max(40)
        .visible(() -> predict.get()).build());
    private final Setting<Integer> simulation = sgPredict.add(new IntSetting.Builder()
        .name("模拟精度").defaultValue(3).min(1).max(10)
        .visible(() -> predict.get()).build());
    private final Setting<Boolean> step = sgPredict.add(new BoolSetting.Builder()
        .name("跨步").defaultValue(true)
        .visible(() -> predict.get()).build());
    private final Setting<Boolean> doubleStep = sgPredict.add(new BoolSetting.Builder()
        .name("双步跨越").defaultValue(false)
        .visible(() -> predict.get()).build());
    private final Setting<Boolean> jump = sgPredict.add(new BoolSetting.Builder()
        .name("跳跃").defaultValue(false)
        .visible(() -> predict.get()).build());
    private final Setting<Boolean> inBlockPause = sgPredict.add(new BoolSetting.Builder()
        .name("方块内暂停").defaultValue(true)
        .visible(() -> predict.get()).build());

    // ---- 重锤秒切 ----
    private final Setting<Boolean> maceSpoof = sgMace.add(new BoolSetting.Builder()
        .name("重锤秒切").defaultValue(false).build());
    private final Setting<Integer> maceDelay = sgMace.add(new IntSetting.Builder()
        .name("秒切延迟(ms)").defaultValue(50).min(0).max(100)
        .visible(maceSpoof::get).build());
    private final Setting<Boolean> maceDebug = sgMace.add(new BoolSetting.Builder()
        .name("调试").defaultValue(false)
        .visible(maceSpoof::get).build());

    private Entity target;
    private PlayerEntityPredict targetPredict;
    private long lastAttackTime = 0;  // ★ 攻击冷却计时

    public KillAura() {
        super(TianyiAddon.CATEGORY, "自动攻击1", "重击杀戮光环");
        RotationManager.INSTANCE.on(RotationEvent.class, this::onRotation);
    }

    @Override
    public void onDeactivate() {
        target = null;
        targetPredict = null;
    }

    private void onRotation(RotationEvent event) {
        if (!isActive() || !rotate.get() || target == null) return;
        Vec3d aim = getAttackVec(target);
        if (aim == null) return;
        if (yawStep.get()) {
            event.setTarget(aim, steps.get().floatValue(), priority.get().floatValue());
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        // ★ 冷却检查
        if (System.currentTimeMillis() - lastAttackTime < cooldown.get() * 1000) return;

        if (weaponOnly.get() && !isHoldingWeapon()) {
            target = null;
            return;
        }

        // 找原始目标
        Entity rawTarget = findTarget(range.get());
        if (rawTarget == null) {
            target = null;
            targetPredict = null;
            return;
        }

        // 预测目标位置
        if (predict.get() && rawTarget instanceof PlayerEntity player) {
            targetPredict = new PlayerEntityPredict(player, 0.42, predictTicks.get(),
                simulation.get(), step.get(), doubleStep.get(), jump.get(), inBlockPause.get());
            target = targetPredict.predict;
        } else {
            target = rawTarget;
        }

        // 自动切剑
        int oldSlot = mc.player.getInventory().selectedSlot;
        boolean switched = false;
        if (autoSword.get() && !isHoldingWeapon()) {
            int swordSlot = findSwordInHotbar();
            if (swordSlot != -1) {
                mc.player.getInventory().selectedSlot = swordSlot;
                switched = true;
            }
        }

        // ★ 攻击（带重锤秒切）
        if (maceSpoof.get()) {
            attackWithMaceSpoof(target);
        } else {
            CombatUtil.attack(target, rotate.get(), cooldown.get(), !yawStep.get(), true);
        }

        lastAttackTime = System.currentTimeMillis();  // ★ 记录攻击时间

        // 切回
        if (switched) {
            mc.player.getInventory().selectedSlot = oldSlot;
        }
    }

    @EventHandler
    private void onTickPost(TickEvent.Post event) {
        CombatUtil.onPostTick();
    }

    // ★★★ 重锤秒切核心方法 ★★★
    private void attackWithMaceSpoof(Entity target) {
        int maceSlot = getMaceSlot();
        if (maceSlot == -1) {
            CombatUtil.attack(target, rotate.get(), cooldown.get(), !yawStep.get(), true);
            if (maceDebug.get()) info("§c未找到重锤，使用普通攻击");
            return;
        }

        int oldSlot = mc.player.getInventory().selectedSlot;

        if (maceDebug.get()) info("§6秒切: 攻击→换重锤(" + (maceSlot + 1) + ")→切回");

        // ★ 1. 攻击（使用正常冷却检查）
        CombatUtil.attack(target, rotate.get(), 0, !yawStep.get(), true);

        // ★ 2. 立即切换重锤
        InventoryUtil.switchToSlot(maceSlot);

        // ★ 3. 延迟后切回
        new Thread(() -> {
            try {
                Thread.sleep(maceDelay.get());
            } catch (InterruptedException ignored) {}
            mc.execute(() -> {
                InventoryUtil.switchToSlot(oldSlot);
                if (maceDebug.get()) info("§7切回槽位 " + (oldSlot + 1));
            });
        }).start();
    }

    private int getMaceSlot() {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).getItem() == Items.MACE) return i;
        }
        return -1;
    }

    private Entity findTarget(double range) {
        Entity best = null;
        double bestVal = Double.MAX_VALUE;

        for (Entity entity : mc.world.getEntities()) {
            if (entity == mc.player || !entity.isAlive()) continue;
            if (!isValidType(entity)) continue;

            Vec3d hit = getAttackVec(entity);
            if (hit == null) continue;
            double dist = mc.player.getEyePos().distanceTo(hit);
            if (dist > range) continue;
            if (entity instanceof LivingEntity le && le.hurtTime > 10) continue;

            double score = switch (targetMode.get()) {
                case Health -> entity instanceof LivingEntity le ? le.getHealth() + le.getAbsorptionAmount() : 10;
                case Distance -> dist;
            };

            if (score < bestVal) {
                bestVal = score;
                best = entity;
            }
        }
        return best;
    }

    private boolean isValidType(Entity entity) {
        if (entity instanceof PlayerEntity) return players.get();
        if (entity instanceof SlimeEntity) return slimes.get();
        if (entity instanceof VillagerEntity || entity instanceof WanderingTraderEntity) return villagers.get();
        if (entity instanceof AnimalEntity) return animals.get();
        if (entity instanceof MobEntity) return mobs.get();
        return false;
    }

    private Vec3d getAttackVec(Entity entity) {
        if (entity == null) return null;
        if (entity instanceof LivingEntity le) return le.getEyePos();
        return entity.getBoundingBox().getCenter().add(0, entity.getHeight() * 0.85, 0);
    }

    private boolean isHoldingWeapon() {
        var item = mc.player.getMainHandStack().getItem();
        return item instanceof SwordItem || item instanceof AxeItem;
    }

    private int findSwordInHotbar() {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).getItem() instanceof SwordItem) return i;
        }
        return -1;
    }

    @Override
    public String getInfoString() {
        if (target == null) return null;
        if (target instanceof PlayerEntity p) return p.getName().getString();
        return target.getName().getString();
    }
}
