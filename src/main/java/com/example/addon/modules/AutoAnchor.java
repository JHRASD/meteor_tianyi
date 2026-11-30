package com.example.addon.modules;

import com.example.addon.Manager.RotationManager;
import com.example.addon.TianyiAddon;
import com.example.addon.events.impl.RotationEvent;
import com.example.addon.utils.combat.CombatUtil;
import com.example.addon.utils.entity.PlayerEntityPredict;
import com.example.addon.utils.math.ExplosionUtil;
import com.example.addon.utils.math.Timer;
import com.example.addon.utils.player.EntityUtil;
import com.example.addon.utils.player.InventoryUtil;
import com.example.addon.utils.world.BlockUtil;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.NametagUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import org.joml.Vector3d;

import java.util.*;

public class AutoAnchor extends Module {
    public static AutoAnchor INSTANCE;

    public enum RotateMode { Smooth, Instant, None }

    private final SettingGroup sgGeneral = settings.createGroup("通用");
    private final SettingGroup sgInteract = settings.createGroup("交互");
    private final SettingGroup sgPredict = settings.createGroup("预测");
    private final SettingGroup sgRotate = settings.createGroup("旋转");
    private final SettingGroup sgAssist = settings.createGroup("辅助");
    private final SettingGroup sgProtect = settings.createGroup("保护");
    private final SettingGroup sgRender = settings.createGroup("渲染");
    private final SettingGroup sgWall = settings.createGroup("穿墙");

