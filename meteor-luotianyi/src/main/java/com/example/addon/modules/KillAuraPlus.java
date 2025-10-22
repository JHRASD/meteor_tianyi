package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.entity.DamageUtils;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;

import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.AxeItem;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;

import java.util.List;
import java.util.stream.Collectors;

public class KillAuraPlus extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    public enum TargetMode { 血量优先, 角度优先, 距离优先 }
    public enum RotationMode { 攻击时旋转, 持续旋转 }
    public enum RotationType { 客户端旋转, 发包旋转 }
    public enum SwitchMode { 禁用切换, 普通切换, 静默切换 }
    public enum AttackEntities { 玩家, 所有生物 }

    private final Setting<TargetMode> targetMode = sgGeneral.add(new EnumSetting.Builder<TargetMode>()
        .name("目标模式").description("选择优先攻击的目标方式").defaultValue(TargetMode.血量优先).build());

    private final Setting<RotationType> rotationType = sgGeneral.add(new EnumSetting.Builder<RotationType>()
        .name("旋转类型").description("客户端旋转或发包旋转（Packet Rotation 不改变客户端视角）").defaultValue(RotationType.发包旋转).build());

    private final Setting<RotationMode> rotationMode = sgGeneral.add(new EnumSetting.Builder<RotationMode>()
        .name("旋转模式").description("攻击时旋转/持续旋转").defaultValue(RotationMode.攻击时旋转).build());

    private final Setting<AttackEntities> attackEntities = sgGeneral.add(new EnumSetting.Builder<AttackEntities>()
        .name("攻击目标").description("选择攻击玩家或所有生物").defaultValue(AttackEntities.玩家).build());

    private final Setting<Double> attackRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("攻击范围").description("离敌人多远才攻击（方块）").defaultValue(5.0).min(0.5).sliderMax(12.0).build());

    private final Setting<Integer> maxHp = sgGeneral.add(new IntSetting.Builder()
        .name("最大血量").description("只攻击血量低于该值的目标").defaultValue(36).min(0).sliderMax(36).build());

    private final Setting<Double> delay = sgGeneral.add(new DoubleSetting.Builder()
        .name("攻击延迟").description("每次攻击间隔（秒）").defaultValue(0.5).min(0.0).sliderMax(2.0).build());

    private final Setting<SwitchMode> switchMode = sgGeneral.add(new EnumSetting.Builder<SwitchMode>()
        .name("切换模式").description("攻击前切换武器方式").defaultValue(SwitchMode.禁用切换).build());

    private final Setting<Boolean> onlyWeapon = sgGeneral.add(new BoolSetting.Builder()
        .name("仅使用武器").description("只用剑或斧攻击").defaultValue(true).build());

    private final Setting<Boolean> swing = sgGeneral.add(new BoolSetting.Builder()
        .name("客户端挥动").description("是否显示客户端武器挥动动画").defaultValue(true).build());

    private double timer = 0.0;
    private LivingEntity target = null;
    private boolean swapped = false;

    public KillAuraPlus() {
        super(Categories.Combat, "杀戮光环+", "发包旋转（同 tick 攻击）/客户端旋转；避免空刀；自动切武器。");
    }

    @Override
    public void onActivate() {
        timer = delay.get();
        target = null;
        swapped = false;
    }

    @Override
    public void onDeactivate() {
        if (swapped) {
            InvUtils.swapBack();
            swapped = false;
        }
        target = null;
    }

    @EventHandler
    private void onTick(meteordevelopment.meteorclient.events.world.TickEvent.Post event) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) return;

        timer += 1.0 / 20.0;
        updateTarget();
        if (target == null) return;

        if (mc.player.squaredDistanceTo(target) > attackRange.get() * attackRange.get()) return;
        if (!handleSwitch()) return;

        float[] rot = getRotations(target);
        float yaw = rot[0];
        float pitch = rot[1];

        boolean shouldRotateNow = rotationMode.get() == RotationMode.持续旋转 ||
            (rotationMode.get() == RotationMode.攻击时旋转 && timer >= delay.get());

        if (!shouldRotateNow) return;

        if (rotationType.get() == RotationType.客户端旋转) {
            // 客户端旋转（回调中攻击）
            Rotations.rotate(yaw, pitch, () -> performAttackOn(target, yaw, pitch));
        } else {
            // === 修复点：发包旋转 + 同 tick 攻击 ===
            sendRotationPacket(yaw, pitch);
            performAttackOn(target, yaw, pitch);
        }

        timer = 0.0;
        handleSwapBack();
    }

    private void performAttackOn(LivingEntity tgt, float yaw, float pitch) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null || tgt == null || !tgt.isAlive()) return;
        if (mc.player.squaredDistanceTo(tgt) > attackRange.get() * attackRange.get()) return;

        if (onlyWeapon.get()) {
            ItemStack main = mc.player.getMainHandStack();
            if (!(main.getItem() instanceof SwordItem) && !(main.getItem() instanceof AxeItem)) {
                int slot = bestSlot(false);
                if (slot >= 0) {
                    InvUtils.swap(slot, true);
                    swapped = true;
                }
            }
        }

        mc.interactionManager.attackEntity(mc.player, tgt);
        if (swing.get()) mc.player.swingHand(Hand.MAIN_HAND);
    }

    private void sendRotationPacket(float yaw, float pitch) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        mc.player.networkHandler.sendPacket(
            new PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch, mc.player.isOnGround())
        );
    }

    private void updateTarget() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) {
            target = null;
            return;
        }

        List<LivingEntity> entities;
        if (attackEntities.get() == AttackEntities.玩家) {
            entities = mc.world.getPlayers().stream()
                .filter(p -> p.isAlive() && p != mc.player && !Friends.get().isFriend(p))
                .collect(Collectors.toList());
        } else {
            entities = mc.world.getEntitiesByClass(LivingEntity.class, mc.player.getBoundingBox().expand(attackRange.get()), e -> e.isAlive() && e != mc.player)
                .stream().collect(Collectors.toList());
        }

        LivingEntity best = null;
        double bestScore = -Double.MAX_VALUE;

        for (LivingEntity e : entities) {
            if (e.getHealth() > maxHp.get()) continue;
            double score = switch (targetMode.get()) {
                case 血量优先 -> 10000.0 - e.getHealth();
                case 角度优先 -> 10000.0 - Math.abs(getYawTo(e) - mc.player.getYaw());
                case 距离优先 -> 10000.0 - mc.player.squaredDistanceTo(e);
            };
            if (score > bestScore) {
                bestScore = score;
                best = e;
            }
        }
        target = best;
    }

    private boolean handleSwitch() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return false;

        if (switchMode.get() == SwitchMode.禁用切换) {
            if (onlyWeapon.get()) {
                ItemStack stack = mc.player.getMainHandStack();
                return stack.getItem() instanceof SwordItem || stack.getItem() instanceof AxeItem;
            }
            return true;
        }

        int slot = bestSlot(false);
        if (slot >= 0) {
            InvUtils.swap(slot, true);
            swapped = true;
            return true;
        }

        return false;
    }

    private void handleSwapBack() {
        if (swapped) {
            InvUtils.swapBack();
            swapped = false;
        }
    }

    private int bestSlot(boolean inventory) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return -1;

        int bestSlot = -1;
        double bestDmg = -Double.MAX_VALUE;
        int end = inventory ? mc.player.getInventory().size() : 9;

        for (int i = 0; i < end; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack == null) continue;
            if (onlyWeapon.get() && !(stack.getItem() instanceof SwordItem) && !(stack.getItem() instanceof AxeItem)) continue;
            double dmg = DamageUtils.getAttackDamage(mc.player, target, stack);
            if (dmg > bestDmg) {
                bestDmg = dmg;
                bestSlot = i;
            }
        }

        return bestSlot;
    }

    private float[] getRotations(LivingEntity e) {
        Vec3d eyes = MinecraftClient.getInstance().player.getEyePos();
        Vec3d targetPos = e.getPos().add(0, e.getHeight() * 0.5, 0);
        double dx = targetPos.x - eyes.x;
        double dy = targetPos.y - eyes.y;
        double dz = targetPos.z - eyes.z;
        double distXZ = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, distXZ));
        return new float[] { yaw, pitch };
    }

    private float getYawTo(LivingEntity e) {
        return getRotations(e)[0];
    }
}
