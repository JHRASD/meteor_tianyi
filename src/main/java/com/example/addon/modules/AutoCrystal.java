package com.example.addon.modules;

import com.example.addon.Manager.RotationManager;
import com.example.addon.TianyiAddon;
import com.example.addon.events.impl.RotationEvent;
import com.example.addon.utils.combat.CombatUtil;
import com.example.addon.utils.entity.PlayerEntityPredict;
import com.example.addon.utils.math.ExplosionUtil;
import com.example.addon.utils.math.DamageUtils;
import com.example.addon.utils.math.Timer;
import com.example.addon.utils.player.EntityUtil;
import com.example.addon.utils.player.InventoryUtil;
import com.example.addon.utils.world.BlockUtil;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;
import java.util.*;

public class AutoCrystal extends Module {
    public static AutoCrystal INSTANCE;
    public enum RotateMode { Smooth, Instant, None }
    public enum SwapMode { None, Normal, Silent, Inventory }
    public enum PreferMode { PreferCrystal, PreferAnchor }

    private final SettingGroup sgGeneral = settings.createGroup("通用");
    private final SettingGroup sgPlace = settings.createGroup("放置");
    private final SettingGroup sgBreak = settings.createGroup("破坏");
    private final SettingGroup sgRotate = settings.createGroup("旋转");
    private final SettingGroup sgBase = settings.createGroup("底座");
    private final SettingGroup sgProtect = settings.createGroup("自我保护");
    private final SettingGroup sgPredict = settings.createGroup("预测");
    private final SettingGroup sgExtra = settings.createGroup("额外");
    private final SettingGroup sgRender = settings.createGroup("渲染");

