package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import java.util.*;
import java.util.stream.Collectors;

public class AntiPistonCrystalTriggerV2 extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> scanRange = sgGeneral.add(new IntSetting.Builder()
        .name("扫描范围")
        .description("扫描水晶的半径（格）")
        .defaultValue(8)
        .min(2)
        .max(16)
        .build()
    );

    private final Setting<Boolean> autoAttack = sgGeneral.add(new BoolSetting.Builder()
        .name("自动引爆")
        .description("自动对检测到的水晶进行攻击")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> instantMode = sgGeneral.add(new BoolSetting.Builder()
        .name("即时模式")
        .description("链式旋转并连续攻击目标，尽量在短时间内完成多目标引爆")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> maxPerTick = sgGeneral.add(new IntSetting.Builder()
        .name("每Tick最大目标")
        .description("同一 tick（或同一处理序列）中最多攻击多少个水晶（越大越激进，风险越高）")
        .defaultValue(3)
        .min(1)
        .max(8)
        .build()
    );

    private final Setting<Integer> betweenAttacksDelay = sgGeneral.add(new IntSetting.Builder()
        .name("攻击间隔 (tick)")
        .description("非即时模式下，每次攻击后等待多少 Tick (降低触发风险). 若即时模式推荐设 0")
        .defaultValue(1)
        .min(0)
        .max(6)
        .build()
    );

    private final Setting<Boolean> allCrystals = sgGeneral.add(new BoolSetting.Builder()
        .name("连锁引爆")
        .description("是否尝试引爆范围内所有检测到的水晶（受 maxPerTick 限制）")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> smoothReturn = sgGeneral.add(new BoolSetting.Builder()
        .name("平滑恢复角度")
        .description("在攻击完成后平滑恢复原始角度（服务器旋转，不改客户端视角）")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> chatInfo = sgGeneral.add(new BoolSetting.Builder()
        .name("聊天提示")
        .description("在聊天栏显示引爆信息")
        .defaultValue(true)
        .build()
    );

    // 状态
    private int tickCooldown = 0;
    private float originalYaw = 0, originalPitch = 0;
    private boolean restoringRotation = false;

    // 处理队列（用于链式即时攻击）
    private final Deque<EndCrystalEntity> attackQueue = new ArrayDeque<>();
    private int processedThisCycle = 0;

    public AntiPistonCrystalTriggerV2() {
        super(AddonTemplate.CATEGORY, "反活塞水晶v3", "检测并快速引爆附近水晶（即时旋转 + 链式攻击）");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (!isActive()) return;
        if (mc.player == null || mc.world == null) return;
        if (!autoAttack.get()) return;

        // 若正在平滑恢复角度，则优先执行恢复
        if (restoringRotation) {
            doRestoreStep();
            return;
        }

        // 冷却：非即时模式使用 tickCooldown 控制间隔
        if (!instantMode.get()) {
            if (tickCooldown > 0) {
                tickCooldown--;
                return;
            }
        }

        // 构建目标列表（按距离）
        Box scanBox = new Box(mc.player.getBlockPos()).expand(scanRange.get());
        List<EndCrystalEntity> crystals = mc.world.getEntitiesByClass(EndCrystalEntity.class, scanBox, e -> e.isAlive())
            .stream()
            .sorted(Comparator.comparingDouble(c -> c.squaredDistanceTo(mc.player)))
            .collect(Collectors.toList());

        if (crystals.isEmpty()) return;

        // 选择处理多少个目标（受设置限制）
        int limit = Math.min(maxPerTick.get(), crystals.size());
        if (!allCrystals.get()) limit = 1;

        // 清空并填充队列
        attackQueue.clear();
        for (int i = 0; i < limit; i++) attackQueue.add(crystals.get(i));

        // 记录原始角度（只记录一次）
        originalYaw = mc.player.getYaw();
        originalPitch = mc.player.getPitch();
        processedThisCycle = 0;

        if (instantMode.get()) {
            // 链式处理：在同一 tick 内尽量完成多个攻击（通过 rotate callback 链）
            processNextInQueue();
        } else {
            // 非即时：处理第一个目标并设置冷却
            EndCrystalEntity target = attackQueue.pollFirst();
            if (target != null) {
                attackSingle(target);
                tickCooldown = betweenAttacksDelay.get();
            }
        }
    }

    // 链式处理队列：每个 rotate 的回调会调用此方法继续下一个
    private void processNextInQueue() {
        EndCrystalEntity target = attackQueue.pollFirst();
        if (target == null) {
            // 全部处理完毕，开始恢复（如果需要）
            if (smoothReturn.get()) restoringRotation = true;
            if (chatInfo.get()) info("§c已尝试引爆目标，数量: " + processedThisCycle);
            return;
        }

        // 如果目标在世界中已经不存在或不可交互，跳过
        if (!target.isAlive()) {
            processNextInQueue();
            return;
        }

        // 在 rotate 的回调中立刻 attack，然后继续处理下一个（链）
        attackWithRotate(target, () -> {
            processedThisCycle++;
            // 为了避免无限深递归/堆栈，使用同步方式继续处理下一个（rotate 的回调是在同一线程中执行的）
            processNextInQueue();
        });
    }

    // 恢复步骤（逐渐平滑发包恢复）
    private void doRestoreStep() {
        if (!smoothReturn.get()) {
            restoringRotation = false;
            return;
        }

        // 读取当前服务器视角（注意：mc.player.getYaw/getPitch 反映客户端角，也用于发包）
        float currentYaw = mc.player.getYaw();
        float currentPitch = mc.player.getPitch();

        float dy = originalYaw - currentYaw;
        float dp = originalPitch - currentPitch;

        float step = 5.0f; // 可调：恢复速度
        if (Math.abs(dy) < 0.5f && Math.abs(dp) < 0.5f) {
            // 认为已恢复
            restoringRotation = false;
            // 最后确保发送一次原始角度包（服务器端）
            Rotations.rotate(originalYaw, originalPitch);
            return;
        }

        // 计算下一步角度并发送旋转包
        float newYaw = currentYaw + MathHelper.clamp(dy, -step, step);
        float newPitch = currentPitch + MathHelper.clamp(dp, -step, step);
        Rotations.rotate(newYaw, newPitch);
    }

    // 使用 rotate 发送包并在回调里攻击 target
    private void attackWithRotate(EndCrystalEntity target, Runnable afterAttack) {
        if (mc.player == null || mc.interactionManager == null) {
            if (afterAttack != null) afterAttack.run();
            return;
        }

        Vec3d eyePos = mc.player.getEyePos();
        Vec3d t = target.getPos().add(0, 0.5, 0);

        double dx = t.x - eyePos.x;
        double dy = t.y - eyePos.y;
        double dz = t.z - eyePos.z;
        double distXZ = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) (MathHelper.atan2(dz, dx) * (180.0 / Math.PI)) - 90f;
        float pitch = (float) -(MathHelper.atan2(dy, distXZ) * (180.0 / Math.PI));

        // 服务器端旋转并在回调中执行攻击（攻击包 + 挥手）
        Rotations.rotate(yaw, pitch, () -> {
            // 攻击目标
            mc.interactionManager.attackEntity(mc.player, target);
            mc.player.swingHand(Hand.MAIN_HAND);

            // 可选：短小延迟或二次确认逻辑可放在这里（谨慎，可能触发检测）
            if (afterAttack != null) afterAttack.run();
        });
    }

    // 非即时单次攻击（不链式）
    private void attackSingle(EndCrystalEntity target) {
        attackWithRotate(target, null);
    }
}