    // ---- 通用 ----
    private final Setting<Double> placeRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("放置范围").defaultValue(4.5).min(0).max(7).build());
    private final Setting<Double> targetRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("目标范围").defaultValue(8.0).min(0).max(15).build());
    private final Setting<Double> operateDelay = sgGeneral.add(new DoubleSetting.Builder()
        .name("操作延迟(ms)").defaultValue(100).min(0).max(500).sliderMax(500).build());
    private final Setting<Double> spamDelay = sgGeneral.add(new DoubleSetting.Builder()
        .name("连爆延迟(ms)").defaultValue(200).min(0).max(2000).sliderMax(2000).build());
    private final Setting<Double> updateDelay = sgGeneral.add(new DoubleSetting.Builder()
        .name("更新延迟(ms)").defaultValue(150).min(10).max(2000).sliderMax(2000).build());
    private final Setting<Boolean> breakCrystal = sgGeneral.add(new BoolSetting.Builder()
        .name("破坏水晶").defaultValue(true).build());
    private final Setting<Boolean> usingPause = sgGeneral.add(new BoolSetting.Builder()
        .name("使用时暂停").defaultValue(true).build());
    private final Setting<Boolean> inventorySwap = sgGeneral.add(new BoolSetting.Builder()
        .name("物品栏切换").defaultValue(false).build());
    private final Setting<Double> stuckTimeout = sgGeneral.add(new DoubleSetting.Builder()
        .name("卡死超时(秒)").defaultValue(3.0).min(1).max(10).build());
    private final Setting<Boolean> spam = sgGeneral.add(new BoolSetting.Builder()
        .name("连爆模式").defaultValue(true).build());
    private final Setting<Boolean> spamPlace = sgGeneral.add(new BoolSetting.Builder()
        .name("快速放置").defaultValue(true).build());
    private final Setting<Boolean> inSpam = sgGeneral.add(new BoolSetting.Builder()
        .name("连爆时快速放置").defaultValue(true).visible(spamPlace::get).build());
    private final Setting<Boolean> dynamicDelay = sgGeneral.add(new BoolSetting.Builder()
        .name("动态延迟").defaultValue(true).build());
    private final Setting<Boolean> aggressiveUnlock = sgGeneral.add(new BoolSetting.Builder()
        .name("激进解锁").defaultValue(true).build());
    private final Setting<Double> predictStrength = sgGeneral.add(new DoubleSetting.Builder()
        .name("预测强度").defaultValue(0.3).min(0).max(1).sliderMax(1).build());

    // ---- 交互 ----
    private final Setting<Double> minDamage = sgInteract.add(new DoubleSetting.Builder()
        .name("最小伤害").defaultValue(4.0).min(0).max(36).build());
    private final Setting<Double> breakMin = sgInteract.add(new DoubleSetting.Builder()
        .name("引爆最小伤害").defaultValue(4.0).min(0).max(36).build());
    private final Setting<Double> headDamage = sgInteract.add(new DoubleSetting.Builder()
        .name("强制头部伤害").defaultValue(7.0).min(0).max(36).build());
    private final Setting<Double> maxSelfDamage = sgInteract.add(new DoubleSetting.Builder()
        .name("最大自伤").defaultValue(8.0).min(0).max(36).build());
    private final Setting<Boolean> noSuicide = sgInteract.add(new BoolSetting.Builder()
        .name("防止自杀").defaultValue(true).build());
    private final Setting<Boolean> smart = sgInteract.add(new BoolSetting.Builder()
        .name("智能计算").defaultValue(true).build());
    private final Setting<Boolean> terrainIgnore = sgInteract.add(new BoolSetting.Builder()
        .name("忽略地形").defaultValue(true).build());

    // ---- 预测 ----
    private final Setting<Integer> selfPredict = sgPredict.add(new IntSetting.Builder()
        .name("自身预测").defaultValue(4).min(0).max(20).build());
    private final Setting<Integer> targetPredict = sgPredict.add(new IntSetting.Builder()
        .name("目标预测").defaultValue(4).min(0).max(20).build());
    private final Setting<Integer> simulation = sgPredict.add(new IntSetting.Builder()
        .name("模拟步数").defaultValue(5).min(1).max(20).build());
    private final Setting<Double> maxMotionY = sgPredict.add(new DoubleSetting.Builder()
        .name("最大Y向速度").defaultValue(0.34).min(0).max(2).build());
    private final Setting<Boolean> step = sgPredict.add(new BoolSetting.Builder().name("跨步").defaultValue(false).build());
    private final Setting<Boolean> doubleStep = sgPredict.add(new BoolSetting.Builder().name("双跨步").defaultValue(false).build());
    private final Setting<Boolean> jump = sgPredict.add(new BoolSetting.Builder().name("跳跃").defaultValue(false).build());
    private final Setting<Boolean> inBlockPause = sgPredict.add(new BoolSetting.Builder().name("方块内暂停").defaultValue(true).build());

    // ---- 旋转 ----
    private final Setting<RotateMode> rotateMode = sgRotate.add(new EnumSetting.Builder<RotateMode>()
        .name("旋转模式").defaultValue(RotateMode.Smooth).build());

    // ---- 辅助 ----
    private final Setting<Boolean> assist = sgAssist.add(new BoolSetting.Builder().name("辅助放置").defaultValue(true).build());
    private final Setting<Boolean> obsidian = sgAssist.add(new BoolSetting.Builder().name("黑曜石").defaultValue(true).visible(assist::get).build());
    private final Setting<Double> assistRange = sgAssist.add(new DoubleSetting.Builder().name("辅助范围").defaultValue(5.0).min(0).max(10).build());
    private final Setting<Double> assistDamage = sgAssist.add(new DoubleSetting.Builder().name("辅助伤害阈值").defaultValue(6.0).min(0).max(36).build());
    private final Setting<Double> assistDelay = sgAssist.add(new DoubleSetting.Builder().name("辅助延迟").defaultValue(0.1).min(0).max(1).build());

    // ---- 保护 ----
    private final Setting<Boolean> protect = sgProtect.add(new BoolSetting.Builder().name("自我保护").defaultValue(true).build());
    private final Setting<Double> protectThreshold = sgProtect.add(new DoubleSetting.Builder().name("保护触发伤害").defaultValue(4.0).min(0).max(36).build());

    // ---- 渲染 ----
    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder().name("渲染").defaultValue(true).build());
    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder().name("侧面颜色").defaultValue(new SettingColor(255, 255, 255, 50)).build());
    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder().name("边框颜色").defaultValue(new SettingColor(255, 255, 255, 255)).build());
    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>().name("形状模式").defaultValue(ShapeMode.Both).build());
    private final Setting<Boolean> renderDamageText = sgRender.add(new BoolSetting.Builder().name("伤害文字").defaultValue(true).build());
    private final Setting<Double> damageTextScale = sgRender.add(new DoubleSetting.Builder().name("文字大小").defaultValue(1.25).min(1).sliderMax(4).visible(renderDamageText::get).build());
    private final Setting<SettingColor> damageColor = sgRender.add(new ColorSetting.Builder().name("文字颜色").defaultValue(new SettingColor(255, 255, 255)).visible(renderDamageText::get).build());

    // ---- 穿墙 ----
    private final Setting<Boolean> throughWall = sgWall.add(new BoolSetting.Builder().name("穿墙放置").defaultValue(true).build());
    private final Setting<Double> wallRange = sgWall.add(new DoubleSetting.Builder().name("穿墙范围").defaultValue(6.0).min(0).max(12).visible(throughWall::get).build());

    // ---- 内部状态 ----
    public BlockPos currentPos;
    private PlayerEntity displayTarget;
    private final List<BlockPos> chargeList = new ArrayList<>();
    private final Map<BlockPos, Long> blacklist = new HashMap<>();
    private final Set<BlockPos> protectPlaced = new HashSet<>();
    private final Timer operateTimer = new Timer();
    private final Timer spamTimer = new Timer();
    private final Timer assistTimer = new Timer();
    private final Timer stuckTimer = new Timer();
    private double lastDamage;
    private boolean locked;
    private int failCount, placeAttempts;
    private BlockPos assistPos;

    private Thread calcThread;
    private volatile CalcResult latestResult;
    private volatile boolean running;
    private volatile long lastCalcTime;

    private static class CalcResult {
        BlockPos bestPos; PlayerEntity target; double dmg; long ts;
        CalcResult(BlockPos p, PlayerEntity t, double d) { bestPos = p; target = t; dmg = d; ts = System.currentTimeMillis(); }
    }

    public AutoAnchor() {
        super(TianyiAddon.CATEGORY, "自动锚", "重生锚光环");
        INSTANCE = this;
        RotationManager.INSTANCE.on(RotationEvent.class, this::onRotateRequest);
    }

    // ★ 公共接口：供 AutoCrystal 判断锚是否激活
    public boolean isPrioritizedAnchor() {
        return isActive() && currentPos != null;
    }

    private void onRotateRequest(RotationEvent event) {
        if (!isActive() || rotateMode.get() == RotateMode.None || currentPos == null) return;
        Vec3d aim = Vec3d.ofCenter(currentPos).add(0, 1, 0);
        if (rotateMode.get() == RotateMode.Smooth) {
            event.setTarget(aim, 0.3f, 100f);
        } else {
            float[] ang = RotationManager.getRotation(aim);
            event.setRotation(ang[0], ang[1], 1f, 100f);
        }
    }

    @Override public void onActivate() {
        resetAll(); running = true;
        calcThread = new Thread(this::calculationLoop, "AA-Thread");
        calcThread.setDaemon(true); calcThread.start();
    }

    @Override public void onDeactivate() {
        running = false; try { calcThread.interrupt(); } catch (Exception ignored) {}
        resetAll();
    }

    private void resetAll() {
        currentPos = null; displayTarget = null;
        chargeList.clear(); blacklist.clear(); protectPlaced.clear();
        locked = false; failCount = 0; placeAttempts = 0;
        operateTimer.reset(); spamTimer.reset(); assistTimer.reset(); stuckTimer.reset();
        latestResult = null; lastCalcTime = 0; assistPos = null;
    }

    private void calculationLoop() {
        while (running) {
            try {
                latestResult = computeBestResult();
                lastCalcTime = System.currentTimeMillis();
                long sleepMs = Math.max(10, updateDelay.get().longValue());
                if (dynamicDelay.get() && displayTarget != null && displayTarget.getVelocity().horizontalLength() > 1.0) {
                    sleepMs = Math.min(sleepMs, 30);
                }
                Thread.sleep(sleepMs);
            } catch (InterruptedException e) { break;
            } catch (Exception e) { try { Thread.sleep(200); } catch (InterruptedException ignored) { break; } }
        }
    }

    private CalcResult computeBestResult() {
        if (mc.player == null || mc.world == null) return null;
        List<PlayerEntity> enemies = CombatUtil.getEnemies(targetRange.get());
        if (enemies.isEmpty()) return null;

        PlayerEntityPredict selfP = new PlayerEntityPredict(mc.player, maxMotionY.get(), selfPredict.get(),
            simulation.get(), step.get(), doubleStep.get(), jump.get(), inBlockPause.get());

        double extra = (displayTarget != null && displayTarget.getVelocity().horizontalLength() > 1.0) ? 1.5 : 0;
        double rad = placeRange.get() + (throughWall.get() ? wallRange.get() : 0) + extra;
        double maxD2 = rad * rad;

        List<PlayerEntityPredict> preds = new ArrayList<>();
        for (PlayerEntity e : enemies) {
            preds.add(new PlayerEntityPredict(e, maxMotionY.get(), targetPredict.get(),
                simulation.get(), step.get(), doubleStep.get(), jump.get(), inBlockPause.get()));
        }

        Vec3d eye = mc.player.getEyePos();
        List<BlockPos> sphere = BlockUtil.getSphere(rad, eye);
        // 按距离排序，近的优先
        sphere.sort(Comparator.comparingDouble(p -> p.toCenterPos().squaredDistanceTo(eye)));

        BlockPos best = null;
        PlayerEntity bt = null;
        double bestScore = -Double.MAX_VALUE;
        boolean bestExists = false;

        // 头部优先快速路径
        for (PlayerEntityPredict p : preds) {
            BlockPos head = EntityUtil.getEntityPos(p.player).up(2);
            if (isBlacked(head) || !BlockUtil.canPlace(head, placeRange.get(), true)) continue;
            if (BlockUtil.getBlock(head) == Blocks.RESPAWN_ANCHOR && BlockUtil.getClickSideStrict(head) == null) continue;
            double sd = getAnchorDamage(head, selfP.player, selfP.predict);
            if (sd > maxSelfDamage.get() || (noSuicide.get() && sd >= EntityUtil.getHealth(selfP.player))) continue;
            double d = getAnchorDamage(head, p.player, p.predict);
            if (d >= headDamage.get() && d >= minDamage.get()) {
                best = head; bt = p.player;
                bestExists = BlockUtil.getBlock(head) == Blocks.RESPAWN_ANCHOR;
                bestScore = d * 2.0 - sd * 1.5 + (bestExists ? 3.0 : 0);
                break;
            }
        }

        // 球体全局搜索
        for (BlockPos pos : sphere) {
            double distSq = pos.toCenterPos().squaredDistanceTo(eye);
            if (distSq > maxD2 || isBlacked(pos)) continue;

            boolean existing = BlockUtil.getBlock(pos) == Blocks.RESPAWN_ANCHOR;
            if (!existing) {
                if (!BlockUtil.canPlace(pos, placeRange.get() + (throughWall.get() ? wallRange.get() : 0), true)) continue;
                if (!mc.world.getBlockState(pos).isReplaceable()) continue;
                // 允许上方是空气或水（解决水中无法放置）
                if (!mc.world.isAir(pos.up()) && !mc.world.getBlockState(pos.up()).getBlock().equals(Blocks.WATER)) continue;
                if (BlockUtil.hasEntity(pos, false) || BlockUtil.hasEntity(pos.up(), false)) continue;
            } else {
                if (BlockUtil.getClickSideStrict(pos) == null) continue;
            }

            double selfDmg = getAnchorDamage(pos, selfP.player, selfP.predict);
            if (selfDmg > maxSelfDamage.get() || (noSuicide.get() && selfDmg >= EntityUtil.getHealth(selfP.player))) {
                // 只有能秒杀敌人且自己不会死才允许越过自伤限制
                boolean lethalPossible = false;
                for (PlayerEntityPredict p : preds) {
                    if (getAnchorDamage(pos, p.player, p.predict) >= EntityUtil.getHealth(p.player)
                        && selfDmg < EntityUtil.getHealth(selfP.player)) {
                        lethalPossible = true;
                        break;
                    }
                }
                if (!lethalPossible) continue;
            }

            for (PlayerEntityPredict p : preds) {
                double targetDmg = getAnchorDamage(pos, p.player, p.predict);
                double minDmg = existing ? breakMin.get() : minDamage.get();
                if (targetDmg < minDmg) continue;
                if (smart.get() && selfDmg >= targetDmg && !existing) continue;

                double score = targetDmg * 2.0 - selfDmg * 1.5 + (existing ? 3.0 : 0);
                if (score > bestScore) {
                    bestScore = score;
                    best = pos;
                    bt = p.player;
                    bestExists = existing;
                }
            }
        }

        if (best == null) return null;
        return new CalcResult(best, bt, getAnchorDamage(best, bt, bt));
    }

    private boolean isBlacked(BlockPos p) {
        Long t = blacklist.get(p);
        if (t == null) return false;
        if (System.currentTimeMillis() - t > 5000) { blacklist.remove(p); return false; }
        return true;
    }

    private double getAnchorDamage(BlockPos p, PlayerEntity target, PlayerEntity predict) {
        if (terrainIgnore.get()) CombatUtil.terrainIgnore = true;
        double d = ExplosionUtil.anchorDamage(p, (LivingEntity) target, (LivingEntity) predict);
        CombatUtil.terrainIgnore = false;
        return d;
    }

    // ★ 水晶优先时暂停锚
    private boolean isCrystalPrioritized() {
        return AutoCrystal.INSTANCE != null && AutoCrystal.INSTANCE.isPrioritizedCrystal();
    }

    @EventHandler
    private void onTickPre(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        if (isCrystalPrioritized()) return;

        if (usingPause.get() && (mc.player.isSneaking() || mc.player.isUsingItem())) return;

        int aS = findAnchorSlot(), gS = findGlowstoneSlot(), old = mc.player.getInventory().selectedSlot;
        boolean hasAnchor = aS != -1;

        if (lastCalcTime > 0 && System.currentTimeMillis() - lastCalcTime > 5000) {
            running = false; try { calcThread.interrupt(); } catch (Exception ignored) {}
            running = true; calcThread = new Thread(this::calculationLoop, "AA-Thread");
            calcThread.setDaemon(true); calcThread.start(); lastCalcTime = System.currentTimeMillis();
        }

        if (assist.get()) handleAssist(aS, old);
        chargeList.removeIf(p -> BlockUtil.getBlock(p) != Blocks.RESPAWN_ANCHOR);
        BlockPos cp = currentPos;

        if (locked && cp != null) {
            if (stuckTimer.passedMs((long)(stuckTimeout.get()*1000)) || placeAttempts >= 3) {
                blacklist.put(cp, System.currentTimeMillis()); unlock(); return;
            }
            if (aggressiveUnlock.get() && latestResult != null && !latestResult.bestPos.equals(cp) && !isBlacked(latestResult.bestPos)) {
                boolean shouldSwitch = false;
                if (latestResult.dmg > lastDamage + 1.5) shouldSwitch = true;
                if (displayTarget != null && cp.getSquaredDistance(displayTarget.getPos()) > 25) shouldSwitch = true;
                if (BlockUtil.getBlock(cp) != Blocks.RESPAWN_ANCHOR && BlockUtil.getPlaceSide(cp, placeRange.get()) == null) shouldSwitch = true;
                if (shouldSwitch) unlock();
            }
        }

        if (!locked && latestResult != null && System.currentTimeMillis() - latestResult.ts < 3000) {
            BlockPos p = latestResult.bestPos;
            if (isBlacked(p)) { latestResult = null; return; }

            if (predictStrength.get() > 0 && latestResult.target != null && mc.world != null) {
                Vec3d vel = latestResult.target.getVelocity();
                double speed = vel.horizontalLength();
                if (speed > 0.5) {
                    double ticks = Math.min(6, speed * 10);
                    Vec3d predicted = latestResult.target.getPos().add(vel.multiply(ticks * 0.05));
                    BlockPos predPos = BlockPos.ofFloored(predicted);
                    if (!predPos.equals(p) && !isBlacked(predPos) && BlockUtil.canPlace(predPos, placeRange.get(), true)) {
                        p = predPos;
                    }
                }
            }

            boolean ex = BlockUtil.getBlock(p) == Blocks.RESPAWN_ANCHOR;

            if (!hasAnchor && !ex) { latestResult = null; return; }

            Direction ps = ex ? null : BlockUtil.getPlaceSide(p, placeRange.get() + (throughWall.get() ? wallRange.get() : 0));
            if (!ex && ps == null) { latestResult = null; return; }

            currentPos = p; displayTarget = latestResult.target; lastDamage = latestResult.dmg; locked = true;
            stuckTimer.reset(); failCount = 0; placeAttempts = 0; protectPlaced.clear();

            if (!ex && hasAnchor) placeAnchor(p, aS, old);
        }

        if (cp == null) return;

        if (breakCrystal.get()) CombatUtil.attackCrystal(cp, rotateMode.get() != RotateMode.None, false);
        if (protect.get() && shouldProtect(cp)) placeProtect(cp, displayTarget);

        long op = operateDelay.get().longValue();
        long sp = spamDelay.get().longValue();
        double targetSpeed = (displayTarget != null) ? displayTarget.getVelocity().horizontalLength() : 0;
        if (dynamicDelay.get() && targetSpeed > 0.3) {
            long dynamicOp = (long) (op / Math.max(1.0, targetSpeed * 2));
            op = Math.max(10, Math.min(op, dynamicOp));
            long dynamicSp = (long) (sp / Math.max(1.0, targetSpeed * 1.5));
            sp = Math.max(20, Math.min(sp, dynamicSp));
        }

        if (spam.get()) {
            boolean ultraFast = targetSpeed > 1.2 && dynamicDelay.get();
            if (ultraFast || spamTimer.passedMs(sp)) {
                if (!ultraFast) spamTimer.reset();
                if (spamPlace.get() && inSpam.get() && hasAnchor && BlockUtil.canPlace(cp, placeRange.get())) {
                    placeAnchor(cp, aS, old);
                }
                if (!chargeList.contains(cp) && BlockUtil.getBlock(cp) == Blocks.RESPAWN_ANCHOR) {
                    clickAnchor(cp, gS, old);
                    chargeList.add(cp);
                }
                clickAnchor(cp, findBreakSlot(), old);
                chargeList.remove(cp);
            }
            return;
        }

        if (!operateTimer.passedMs(op)) return;
        operateTimer.reset();

        if (chargeList.contains(cp)) {
            clickAnchor(cp, findBreakSlot(), old);
            chargeList.remove(cp);
            if (!spam.get()) unlock();
            return;
        }
        if (BlockUtil.getBlock(cp) == Blocks.RESPAWN_ANCHOR && !chargeList.contains(cp)) {
            clickAnchor(cp, gS, old);
            chargeList.add(cp);
            operateTimer.reset();
            return;
        }
        if (hasAnchor) {
            if (placeAnchor(cp, aS, old)) {
                placeAttempts++;
                if (BlockUtil.getBlock(cp) == Blocks.RESPAWN_ANCHOR) {
                    placeAttempts = 0; stuckTimer.reset(); failCount = 0;
                } else if (placeAttempts >= 3) {
                    blacklist.put(cp, System.currentTimeMillis()); unlock();
                }
            } else if (++failCount >= 3) unlock();
        }
    }

    @EventHandler private void onTickPost(TickEvent.Post event) { CombatUtil.onPostTick(); }

    private boolean clickAnchor(BlockPos pos, int slot, int oldSlot) {
        if (BlockUtil.getBlock(pos) != Blocks.RESPAWN_ANCHOR) return false;
        Direction side = BlockUtil.getClickSide(pos); if (side == null) return false;
        final Direction d = side; final BlockPos p = pos;
        RotationManager.suppressMovementSync = true;
        boolean ok = switchToAndRestore(slot, oldSlot, () -> BlockUtil.clickBlock(p, d, Hand.MAIN_HAND, false, BlockUtil.packetPlace));
        RotationManager.suppressMovementSync = false;
        return ok;
    }

    private boolean placeAnchor(BlockPos pos, int slot, int oldSlot) {
        Direction side = BlockUtil.getPlaceSide(pos, placeRange.get()); if (side == null) return false;
        BlockPos cp = pos.offset(side); Direction cs = side.getOpposite();
        final BlockPos fcp = cp; final Direction fcs = cs;
        RotationManager.suppressMovementSync = true;
        boolean ok = switchToAndRestore(slot, oldSlot, () -> BlockUtil.clickBlock(fcp, fcs, Hand.MAIN_HAND, false, BlockUtil.packetPlace));
        RotationManager.suppressMovementSync = false;
        return ok;
    }

    private void unlock() { locked = false; currentPos = null; displayTarget = null; chargeList.clear(); failCount = 0; placeAttempts = 0; protectPlaced.clear(); stuckTimer.reset(); }

    private void handleAssist(int aS, int old) {
        assistPos = null; int ps = obsidian.get() ? findObsidianSlot() : aS; if (ps == -1) return;
        if (!assistTimer.passedMs((long)(assistDelay.get()*1000))) return; assistTimer.reset();
        List<PlayerEntity> enemies = CombatUtil.getEnemies(assistRange.get()); if (enemies.isEmpty()) return;
        double bestDmg = assistDamage.get();
        for (PlayerEntity player : enemies) {
            BlockPos feet = EntityUtil.getEntityPos(player);
            PlayerEntityPredict pp = new PlayerEntityPredict(player, maxMotionY.get(), targetPredict.get(), simulation.get(), step.get(), doubleStep.get(), jump.get(), inBlockPause.get());
            BlockPos head = feet.up(2); if (BlockUtil.getBlock(head) == Blocks.RESPAWN_ANCHOR) return;
            if (BlockUtil.clientCanPlace(head, false)) { double d = getAnchorDamage(head, pp.player, pp.predict); if (d >= bestDmg) { bestDmg = d; assistPos = head; } }
            for (Direction dir : Direction.values()) { if (dir == Direction.UP || dir == Direction.DOWN) continue; BlockPos off = head.offset(dir); if (!BlockUtil.clientCanPlace(off, false)) continue; double d = getAnchorDamage(off, pp.player, pp.predict); if (d >= bestDmg) { bestDmg = d; assistPos = off; } }
        }
        if (assistPos != null && BlockUtil.getPlaceSide(assistPos, assistRange.get()) == null) {
            BlockPos hp = getHelper(assistPos); if (hp != null) { final BlockPos fh = hp; switchToAndRestore(ps, old, () -> BlockUtil.placeBlock(fh, false)); }
        }
    }

    private BlockPos getHelper(BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockPos neighbor = pos.offset(d);
            if (!BlockUtil.isStrictDirection(neighbor, d.getOpposite())) continue;
            if (!BlockUtil.canPlace(neighbor, assistRange.get())) continue;
            return neighbor;
        }
        return null;
    }

    private boolean shouldProtect(BlockPos p) {
        PlayerEntityPredict sp = new PlayerEntityPredict(mc.player, maxMotionY.get(), selfPredict.get(), simulation.get(), step.get(), doubleStep.get(), jump.get(), inBlockPause.get());
        return getAnchorDamage(p, sp.player, sp.predict) > protectThreshold.get();
    }

    private void placeProtect(BlockPos anchorPos, PlayerEntity target) {
        if (protectPlaced.contains(anchorPos)) return;
        protectPlaced.add(anchorPos);

        int obsSlot = findObsidianSlot();
        if (obsSlot == -1) return;

        Vec3d explosionCenter = Vec3d.ofCenter(anchorPos).add(0, 1, 0);
        Vec3d eye = mc.player.getEyePos();
        Vec3d dir = explosionCenter.subtract(eye).normalize();
        double totalDist = eye.distanceTo(explosionCenter);

        // 从近到远采样，步长 0.3，找第一个不阻挡敌人的方块
        for (double dist = 0.3; dist < totalDist; dist += 0.3) {
            Vec3d placeVec = eye.add(dir.multiply(dist));
            BlockPos candidate = BlockPos.ofFloored(placeVec);
            if (candidate.equals(anchorPos) || candidate.equals(anchorPos.up())) continue;
            if (!BlockUtil.canReplace(candidate) || BlockUtil.hasEntity(candidate, false)) continue;
            if (target != null && wouldBlock(anchorPos, candidate, target)) continue;

            final BlockPos fc = candidate;
            switchToAndRestore(obsSlot, mc.player.getInventory().selectedSlot, () -> BlockUtil.placeBlock(fc, false));
            return;
        }
    }

    private boolean wouldBlock(BlockPos ap, BlockPos op, PlayerEntity t) {
        if (t == null) return false;
        Vec3d ex = Vec3d.ofCenter(ap).add(0, 1, 0);
        Vec3d tc = t.getPos().add(0, t.getHeight() * 0.6, 0);
        Vec3d oc = Vec3d.ofCenter(op);
        double dt = ex.distanceTo(tc);
        double dob = ex.distanceTo(oc);
        if (dob > dt + 0.5) return false;
        Vec3d d = tc.subtract(ex).normalize();
        double proj = oc.subtract(ex).dotProduct(d);
        if (proj < 0 || proj > dt) return false;
        return oc.distanceTo(ex.add(d.multiply(proj))) < 0.75;
    }

    private boolean switchToAndRestore(int slot, int old, Runnable action) {
        if (slot == -1) return false;
        if (inventorySwap.get()) {
            InventoryUtil.inventorySwap(slot, old); action.run();
            InventoryUtil.inventorySwap(slot, old); EntityUtil.syncInventory();
        } else {
            InventoryUtil.switchToSlot(slot); action.run(); InventoryUtil.switchToSlot(old);
        }
        return true;
    }

    private int findAnchorSlot() { return inventorySwap.get() ? InventoryUtil.findItemInventorySlot(Blocks.RESPAWN_ANCHOR.asItem()) : InventoryUtil.findItem(Blocks.RESPAWN_ANCHOR.asItem()); }
    private int findGlowstoneSlot() { return inventorySwap.get() ? InventoryUtil.findItemInventorySlot(Blocks.GLOWSTONE.asItem()) : InventoryUtil.findItem(Blocks.GLOWSTONE.asItem()); }
    private int findObsidianSlot() { return inventorySwap.get() ? InventoryUtil.findItemInventorySlot(Blocks.OBSIDIAN.asItem()) : InventoryUtil.findItem(Blocks.OBSIDIAN.asItem()); }
    private int findBreakSlot() { int a = findAnchorSlot(), g = findGlowstoneSlot(); for (int i = 0; i < 9; i++) { if (i == a || i == g) continue; return i; } return mc.player.getInventory().selectedSlot; }

    @EventHandler private void onRender3D(Render3DEvent e) { if (!render.get() || currentPos == null) return; Box b = new Box(currentPos); e.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, sideColor.get(), lineColor.get(), shapeMode.get(), 0); }
    @EventHandler private void onRender2D(Render2DEvent e) { if (!renderDamageText.get() || currentPos == null) return; Vector3d v = new Vector3d(currentPos.getX()+0.5, currentPos.getY()+0.5, currentPos.getZ()+0.5); if (NametagUtils.to2D(v, damageTextScale.get())) { NametagUtils.begin(v); TextRenderer.get().begin(1, false, true); String t = String.format("%.1f", lastDamage); double w = TextRenderer.get().getWidth(t)/2; TextRenderer.get().render(t, -w, 0, damageColor.get(), true); TextRenderer.get().end(); NametagUtils.end(); } }
    @Override public String getInfoString() { if (displayTarget != null) return displayTarget.getName().getString()+" "+String.format("%.1f", lastDamage); return currentPos != null ? "锁定" : null; }
}