    // ---- 通用 ----
    private final Setting<Double> targetRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("目标范围").defaultValue(8.0).min(0).sliderMax(20).build());
    private final Setting<Double> minDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("最低伤害").defaultValue(4.0).min(0).sliderMax(36).build());
    private final Setting<Double> maxSelf = sgGeneral.add(new DoubleSetting.Builder()
        .name("最大自伤").defaultValue(8.0).min(0).sliderMax(36).build());
    private final Setting<Double> reserve = sgGeneral.add(new DoubleSetting.Builder()
        .name("保留血量").defaultValue(2.0).min(0).sliderMax(10).build());
    private final Setting<Boolean> balance = sgGeneral.add(new BoolSetting.Builder()
        .name("平衡").defaultValue(true).build());
    private final Setting<Double> balanceOffset = sgGeneral.add(new DoubleSetting.Builder()
        .name("平衡偏移").defaultValue(0.0).range(-20.0, 20.0).visible(balance::get).build());
    private final Setting<PreferMode> preferMode = sgGeneral.add(new EnumSetting.Builder<PreferMode>()
        .name("优先模式").defaultValue(PreferMode.PreferCrystal).build());

    // ---- 致死覆盖 ----
    private final Setting<Boolean> lethalOverride = sgGeneral.add(new BoolSetting.Builder()
        .name("致死覆盖").defaultValue(false).build());
    private final Setting<Double> lethalHealth = sgGeneral.add(new DoubleSetting.Builder()
        .name("触发血量").defaultValue(7.0).min(0).sliderMax(36).visible(lethalOverride::get).build());
    private final Setting<Double> lethalMinDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("致死最低伤害").defaultValue(1.5).min(0).sliderMax(36).visible(lethalOverride::get).build());

    // ---- 破甲 ----
    private final Setting<Boolean> armorBreaker = sgGeneral.add(new BoolSetting.Builder()
        .name("破甲").defaultValue(false).build());
    private final Setting<Integer> maxDurable = sgGeneral.add(new IntSetting.Builder()
        .name("最大耐久").defaultValue(8).min(0).max(100).visible(armorBreaker::get).build());
    private final Setting<Double> armorMinDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("破甲最低伤害").defaultValue(3.0).min(0).sliderMax(36).visible(armorBreaker::get).build());

    // ---- 超时保护 ----
    private final Setting<Boolean> slowPlace = sgGeneral.add(new BoolSetting.Builder()
        .name("超时保护").defaultValue(false).build());
    private final Setting<Double> slowDelay = sgGeneral.add(new DoubleSetting.Builder()
        .name("超时延迟").defaultValue(600.0).min(0).sliderMax(2000).visible(slowPlace::get).build());
    private final Setting<Double> slowMinDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("超时最低伤害").defaultValue(1.5).min(0).sliderMax(36).visible(slowPlace::get).build());

    // ---- 放置 ----
    private final Setting<Boolean> place = sgPlace.add(new BoolSetting.Builder()
        .name("允许放置").defaultValue(true).build());
    private final Setting<Double> placeRange = sgPlace.add(new DoubleSetting.Builder()
        .name("放置范围").defaultValue(4.5).min(0).sliderMax(6).visible(place::get).build());
    private final Setting<Double> placeDelay = sgPlace.add(new DoubleSetting.Builder()
        .name("放置延迟(ms)").defaultValue(150).min(0).sliderMax(500).visible(place::get).build());
    private final Setting<Boolean> afterBreak = sgPlace.add(new BoolSetting.Builder()
        .name("破坏后放置").defaultValue(true).visible(place::get).build());
    private final Setting<SwapMode> autoSwap = sgPlace.add(new EnumSetting.Builder<SwapMode>()
        .name("自动切换").defaultValue(SwapMode.Inventory).visible(place::get).build());
    private final Setting<Integer> switchCooldown = sgPlace.add(new IntSetting.Builder()
        .name("切换冷却").defaultValue(100).min(0).max(1000).visible(place::get).build());

    // ---- 破坏 ----
    private final Setting<Boolean> breakSetting = sgBreak.add(new BoolSetting.Builder()
        .name("允许破坏").defaultValue(true).build());
    private final Setting<Double> breakRange = sgBreak.add(new DoubleSetting.Builder()
        .name("破坏范围").defaultValue(4.5).min(0).sliderMax(6).visible(breakSetting::get).build());
    private final Setting<Double> breakDelay = sgBreak.add(new DoubleSetting.Builder()
        .name("破坏延迟(ms)").defaultValue(100).min(0).sliderMax(500).visible(breakSetting::get).build());
    private final Setting<Integer> minAge = sgBreak.add(new IntSetting.Builder()
        .name("最小存在时间(tick)").defaultValue(0).min(0).max(20).visible(breakSetting::get).build());
    private final Setting<Boolean> resetCD = sgBreak.add(new BoolSetting.Builder()
        .name("重置攻击CD").defaultValue(true).visible(breakSetting::get).build());
    private final Setting<Double> wallRange = sgBreak.add(new DoubleSetting.Builder()
        .name("穿墙范围").defaultValue(0.0).min(0).sliderMax(6).build());  // 新增穿墙支持

    // ---- 旋转 ----
    private final Setting<RotateMode> rotateMode = sgRotate.add(new EnumSetting.Builder<RotateMode>()
        .name("旋转模式").defaultValue(RotateMode.Smooth).build());
    private final Setting<Boolean> yawStep = sgRotate.add(new BoolSetting.Builder()
        .name("平滑旋转").defaultValue(true).visible(() -> rotateMode.get() != RotateMode.None).build());
    private final Setting<Double> steps = sgRotate.add(new DoubleSetting.Builder()
        .name("步进步长").defaultValue(0.3).range(0.0, 1.0).visible(yawStep::get).build());
    private final Setting<Double> priority = sgRotate.add(new DoubleSetting.Builder()
        .name("优先级").defaultValue(100).range(0, 200).visible(yawStep::get).build());

    // ---- 底座 ----
    private final Setting<Boolean> basePlace = sgBase.add(new BoolSetting.Builder()
        .name("底座放置").defaultValue(true).build());
    private final Setting<Double> baseMin = sgBase.add(new DoubleSetting.Builder()
        .name("底座最小伤害").defaultValue(5.0).min(0).sliderMax(36).visible(basePlace::get).build());
    private final Setting<Double> baseMaxSelf = sgBase.add(new DoubleSetting.Builder()
        .name("底座最大自伤").defaultValue(10.0).min(0).sliderMax(36).visible(basePlace::get).build());
    private final Setting<Double> overrideMax = sgBase.add(new DoubleSetting.Builder()
        .name("最大覆盖").defaultValue(6.0).min(0).sliderMax(36).visible(basePlace::get).build());
    private final Setting<Boolean> baseBalance = sgBase.add(new BoolSetting.Builder()
        .name("底座平衡").defaultValue(true).visible(basePlace::get).build());
    private final Setting<Boolean> onlyBelow = sgBase.add(new BoolSetting.Builder()
        .name("仅下方").defaultValue(true).visible(basePlace::get).build());
    private final Setting<Boolean> inventory = sgBase.add(new BoolSetting.Builder()
        .name("物品栏切换").defaultValue(true).visible(basePlace::get).build());
    private final Setting<Double> baseDelay = sgBase.add(new DoubleSetting.Builder()
        .name("底座延迟(ms)").defaultValue(500).min(0).sliderMax(5000).visible(basePlace::get).build());
    private final Setting<Boolean> detectMining = sgBase.add(new BoolSetting.Builder()
        .name("检测挖掘").defaultValue(true).visible(basePlace::get).build());  // 新增

    // ---- 自我保护 ----
    private final Setting<Boolean> protect = sgProtect.add(new BoolSetting.Builder()
        .name("自我保护").defaultValue(true).build());
    private final Setting<Double> protectTrigger = sgProtect.add(new DoubleSetting.Builder()
        .name("触发自伤阈值").defaultValue(5.0).min(0).sliderMax(20).visible(protect::get).build());

    // ---- 预测 ----
    private final Setting<Integer> selfPredict = sgPredict.add(new IntSetting.Builder()
        .name("自身预测").defaultValue(0).min(0).max(20).build());
    private final Setting<Integer> predictTicks = sgPredict.add(new IntSetting.Builder()
        .name("预测刻度").defaultValue(2).min(0).max(10).build());
    private final Setting<Integer> simulation = sgPredict.add(new IntSetting.Builder()
        .name("模拟步数").defaultValue(5).min(1).max(20).build());
    private final Setting<Double> maxMotionY = sgPredict.add(new DoubleSetting.Builder()
        .name("最大Y向速度").defaultValue(0.34).min(0).max(2).build());
    private final Setting<Boolean> step = sgPredict.add(new BoolSetting.Builder().name("台阶").defaultValue(false).build());
    private final Setting<Boolean> doubleStep = sgPredict.add(new BoolSetting.Builder().name("双台阶").defaultValue(false).build());
    private final Setting<Boolean> jump = sgPredict.add(new BoolSetting.Builder().name("跳跃").defaultValue(false).build());
    private final Setting<Boolean> inBlockPause = sgPredict.add(new BoolSetting.Builder().name("方块内暂停").defaultValue(true).build());

    // ---- 额外 ----
    private final Setting<Boolean> eatingPause = sgExtra.add(new BoolSetting.Builder()
        .name("进食暂停").defaultValue(true).build());
    private final Setting<Boolean> terrainIgnore = sgExtra.add(new BoolSetting.Builder()
        .name("忽略地形").defaultValue(true).build());

    // ---- 渲染 ----
    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("渲染").defaultValue(true).build());
    private final Setting<SettingColor> crystalColor = sgRender.add(new ColorSetting.Builder()
        .name("水晶颜色").defaultValue(new SettingColor(255, 255, 255, 200)).build());
    private final Setting<SettingColor> baseColor = sgRender.add(new ColorSetting.Builder()
        .name("底座颜色").defaultValue(new SettingColor(80, 80, 80, 150)).build());
    private final Setting<SettingColor> protectColor = sgRender.add(new ColorSetting.Builder()
        .name("保护方块颜色").defaultValue(new SettingColor(255, 255, 0, 150)).build());

    // 状态
    private BlockPos crystalPos;
    private BlockPos basePos;
    private EndCrystalEntity breakTarget;
    private PlayerEntity displayTarget;
    private float displayDamage;
    private Vec3d directionVec;
    private BlockPos protectPos;
    private BlockPos lastProtectPos;

    private final Timer placeTimer = new Timer();
    private final Timer breakTimer = new Timer();
    private final Timer baseTimer = new Timer();
    private final Timer calcTimer = new Timer();
    private final Timer switchTimer = new Timer();
    private final Timer lastDamageTimer = new Timer();
    private Vec3d crystalRenderPos, baseRenderPos, protectRenderPos;

    public AutoCrystal() {
        super(TianyiAddon.CATEGORY, "水晶光环", "自动放置和破坏水晶");
        INSTANCE = this;
        RotationManager.INSTANCE.on(RotationEvent.class, this::onRotate);
    }

    private void onRotate(RotationEvent event) {
        if (!isActive() || rotateMode.get() == RotateMode.None) return;
        if (!yawStep.get() || directionVec == null) return;
        // 移除方向去重，确保旋转及时更新
        event.setTarget(directionVec, steps.get().floatValue(), priority.get().floatValue());
    }

    @Override public void onActivate() { resetAll(); }
    @Override public void onDeactivate() { RotationManager.INSTANCE.snapBack(); resetAll(); }

    private void resetAll() {
        crystalPos = null;
        basePos = null;
        breakTarget = null;
        displayTarget = null;
        directionVec = null;
        protectPos = null;
        lastProtectPos = null;
        displayDamage = 0;
        placeTimer.reset();
        breakTimer.reset();
        baseTimer.reset();
        calcTimer.reset();
        switchTimer.reset();
        lastDamageTimer.reset();
        crystalRenderPos = baseRenderPos = protectRenderPos = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        if (eatingPause.get() && mc.player.isUsingItem()) return;
        if (preferMode.get() == PreferMode.PreferAnchor && isAnchorActive()) return;

        if (calcTimer.passedMs(50)) {
            calcTimer.reset();
            calculate();
        }

        checkAndFixInvalidTarget();

        if (protect.get() && protectPos != null && !isBeingMined(protectPos)) {
            if (getObsidianSlot() != -1) {
                placeProtectBlock(protectPos);
                lastProtectPos = protectPos;
                protectPos = null;
            }
            return;
        }

        if (breakSetting.get() && breakTarget != null && breakTarget.isAlive()) {
            if (breakTimer.passedMs(breakDelay.get()) && CombatUtil.breakTimer.passedMs(breakDelay.get())) {
                CombatUtil.attackCrystalEntity(breakTarget, rotateMode.get() != RotateMode.None);
                breakTimer.reset();
                CombatUtil.breakTimer.reset();
                lastDamageTimer.reset();
                if (afterBreak.get() && crystalPos != null && canPlaceCrystalQuick(crystalPos) && isInPlaceRange(crystalPos) && !isBeingMined(crystalPos.down())) {
                    placeCrystal(crystalPos);
                }
            }
            return;
        }

        if (basePlace.get() && basePos != null && baseTimer.passedMs(baseDelay.get())) {
            if (getObsidianSlot() != -1 && !isBeingMined(basePos)) {
                placeBase(basePos);
                baseTimer.reset();
            }
            return;
        }

        if (place.get() && crystalPos != null && basePos == null) {
            if (!BlockUtil.hasCrystal(crystalPos) && canPlaceCrystalQuick(crystalPos) && isInPlaceRange(crystalPos) && !isBeingMined(crystalPos.down())) {
                if (placeTimer.passedMs(placeDelay.get())) {
                    placeCrystal(crystalPos);
                    placeTimer.reset();
                }
            } else if (!isInPlaceRange(crystalPos) || !canPlaceCrystalQuick(crystalPos)) {
                crystalPos = null;
            }
        }
    }

    private boolean isAnchorActive() {
        return AutoAnchor.INSTANCE != null && AutoAnchor.INSTANCE.isActive() && AutoAnchor.INSTANCE.isPrioritizedAnchor();
    }

    private void checkAndFixInvalidTarget() {
        if (crystalPos != null && !isInPlaceRange(crystalPos)) crystalPos = null;
        if (basePos != null && !BlockUtil.canPlace(basePos, placeRange.get())) { basePos = null; crystalPos = null; }
    }

    private boolean isInPlaceRange(BlockPos pos) {
        return pos != null && Vec3d.ofCenter(pos).distanceTo(mc.player.getEyePos()) <= placeRange.get();
    }

    private Iterable<Entity> entityIterable() {
        return mc.world.getEntities();
    }

    private Vec3d getAttackVec(Vec3d crystalPos) {
        // 默认瞄准水晶底部中心偏上一点
        return crystalPos.add(0, 1.0, 0);
    }

    // ★ 新增：检测方块是否被墙壁遮挡（用于穿墙判断）
    private boolean behindWall(BlockPos pos, Vec3d attackVec) {
        if (wallRange.get() <= 0) return false;
        Vec3d crystalEyePos = new Vec3d(pos.getX() + 0.5, pos.getY() + 1.7, pos.getZ() + 0.5);
        BlockHitResult result = mc.world.raycast(new RaycastContext(mc.player.getEyePos(), crystalEyePos,
            RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player));
        if (result == null || result.getType() == HitResult.Type.MISS) return false;
        return mc.player.getEyePos().distanceTo(attackVec) > wallRange.get();
    }

    private void calculate() {
        List<PlayerEntity> enemies = new ArrayList<>(CombatUtil.getEnemies(targetRange.get()));
        if (enemies.isEmpty()) { clearAll(); return; }

        List<PlayerEntityPredict> preds = new ArrayList<>();
        for (PlayerEntity e : enemies) {
            if (e.hurtTime > 10) continue;
            preds.add(new PlayerEntityPredict(e, maxMotionY.get(), predictTicks.get(), simulation.get(),
                step.get(), doubleStep.get(), jump.get(), inBlockPause.get()));
        }
        PlayerEntityPredict selfPred = new PlayerEntityPredict(mc.player, maxMotionY.get(), selfPredict.get(), simulation.get(),
            step.get(), doubleStep.get(), jump.get(), inBlockPause.get());

        // 破坏评估
        EndCrystalEntity bestCrystal = null;
        float bestBreakDmg = 0;
        Vec3d bestBreakVec = null;
        PlayerEntity breakDisplayTarget = null;

        for (Entity e : entityIterable()) {
            if (!(e instanceof EndCrystalEntity crystal) || !crystal.isAlive()) continue;
            if (crystal.age < minAge.get()) continue;
            Vec3d crystalPos = crystal.getPos();
            double dist = crystalPos.distanceTo(mc.player.getEyePos());
            if (dist > breakRange.get()) continue;

            Vec3d attackVec = getAttackVec(crystalPos);
            if (!mc.player.canSee(crystal) && mc.player.getEyePos().distanceTo(attackVec) > wallRange.get()) continue;

            float selfDmg = calcDamage(crystalPos, selfPred);
            if (selfDmg > maxSelf.get()) continue;
            if (reserve.get() > 0 && selfDmg + 0.001 > mc.player.getHealth() + mc.player.getAbsorptionAmount() - reserve.get())
                continue;

            for (PlayerEntityPredict pred : preds) {
                float dmg = calcDamage(crystalPos, pred);
                if (dmg < getEffectiveMinDamage(pred.player)) continue;
                if (dmg > bestBreakDmg) {
                    bestBreakDmg = dmg;
                    bestCrystal = crystal;
                    bestBreakVec = attackVec;
                    breakDisplayTarget = pred.player;
                }
            }
        }

        if (bestCrystal != null) {
            if (breakTarget == null || bestBreakDmg > displayDamage + 1.0) {
                breakTarget = bestCrystal;
                crystalPos = bestCrystal.getBlockPos().up();
                basePos = null;
                displayDamage = bestBreakDmg;
                directionVec = bestBreakVec;
                displayTarget = breakDisplayTarget;
                if (protect.get() && calcDamage(bestCrystal.getPos(), selfPred) > protectTrigger.get())
                    protectPos = findProtectPos(bestCrystal.getBlockPos(), displayTarget);
                else protectPos = null;
            }
            return;
        }

        // 放置评估
        BlockPos bestPlace = null, bestBase = null;
        float bestPlaceDmg = 0, bestBaseDmg = 0;
        Vec3d bestPlaceVec = null;
        PlayerEntity placeDisplayTarget = null;

        boolean needBase = basePlace.get() && getObsidianSlot() != -1;
        List<BlockPos> sphere = BlockUtil.getSphere((float) (placeRange.get() + 1.0), mc.player.getEyePos());

        for (BlockPos pos : sphere) {
            if (Vec3d.ofCenter(pos).distanceTo(mc.player.getEyePos()) > placeRange.get()) continue;
            if (isBeingMined(pos.down())) continue;

            boolean isBase = false;
            if (!canPlaceCrystal(pos, true, false)) {
                if (needBase && BlockUtil.canPlace(pos.down(), placeRange.get()) && mc.world.isAir(pos)
                    && BlockUtil.getBlock(pos.down()) != Blocks.OBSIDIAN
                    && BlockUtil.getBlock(pos.down()) != Blocks.BEDROCK
                    && !isBeingMined(pos.down())) {
                    CombatUtil.modifyPos = pos.down();
                    CombatUtil.modifyBlockState = Blocks.OBSIDIAN.getDefaultState();
                    isBase = true;
                } else continue;
            }

            if (!canTouch(pos.down())) {
                if (isBase) { CombatUtil.modifyPos = null; CombatUtil.modifyBlockState = null; }
                continue;
            }

            // 穿墙检查：如果方块被遮挡且不在穿墙范围内，跳过
            if (wallRange.get() == 0 && behindWall(pos, pos.toCenterPos())) {
                if (isBase) { CombatUtil.modifyPos = null; CombatUtil.modifyBlockState = null; }
                continue;
            }

            float selfDmg = isBase ? calcBaseDamage(pos, selfPred) : calcDamage(pos, selfPred);
            double maxSelfAllowed = isBase ? baseMaxSelf.get() : maxSelf.get();
            if (selfDmg > maxSelfAllowed) {
                if (isBase) { CombatUtil.modifyPos = null; CombatUtil.modifyBlockState = null; }
                continue;
            }
            if (reserve.get() > 0 && selfDmg + 0.001 > mc.player.getHealth() + mc.player.getAbsorptionAmount() - reserve.get()) {
                if (isBase) { CombatUtil.modifyPos = null; CombatUtil.modifyBlockState = null; }
                continue;
            }

            for (PlayerEntityPredict pred : preds) {
                if (isBase && onlyBelow.get() && pos.getY() - 0.5 > pred.player.getY()) continue;
                float dmg = isBase ? calcBaseDamage(pos, pred) : calcDamage(pos, pred);

                if (isBase) {
                    if (dmg < baseMin.get()) continue;
                    if (baseBalance.get() && dmg < selfDmg) continue;
                    if (bestPlaceDmg > overrideMax.get()) continue;
                    if (baseBlocksEnemy(pos, pos.down(), pred.player)) continue;
                    if (dmg > bestBaseDmg) { bestBaseDmg = dmg; bestBase = pos.down(); bestPlaceVec = pos.toCenterPos(); placeDisplayTarget = pred.player; }
                } else {
                    if (dmg < getEffectiveMinDamage(pred.player)) continue;
                    if (balance.get() && dmg < selfDmg + balanceOffset.get()) continue;
                    if (dmg > bestPlaceDmg) { bestPlaceDmg = dmg; bestPlace = pos; bestPlaceVec = pos.toCenterPos(); placeDisplayTarget = pred.player; }
                }
            }
            if (isBase) { CombatUtil.modifyPos = null; CombatUtil.modifyBlockState = null; }
        }

        if (bestBase != null && bestBaseDmg > bestPlaceDmg && bestBaseDmg > overrideMax.get()) {
            if (basePos == null || bestBaseDmg > displayDamage + 1.0) {
                basePos = bestBase; crystalPos = bestBase.up(); displayDamage = bestBaseDmg; directionVec = bestPlaceVec; displayTarget = placeDisplayTarget; breakTarget = null; protectPos = null;
            }
        } else if (bestPlace != null) {
            if (crystalPos == null || bestPlaceDmg > displayDamage + 1.0) {
                crystalPos = bestPlace; basePos = null; displayDamage = bestPlaceDmg; directionVec = bestPlaceVec; displayTarget = placeDisplayTarget; breakTarget = null; protectPos = null;
            }
        } else if (bestBase != null) {
            if (basePos == null || bestBaseDmg > displayDamage + 1.0) {
                basePos = bestBase; crystalPos = bestBase.up(); displayDamage = bestBaseDmg; directionVec = bestPlaceVec; displayTarget = placeDisplayTarget; breakTarget = null; protectPos = null;
            }
        } else {
            clearAll();
        }
    }

    private void clearAll() { crystalPos = null; basePos = null; breakTarget = null; displayTarget = null; directionVec = null; protectPos = null; displayDamage = 0; }

    private boolean baseBlocksEnemy(BlockPos crystalPos, BlockPos basePos, PlayerEntity enemy) {
        Vec3d explosionCenter = new Vec3d(crystalPos.getX() + 0.5, crystalPos.getY() + 1.0, crystalPos.getZ() + 0.5);
        Vec3d enemyCenter = enemy.getPos().add(0, enemy.getHeight() * 0.6, 0);
        Vec3d baseCenter = Vec3d.ofCenter(basePos);
        Vec3d enemyToExplosion = explosionCenter.subtract(enemyCenter).normalize();
        double distEnemyToExplosion = enemyCenter.distanceTo(explosionCenter);
        double baseProjection = enemyToExplosion.dotProduct(baseCenter.subtract(enemyCenter));
        if (baseProjection > 0 && baseProjection < distEnemyToExplosion - 0.5) {
            return baseCenter.distanceTo(enemyCenter.add(enemyToExplosion.multiply(baseProjection))) < 1.2;
        }
        return false;
    }

    private BlockPos findProtectPos(BlockPos crystalBlock, PlayerEntity enemy) {
        Vec3d explosionCenter = new Vec3d(crystalBlock.getX() + 0.5, crystalBlock.getY() + 1.0, crystalBlock.getZ() + 0.5);
        Vec3d eyePos = mc.player.getEyePos();
        Vec3d dirToPlayer = eyePos.subtract(explosionCenter).normalize();
        for (double dist = 0.5; dist < eyePos.distanceTo(explosionCenter); dist += 0.5) {
            BlockPos candidate = BlockPos.ofFloored(explosionCenter.add(dirToPlayer.multiply(dist)));
            if (enemy != null) {
                Vec3d enemyVec = enemy.getPos().add(0, enemy.getHeight() * 0.6, 0);
                Vec3d dirToEnemy = enemyVec.subtract(explosionCenter).normalize();
                if (dirToPlayer.dotProduct(dirToEnemy) > 0.85) continue;
            }
            if (!BlockUtil.canReplace(candidate)) continue;
            if (BlockUtil.hasEntity(candidate, false)) continue;
            if (candidate.equals(crystalBlock) || candidate.equals(crystalBlock.up())) continue;
            if (enemy != null && baseBlocksEnemy(crystalBlock, candidate, enemy)) continue;
            return candidate;
        }
        return null;
    }

    private void placeProtectBlock(BlockPos pos) { placeBlock(pos); }

    private void placeCrystal(BlockPos pos) {
        BlockPos obs = pos.down();
        Direction side = BlockUtil.getClickSide(obs);
        if (side == null) return;
        if (!switchTimer.passedMs(switchCooldown.get())) return;

        int oldSlot = mc.player.getInventory().selectedSlot;
        boolean offhand = mc.player.getOffHandStack().isOf(Items.END_CRYSTAL);
        boolean mainhand = mc.player.getMainHandStack().isOf(Items.END_CRYSTAL);
        if (!offhand && !mainhand) {
            int crystalSlot = getCrystalSlot();
            if (crystalSlot == -1) return;
            swapToCrystal(crystalSlot);
            switchTimer.reset();
        }
        BlockUtil.clickBlock(obs, side, offhand ? Hand.OFF_HAND : Hand.MAIN_HAND, false, true);
        if (!offhand && !mainhand) {
            if (autoSwap.get() == SwapMode.Inventory) {
                InventoryUtil.inventorySwap(getCrystalSlot(), oldSlot);
                EntityUtil.syncInventory();
            } else InventoryUtil.switchToSlot(oldSlot);
        }
    }

    private void placeBase(BlockPos pos) { placeBlock(pos); }

    private void placeBlock(BlockPos pos) {
        if (BlockUtil.hasEntity(pos, false) || isBeingMined(pos)) return;
        if (detectMining.get() && isBeingMined(pos)) return;  // 双重检查
        int obsSlot = getObsidianSlot();
        if (obsSlot == -1) return;
        int oldSlot = mc.player.getInventory().selectedSlot;
        if (inventory.get()) {
            InventoryUtil.inventorySwap(obsSlot, oldSlot);
            BlockUtil.placeBlock(pos, false);
            InventoryUtil.inventorySwap(obsSlot, oldSlot);
            EntityUtil.syncInventory();
        } else {
            InventoryUtil.switchToSlot(obsSlot);
            BlockUtil.placeBlock(pos, false);
            InventoryUtil.switchToSlot(oldSlot);
        }
    }

    private boolean canTouch(BlockPos pos) {
        Direction side = BlockUtil.getClickSideStrict(pos);
        if (side == null) return false;
        Vec3d v = pos.toCenterPos().add(side.getOffsetX() * 0.5, side.getOffsetY() * 0.5, side.getOffsetZ() * 0.5);
        return v.distanceTo(mc.player.getEyePos()) <= placeRange.get();
    }

    private boolean canPlaceCrystal(BlockPos pos, boolean ignoreCrystal, boolean ignoreItem) {
        BlockPos obs = pos.down();
        if (BlockUtil.getBlock(obs) != Blocks.BEDROCK && BlockUtil.getBlock(obs) != Blocks.OBSIDIAN) return false;
        if (BlockUtil.getClickSideStrict(obs) == null) return false;
        if (isBeingMined(obs)) return false;

        // 检查水晶位置（底部）
        Box box = new Box(pos);
        for (Entity e : entityIterable()) {
            if (e == mc.player) continue;  // 排除自己
            if (!e.isAlive()) continue;
            if (!e.getBoundingBox().intersects(box)) continue;
            if (e instanceof ItemEntity && ignoreItem) continue;
            if (e instanceof EndCrystalEntity && ignoreCrystal) continue;
            return false;
        }

        // 检查水晶顶部
        Box boxUp = new Box(pos.up());
        for (Entity e : entityIterable()) {
            if (e == mc.player) continue;
            if (!e.isAlive()) continue;
            if (!e.getBoundingBox().intersects(boxUp)) continue;
            if (e instanceof ItemEntity && ignoreItem) continue;
            if (e instanceof EndCrystalEntity && ignoreCrystal) continue;
            return false;
        }

        return mc.world.isAir(pos) || (BlockUtil.hasCrystal(pos) && BlockUtil.getBlock(pos) == Blocks.FIRE);
    }

    private boolean canPlaceCrystalQuick(BlockPos pos) { return canPlaceCrystal(pos, false, false); }

    private float calcDamage(Vec3d center, PlayerEntityPredict pred) {
        if (terrainIgnore.get()) CombatUtil.terrainIgnore = true;
        float dmg = ExplosionUtil.calculateDamage(center, pred.player, pred.predict, 6.0f);
        CombatUtil.terrainIgnore = false;
        return dmg;
    }
    private float calcDamage(BlockPos pos, PlayerEntityPredict pred) {
        return calcDamage(new Vec3d(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5), pred);
    }
    private float calcBaseDamage(BlockPos pos, PlayerEntityPredict pred) {
        if (terrainIgnore.get()) CombatUtil.terrainIgnore = true;
        float dmg = DamageUtils.overridingExplosionDamage(pred.player, pred.predict,
            new Vec3d(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5), 12.0f,
            pos.down(), Blocks.OBSIDIAN.getDefaultState());
        CombatUtil.terrainIgnore = false;
        return dmg;
    }

    private int getCrystalSlot() {
        return switch (autoSwap.get()) {
            case Normal, Silent -> InventoryUtil.findItem(Items.END_CRYSTAL);
            case Inventory -> InventoryUtil.findItemInventorySlot(Items.END_CRYSTAL);
            default -> -1;
        };
    }
    private void swapToCrystal(int slot) {
        if (slot == -1) return;
        if (autoSwap.get() == SwapMode.Normal || autoSwap.get() == SwapMode.Silent) InventoryUtil.switchToSlot(slot);
        else if (autoSwap.get() == SwapMode.Inventory) InventoryUtil.inventorySwap(slot, mc.player.getInventory().selectedSlot);
    }
    private int getObsidianSlot() {
        return InventoryUtil.findItemInventorySlot(Items.OBSIDIAN);
    }

    // ---- 动态伤害阈值 ----
    private double getEffectiveMinDamage(PlayerEntity target) {
        if (slowPlace.get() && lastDamageTimer.passedMs(slowDelay.get().longValue())) {
            return slowMinDamage.get();
        }
        if (lethalOverride.get() && EntityUtil.getHealth(target) <= lethalHealth.get()) {
            return lethalMinDamage.get();
        }
        if (armorBreaker.get()) {
            for (ItemStack armor : target.getInventory().armor) {
                if (armor.isEmpty()) continue;
                if (EntityUtil.getDamagePercent(armor) <= maxDurable.get()) {
                    return armorMinDamage.get();
                }
            }
        }
        return minDamage.get();
    }

    // ---- 挖掘检测 ----
    private boolean isBeingMined(BlockPos pos) {
        if (PacketMine.INSTANCE == null || !PacketMine.INSTANCE.isActive()) return false;
        if (PacketMine.targetPos != null && PacketMine.targetPos.equals(pos)) {
            return PacketMine.publicProgress > 80;
        }
        if (PacketMine.secondPos != null && PacketMine.secondPos.equals(pos)) {
            return PacketMine.secondPublicProgress > 80;
        }
        return false;
    }

    // ★ 公共接口：供 AutoAnchor 调用
    public boolean isPrioritizedCrystal() {
        return isActive() && preferMode.get() == PreferMode.PreferCrystal
            && (crystalPos != null || breakTarget != null || basePos != null);
    }

    @EventHandler private void onRender3D(Render3DEvent e) {
        if (!render.get()) return;
        if (lastProtectPos != null) {
            if (protectRenderPos == null) protectRenderPos = Vec3d.ofCenter(lastProtectPos);
            protectRenderPos = protectRenderPos.add(
                (lastProtectPos.getX() + 0.5 - protectRenderPos.x) * 0.2,
                (lastProtectPos.getY() + 0.5 - protectRenderPos.y) * 0.2,
                (lastProtectPos.getZ() + 0.5 - protectRenderPos.z) * 0.2);
            Box protectBox = new Box(protectRenderPos.x - 0.5, protectRenderPos.y - 0.5, protectRenderPos.z - 0.5,
                protectRenderPos.x + 0.5, protectRenderPos.y + 0.5, protectRenderPos.z + 0.5);
            e.renderer.box(protectBox, protectColor.get(), protectColor.get(), ShapeMode.Both, 0);
        }
        if (basePos != null) {
            if (baseRenderPos == null) baseRenderPos = Vec3d.ofCenter(basePos);
            baseRenderPos = baseRenderPos.add(
                (basePos.getX() + 0.5 - baseRenderPos.x) * 0.2,
                (basePos.getY() + 0.5 - baseRenderPos.y) * 0.2,
                (basePos.getZ() + 0.5 - baseRenderPos.z) * 0.2);
            Box baseBox = new Box(baseRenderPos.x - 0.5, baseRenderPos.y - 0.5, baseRenderPos.z - 0.5,
                baseRenderPos.x + 0.5, baseRenderPos.y + 0.5, baseRenderPos.z + 0.5);
            e.renderer.box(baseBox, baseColor.get(), baseColor.get(), ShapeMode.Both, 0);
        }
        if (crystalPos != null) {
            if (crystalRenderPos == null) crystalRenderPos = Vec3d.ofCenter(crystalPos);
            crystalRenderPos = crystalRenderPos.add(
                (crystalPos.getX() + 0.5 - crystalRenderPos.x) * 0.3,
                (crystalPos.getY() + 0.5 - crystalRenderPos.y) * 0.3,
                (crystalPos.getZ() + 0.5 - crystalRenderPos.z) * 0.3);
            double t = 0.1;
            Box crystalBox = new Box(crystalRenderPos.x - 0.5, crystalRenderPos.y - t, crystalRenderPos.z - 0.5,
                crystalRenderPos.x + 0.5, crystalRenderPos.y + t, crystalRenderPos.z + 0.5);
            e.renderer.box(crystalBox, crystalColor.get(), crystalColor.get(), ShapeMode.Both, 0);
        }
    }

    @Override public String getInfoString() {
        if (displayTarget != null && displayDamage > 0)
            return displayTarget.getName().getString() + " " + String.format("%.1f", displayDamage);
        return crystalPos != null ? "锁定" : null;
    }
}
