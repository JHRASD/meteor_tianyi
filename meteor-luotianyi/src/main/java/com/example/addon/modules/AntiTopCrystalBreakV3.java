package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.*;
import java.util.stream.Collectors;

public class AntiTopCrystalBreakV3 extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> scanInterval = sgGeneral.add(new IntSetting.Builder()
            .name("扫描频率")
            .description("每多少 Tick 扫描一次上半身附近的水晶。")
            .defaultValue(2)
            .min(1)
            .max(20)
            .build()
    );

    private final Setting<Integer> scanRange = sgGeneral.add(new IntSetting.Builder()
            .name("扫描范围")
            .description("搜索水晶的额外半径（格）。")
            .defaultValue(1)
            .min(0)
            .max(6)
            .build()
    );

    private final Setting<Boolean> autoAttack = sgGeneral.add(new BoolSetting.Builder()
            .name("自动引爆")
            .description("启用后自动在检测到威胁时引爆水晶。")
            .defaultValue(true)
            .build()
    );

    private final Setting<Double> damageThreshold = sgGeneral.add(new DoubleSetting.Builder()
            .name("伤害阈值")
            .description("当估算伤害 >= 此值时触发提前引爆。")
            .defaultValue(8.0)
            .min(0.0)
            .max(40.0)
            .build()
    );

    private final Setting<Boolean> instantMode = sgGeneral.add(new BoolSetting.Builder()
            .name("即时模式")
            .description("链式旋转并连续攻击目标（更快）。")
            .defaultValue(true)
            .build()
    );

    private final Setting<Integer> maxPerCycle = sgGeneral.add(new IntSetting.Builder()
            .name("每轮最大目标")
            .description("在一次扫描/处理序列中最多尝试引爆多少个水晶。")
            .defaultValue(3)
            .min(1)
            .max(8)
            .build()
    );

    private final Setting<Boolean> smoothReturn = sgGeneral.add(new BoolSetting.Builder()
            .name("平滑恢复角度")
            .description("攻击完成后平滑恢复到原始角度。")
            .defaultValue(true)
            .build()
    );

    private final Setting<Boolean> chatInfo = sgGeneral.add(new BoolSetting.Builder()
            .name("聊天提示")
            .description("在聊天栏输出检测/引爆信息。")
            .defaultValue(true)
            .build()
    );

    private int tickCounter = 0;
    private final Deque<EndCrystalEntity> attackQueue = new ArrayDeque<>();
    private boolean processingQueue = false;
    private int processedCountInCycle = 0;
    private float originalYaw = 0f;
    private float originalPitch = 0f;
    private boolean restoringRotation = false;

    public AntiTopCrystalBreakV3() {
        super(AddonTemplate.CATEGORY, "反头部水晶V3", "提前引爆高伤害水晶，支持即时链式攻击和平滑恢复（服务器旋转）。");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (!isActive() || mc.player == null || mc.world == null || !autoAttack.get()) return;

        if (restoringRotation) {
            restoreRotationStep();
            return;
        }

        tickCounter++;
        if (tickCounter < scanInterval.get()) return;
        tickCounter = 0;

        Vec3d p = mc.player.getPos();
        Box scanBox = new Box(p.add(-1.5 - scanRange.get(), 0.5, -1.5 - scanRange.get()), p.add(1.5 + scanRange.get(), 2.2 + scanRange.get(), 1.5 + scanRange.get()));

        List<EndCrystalEntity> crystals = mc.world.getEntitiesByClass(EndCrystalEntity.class, scanBox, EndCrystalEntity::isAlive)
                .stream()
                .sorted(Comparator.comparingDouble(c -> c.squaredDistanceTo(mc.player)))
                .collect(Collectors.toList());

        if (crystals.isEmpty()) return;

        // 只保留估算伤害 >= 阈值
        List<EndCrystalEntity> candidates = new ArrayList<>();
        for (EndCrystalEntity c : crystals) {
            double est = estimateDamageToPlayer(c);
            if (est >= damageThreshold.get()) candidates.add(c);
        }

        if (candidates.isEmpty()) {
            if (chatInfo.get()) info("未检测到高伤害水晶。");
            return;
        }

        if (chatInfo.get()) info(String.format("检测到威胁水晶：估算伤害 %.1f 点，开始处理...", estimateDamageToPlayer(candidates.get(0))));

        attackQueue.clear();
        int limit = Math.min(maxPerCycle.get(), candidates.size());
        for (int i = 0; i < limit; i++) attackQueue.addLast(candidates.get(i));

        originalYaw = mc.player.getYaw();
        originalPitch = mc.player.getPitch();
        processedCountInCycle = 0;

        if (instantMode.get()) {
            processingQueue = true;
            processNextInQueue();
        } else {
            EndCrystalEntity t = attackQueue.pollFirst();
            if (t != null) {
                attackWithRotate(t, () -> {
                    processedCountInCycle++;
                    if (smoothReturn.get()) restoringRotation = true;
                    if (chatInfo.get()) info(String.format("已处理目标: %d", processedCountInCycle));
                });
            }
        }
    }

    private double estimateDamageToPlayer(EndCrystalEntity crystal) {
        if (mc.player == null) return 0.0;
        Vec3d eye = mc.player.getEyePos();
        Vec3d t = crystal.getPos();
        double distance = eye.distanceTo(t);
        double raw = Math.max(0.0, (12.0 - distance) * 2.0);
        double heightDiff = t.y - mc.player.getY();
        if (heightDiff > 0.8) raw *= 1.1;
        if (heightDiff > 1.5) raw *= 1.2;
        return raw;
    }

    private void processNextInQueue() {
        if (!processingQueue) return;

        EndCrystalEntity target = attackQueue.pollFirst();
        if (target == null) {
            processingQueue = false;
            if (smoothReturn.get()) restoringRotation = true;
            if (chatInfo.get()) info("§c已处理所有威胁水晶，数量: " + processedCountInCycle);
            return;
        }

        if (!target.isAlive()) {
            processNextInQueue();
            return;
        }

        attackWithRotate(target, () -> {
            processedCountInCycle++;
            processNextInQueue();
        });
    }

    private void attackWithRotate(EndCrystalEntity target, Runnable afterAttack) {
        if (mc.player == null || mc.interactionManager == null) {
            if (afterAttack != null) afterAttack.run();
            return;
        }

        Vec3d eye = mc.player.getEyePos();
        Vec3d t = target.getPos().add(0, 0.5, 0);

        double dx = t.x - eye.x;
        double dy = t.y - eye.y;
        double dz = t.z - eye.z;
        double distXZ = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) (MathHelper.atan2(dz, dx) * (180.0 / Math.PI)) - 90f;
        float pitch = (float) -(MathHelper.atan2(dy, distXZ) * (180.0 / Math.PI));

        Rotations.rotate(yaw, pitch, () -> {
            mc.interactionManager.attackEntity(mc.player, target);
            mc.player.swingHand(Hand.MAIN_HAND);
            if (afterAttack != null) afterAttack.run();
        });
    }

    private void restoreRotationStep() {
        if (mc.player == null) {
            restoringRotation = false;
            return;
        }

        float curYaw = mc.player.getYaw();
        float curPitch = mc.player.getPitch();

        float diffYaw = originalYaw - curYaw;
        float diffPitch = originalPitch - curPitch;

        float step = 4.0f;
        if (Math.abs(diffYaw) < 0.5f && Math.abs(diffPitch) < 0.5f) {
            restoringRotation = false;
            Rotations.rotate(originalYaw, originalPitch);
            return;
        }

        float newYaw = curYaw + MathHelper.clamp(diffYaw, -step, step);
        float newPitch = curPitch + MathHelper.clamp(diffPitch, -step, step);
        Rotations.rotate(newYaw, newPitch);
    }
}
