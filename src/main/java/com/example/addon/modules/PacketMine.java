package com.example.addon.modules;

import com.example.addon.TianyiAddon;
import com.example.addon.utils.player.InventoryUtil;
import com.example.addon.utils.world.BlockUtil;
import meteordevelopment.meteorclient.events.entity.player.StartBreakingBlockEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.network.PendingUpdateManager;
import net.minecraft.client.network.SequencedPacketCreator;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;

import java.lang.reflect.Field;
import java.util.TimerTask;

public class PacketMine extends Module {
    public static PacketMine INSTANCE;

    public enum MineSwitchMode { None, Delay, Silent }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    // ---- 通用设置（中文） ----
    private final Setting<Boolean> usingPause = sgGeneral.add(new BoolSetting.Builder()
        .name("使用时暂停").defaultValue(true).build());
    private final Setting<Boolean> onlyMain = sgGeneral.add(new BoolSetting.Builder()
        .name("仅主手").defaultValue(true).visible(usingPause::get).build());
    public final Setting<MineSwitchMode> autoSwitch = sgGeneral.add(new EnumSetting.Builder<MineSwitchMode>()
        .name("自动切换").defaultValue(MineSwitchMode.Silent).build());
    public final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder()
        .name("范围").defaultValue(6).min(0).sliderMax(12).build());
    public final Setting<Integer> maxBreaks = sgGeneral.add(new IntSetting.Builder()
        .name("最大尝试次数").defaultValue(6).min(0).sliderMax(10).build());
    private final Setting<Boolean> farCancel = sgGeneral.add(new BoolSetting.Builder()
        .name("过远取消").defaultValue(true).build());
    private final Setting<Boolean> swing = sgGeneral.add(new BoolSetting.Builder()
        .name("挥臂").defaultValue(true).build());
    private final Setting<Boolean> instantMine = sgGeneral.add(new BoolSetting.Builder()
        .name("连续挖掘").defaultValue(true).build());
    private final Setting<Integer> instantDelay = sgGeneral.add(new IntSetting.Builder()
        .name("连续延迟").defaultValue(10).min(0).sliderMax(1000).build());
    private final Setting<Boolean> fastBypass = sgGeneral.add(new BoolSetting.Builder()
        .name("FastBypass").defaultValue(true).build());
    private final Setting<Boolean> doubleBreak = sgGeneral.add(new BoolSetting.Builder()
        .name("双重破坏").defaultValue(false).build());
    private final Setting<Boolean> checkGround = sgGeneral.add(new BoolSetting.Builder()
        .name("检测地面").defaultValue(true).build());
    private final Setting<Boolean> bypassGround = sgGeneral.add(new BoolSetting.Builder()
        .name("绕过地面检测").defaultValue(false).build());
    private final Setting<Integer> switchDamage = sgGeneral.add(new IntSetting.Builder()
        .name("切换阈值").defaultValue(95).min(0).sliderMax(100).build());
    private final Setting<Integer> switchTime = sgGeneral.add(new IntSetting.Builder()
        .name("切换保持时间").defaultValue(100).min(0).sliderMax(1000).build());
    public final Setting<Integer> mineDelay = sgGeneral.add(new IntSetting.Builder()
        .name("挖掘延迟").defaultValue(300).min(0).sliderMax(1000).build());
    private final Setting<Integer> packetDelay = sgGeneral.add(new IntSetting.Builder()
        .name("包延迟").defaultValue(200).min(0).sliderMax(1000).build());
    private final Setting<Double> mineDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("挖掘系数").defaultValue(0.8).sliderMax(2.0).build());

    // ---- 渲染设置（中文） ----
    private final Setting<Double> animationExp = sgRender.add(new DoubleSetting.Builder()
        .name("动画指数").defaultValue(3).range(0, 10).sliderRange(0, 10).build());
    private final Setting<Boolean> renderProgress = sgRender.add(new BoolSetting.Builder()
        .name("渲染进度").defaultValue(true).build());
    private final Setting<SettingColor> targetColor = sgRender.add(new ColorSetting.Builder()
        .name("主目标颜色").defaultValue(new SettingColor(255, 255, 255, 255)).build());
    private final Setting<SettingColor> secondColor = sgRender.add(new ColorSetting.Builder()
        .name("副目标颜色").defaultValue(new SettingColor(255, 255, 255, 255)).build());
    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("渲染形状").defaultValue(ShapeMode.Both).build());
    private final Setting<SettingColor> sideStartColor = sgRender.add(new ColorSetting.Builder()
        .name("侧面起始颜色").defaultValue(new SettingColor(255, 255, 255, 0)).build());
    private final Setting<SettingColor> sideEndColor = sgRender.add(new ColorSetting.Builder()
        .name("侧面结束颜色").defaultValue(new SettingColor(255, 255, 255, 50)).build());
    private final Setting<SettingColor> lineStartColor = sgRender.add(new ColorSetting.Builder()
        .name("边框起始颜色").defaultValue(new SettingColor(255, 255, 255, 0)).build());
    private final Setting<SettingColor> lineEndColor = sgRender.add(new ColorSetting.Builder()
        .name("边框结束颜色").defaultValue(new SettingColor(255, 255, 255, 255)).build());
    private final Setting<SettingColor> secondSideStartColor = sgRender.add(new ColorSetting.Builder()
        .name("第二侧面起始色").defaultValue(new SettingColor(255, 255, 255, 0)).build());
    private final Setting<SettingColor> secondSideEndColor = sgRender.add(new ColorSetting.Builder()
        .name("第二侧面结束色").defaultValue(new SettingColor(255, 255, 255, 50)).build());
    private final Setting<SettingColor> secondLineStartColor = sgRender.add(new ColorSetting.Builder()
        .name("第二边框起始色").defaultValue(new SettingColor(255, 255, 255, 0)).build());
    private final Setting<SettingColor> secondLineEndColor = sgRender.add(new ColorSetting.Builder()
        .name("第二边框结束色").defaultValue(new SettingColor(255, 255, 255, 255)).build());

    // ---- 状态变量 ----
    public static BlockPos selfClickPos = null;
    public static int maxBreaksCount;
    public static int publicProgress = 0, secondPublicProgress = 0;
    public static boolean completed = false;
    public static BlockPos targetPos, secondPos;
    private static float progress, secondProgress;
    private long lastTime, secondLastTime;
    private static boolean started, secondStarted;
    private double render = 1, secondRender = 1;
    private int oldSlot = -1;
    private final com.example.addon.utils.math.Timer bypassTimer = new com.example.addon.utils.math.Timer();
    private final com.example.addon.utils.math.Timer timer = new com.example.addon.utils.math.Timer();
    private final com.example.addon.utils.math.Timer secondTimer = new com.example.addon.utils.math.Timer();
    public final com.example.addon.utils.math.Timer mineTimer = new com.example.addon.utils.math.Timer();
    private final com.example.addon.utils.math.Timer instantTimer = new com.example.addon.utils.math.Timer();
    private boolean hasSwitch = false, secondHasSwitch = false;

    public PacketMine() {
        super(TianyiAddon.CATEGORY, "PacketMine+", "高级发包挖掘，支持 FastBypass 和多目标");
        INSTANCE = this;
    }

    @Override public void onActivate() {
        maxBreaksCount = 0;
        hasSwitch = secondHasSwitch = false;
        bypassTimer.setMs(999999);
        mineTimer.setMs(999999);
        instantTimer.setMs(999999);
        timer.setMs(999999);
        secondTimer.setMs(999999);
        targetPos = secondPos = null;
        started = secondStarted = false;
        publicProgress = secondPublicProgress = 0;
        progress = secondProgress = 0;
        lastTime = secondLastTime = System.currentTimeMillis();
        render = secondRender = 1;
    }

    @Override public void onDeactivate() {
        if (hasSwitch) { InventoryUtil.switchToSlot(oldSlot); hasSwitch = false; }
        if (secondHasSwitch) { InventoryUtil.switchToSlot(oldSlot); secondHasSwitch = false; }
    }

    @EventHandler
    private void onStartBreakingBlock(StartBreakingBlockEvent event) {
        if (!BlockUtils.canBreak(event.blockPos)) return;
        event.cancel();
        if (!mineTimer.passedMs(mineDelay.get())) return;
        selfClickPos = event.blockPos;
        mine(event.blockPos);
    }

    public void mine(BlockPos pos) {
        mineTimer.reset();
        maxBreaksCount = 0;
        if (doubleBreak.get()) {
            if (targetPos != null && secondPos == null && !targetPos.equals(pos)) {
                if (completed) {
                    if (mineDelay.get() > 0) {
                        mineTimer.reset();
                        targetPos = null;
                        publicProgress = 0;
                        started = false;
                        progress = 0;
                        completed = false;
                        return;
                    }
                    targetPos = pos;
                    secondStarted = false;
                    secondProgress = secondPublicProgress = publicProgress = 0;
                    started = false;
                    progress = 0;
                    completed = false;
                } else {
                    secondPos = targetPos;
                    targetPos = pos;
                    secondStarted = false;
                    secondProgress = secondPublicProgress = 0;
                    started = false;
                }
            } else if (targetPos == null || !targetPos.equals(pos)) {
                publicProgress = 0;
                targetPos = pos;
                started = false;
                progress = 0;
                completed = false;
            }
        } else {
            if (!pos.equals(targetPos)) {
                publicProgress = 0;
                targetPos = pos;
                started = false;
                progress = 0;
                completed = false;
            }
        }
    }

    @Override
    public String getInfoString() {
        // 修复：添加空值检查，防止 HUD 渲染时崩溃
        if (mc.player == null || mc.world == null) return "";
        if (targetPos == null) return "";
        if (getTool(targetPos) == -1) return "0%";

        double max = getMineTicks(getTool(targetPos));
        if (max <= 0) return "0%";

        if (progress >= max * mineDamage.get()) return "☑ 100%";
        return publicProgress + "%";
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.world == null || mc.player == null) return;
        if (publicProgress >= 100) {
            selfClickPos = null;
            if (!instantMine.get()) targetPos = null;
        }
        if (secondPublicProgress >= 100) {
            selfClickPos = null;
            secondPos = null;
        }
        if (timer.passedMs(switchTime.get()) && hasSwitch && autoSwitch.get() != MineSwitchMode.None) {
            if (autoSwitch.get() == MineSwitchMode.Delay) InventoryUtil.switchToSlot(oldSlot);
            if (autoSwitch.get() == MineSwitchMode.Silent) sendPacket(new UpdateSelectedSlotC2SPacket(oldSlot));
            hasSwitch = false;
        }
        if (maxBreaksCount >= maxBreaks.get() * 10) {
            maxBreaksCount = 0;
            targetPos = null;
        }

        // Double break
        if (secondPos != null && doubleBreak.get()) {
            if (farCancel.get() && Math.sqrt(mc.player.getEyePos().squaredDistanceTo(secondPos.toCenterPos())) > range.get()) {
                secondPos = null;
                return;
            }
            double secondMax = getMineTicks2(getTool(secondPos));
            double secondDelta = (System.currentTimeMillis() - secondLastTime) / 1000d;
            secondPublicProgress = (int) (secondProgress / (secondMax * mineDamage.get()) * 100);
            secondLastTime = System.currentTimeMillis();
            if (!secondStarted) {
                secondStarted = true;
                secondProgress = 0;
                return;
            }
            Double secondDamage = mineDamage.get();
            if (!checkGround.get() || mc.player.isOnGround()) {
                secondProgress += secondDelta * 20;
            } else if (checkGround.get() && !mc.player.isOnGround()) {
                secondProgress += secondDelta * 4;
            }
            renderSecondAnimation(event, secondDelta, secondDamage);
            if (secondProgress >= secondMax * secondDamage) {
                sendStopSecond();
            }
        }

        if (doubleBreak.get()) {
            if (!usingPause.get() || !checkPause(onlyMain.get())) {
                if ((secondPublicProgress >= switchDamage.get() || publicProgress >= switchDamage.get()) && !hasSwitch && secondPos != null) {
                    int bestSlot = getTool(secondPos);
                    if (!hasSwitch) oldSlot = mc.player.getInventory().selectedSlot;
                    if (autoSwitch.get() != MineSwitchMode.None && bestSlot != -1) {
                        if (autoSwitch.get() == MineSwitchMode.Delay) InventoryUtil.switchToSlot(bestSlot);
                        if (autoSwitch.get() == MineSwitchMode.Silent) sendPacket(new UpdateSelectedSlotC2SPacket(bestSlot));
                        timer.reset();
                        hasSwitch = true;
                    }
                }
            }
        }

        if (targetPos != null) {
            if (farCancel.get() && Math.sqrt(mc.player.getEyePos().squaredDistanceTo(targetPos.toCenterPos())) > range.get()) {
                targetPos = null;
                return;
            }
            double max = getMineTicks(getTool(targetPos));
            publicProgress = (int) (progress / (max * mineDamage.get()) * 100);
            if (progress >= max * mineDamage.get() && completed) {
                if (isAir(targetPos) || mc.world.getBlockState(targetPos).isReplaceable()) maxBreaksCount = 0;
                if (!isAir(targetPos) && !mc.world.getBlockState(targetPos).isReplaceable() && !(usingPause.get() && checkPause(onlyMain.get())))
                    maxBreaksCount++;
            }

            if (instantMine.get() && completed) {
                Color side = getColor(sideStartColor.get(), sideEndColor.get(), 1);
                Color line = getColor(lineStartColor.get(), lineEndColor.get(), 1);
                event.renderer.box(new Box(targetPos), side, line, shapeMode.get(), 0);
                if (!mc.world.isAir(targetPos) && !mc.world.getBlockState(targetPos).isReplaceable() && instantTimer.passedMs(instantDelay.get())) {
                    sendStop();
                    instantTimer.reset();
                }
                return;
            }

            double delta = (System.currentTimeMillis() - lastTime) / 1000d;
            lastTime = System.currentTimeMillis();
            if (!started) {
                sendStart(targetPos);
                return;
            }
            Double damage = mineDamage.get();
            if (!checkGround.get() || mc.player.isOnGround()) {
                progress += delta * 20;
            } else if (checkGround.get() && !mc.player.isOnGround()) {
                progress += delta * 4;
            }
            renderAnimation(event, delta, damage);
            if (progress >= max * damage) {
                sendStop();
                completed = true;
                if (!instantMine.get() && secondPos == null) targetPos = null;
            }
        }
    }

    private void sendPacket(net.minecraft.network.packet.Packet<?> packet) {
        if (mc.getNetworkHandler() != null) mc.getNetworkHandler().sendPacket(packet);
    }

    private void sendStart(BlockPos pos) {
        if (secondPos != null) {
            sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK, secondPos, BlockUtil.getClickSide(secondPos)));
            long delay = packetDelay.get();
            java.util.Timer timer = new java.util.Timer();
            timer.schedule(new TimerTask() {
                @Override
                public void run() {
                    mc.execute(() -> {
                        sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.START_DESTROY_BLOCK, pos, BlockUtil.getClickSide(pos)));
                        if (fastBypass.get()) sendFakePackets();
                    });
                    timer.cancel();
                }
            }, delay);
        } else {
            sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.START_DESTROY_BLOCK, pos, BlockUtil.getClickSide(pos)));
            if (fastBypass.get()) sendFakePackets();
        }
        sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.START_DESTROY_BLOCK, pos, BlockUtil.getClickSide(pos)));
        if (fastBypass.get()) sendFakePackets();
        mc.player.swingHand(Hand.MAIN_HAND);
        if (pos.equals(targetPos)) {
            started = true;
            progress = 0;
        } else {
            secondStarted = true;
            secondProgress = 0;
        }
    }

    private void sendStop() {
        if (targetPos == null) return;  // 修复：添加空值检查
        if (usingPause.get() && checkPause(onlyMain.get())) return;
        if (!doubleBreak.get() || secondPos == null) {
            int bestSlot = getTool(targetPos);
            if (!hasSwitch) oldSlot = mc.player.getInventory().selectedSlot;
            if (autoSwitch.get() != MineSwitchMode.None && bestSlot != -1) {
                if (autoSwitch.get() == MineSwitchMode.Delay) InventoryUtil.switchToSlot(bestSlot);
                if (autoSwitch.get() == MineSwitchMode.Silent) sendPacket(new UpdateSelectedSlotC2SPacket(bestSlot));
                timer.reset();
                hasSwitch = true;
            }
        }
        if (bypassGround.get() && !mc.player.isFallFlying() && targetPos != null && !isAir(targetPos) && !mc.player.isOnGround()) {
            mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.Full(mc.player.getX(), mc.player.getY() + 1.0e-9, mc.player.getZ(), mc.player.getYaw(), mc.player.getPitch(), true));
            mc.player.onLanding();
        }
        if (swing.get()) mc.player.swingHand(Hand.MAIN_HAND);
        sendSequencedPacket(id -> new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK, targetPos, BlockUtil.getClickSide(targetPos), id));
    }

    private void sendStopSecond() {
        if (bypassGround.get() && !mc.player.isFallFlying() && secondPos != null && !isAir(secondPos) && !mc.player.isOnGround()) {
            mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.Full(mc.player.getX(), mc.player.getY() + 1.0e-9, mc.player.getZ(), mc.player.getYaw(), mc.player.getPitch(), true));
            mc.player.onLanding();
        }
        if (swing.get()) mc.player.swingHand(Hand.MAIN_HAND);
    }

    private void sendFakePackets() {
        if (mc.player == null) return;  // 修复：添加空值检查
        BlockPos fakePos = mc.player.getBlockPos().up(7891);
        for (int i = 0; i < 5; i++) {
            sendSequencedPacket(id -> new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.START_DESTROY_BLOCK, fakePos, Direction.DOWN, id));
        }
    }

    // 在 PacketMine 类中添加这个方法
    public void setDoubleBreak(boolean enabled) {
        doubleBreak.set(enabled);
    }

    public boolean getDoubleBreak() {
        return doubleBreak.get();
    }

    private PendingUpdateManager getPendingUpdateManager() {
        try {
            Field field = ClientWorld.class.getDeclaredField("pendingUpdateManager");
            field.setAccessible(true);
            return (PendingUpdateManager) field.get(mc.world);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private void sendSequencedPacket(SequencedPacketCreator packetCreator) {
        if (mc.getNetworkHandler() == null || mc.world == null) return;
        PendingUpdateManager manager = getPendingUpdateManager();
        if (manager == null) return;
        manager.incrementSequence();
        int i = manager.getSequence();
        try {
            mc.getNetworkHandler().sendPacket(packetCreator.predict(i));
        } finally {
            manager.close();
        }
    }

    private boolean isAir(BlockPos breakPos) {
        if (mc.world == null) return true;  // 修复：添加空值检查
        return mc.world.isAir(breakPos) || BlockUtil.getBlock(breakPos) == Blocks.FIRE && BlockUtil.hasCrystal(breakPos);
    }

    private int getTool(BlockPos pos) {
        // 修复：添加空值检查
        if (mc.player == null || mc.world == null || pos == null) return -1;

        int index = -1;
        float CurrentFastest = 1.0f;
        for (int i = 0; i < 9; ++i) {
            final ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack != ItemStack.EMPTY) {
                final float digSpeed = InventoryUtil.getEnchantmentLevel(stack, Enchantments.EFFICIENCY);
                final float destroySpeed = stack.getMiningSpeedMultiplier(mc.world.getBlockState(pos));
                if (digSpeed + destroySpeed > CurrentFastest) {
                    CurrentFastest = digSpeed + destroySpeed;
                    index = i;
                }
            }
        }
        return index;
    }

    private float getMineTicks(int slot) {
        // 修复：添加空值检查
        if (targetPos == null || mc.world == null || mc.player == null) return 20;
        return calcMineTicks(targetPos, slot);
    }

    private float getMineTicks2(int slot) {
        // 修复：添加空值检查
        if (secondPos == null || mc.world == null || mc.player == null) return 20;
        return calcMineTicks(secondPos, slot);
    }

    private float calcMineTicks(BlockPos pos, int slot) {
        // 修复：添加空值检查
        if (mc.world == null || mc.player == null || pos == null) return 20;
        BlockState state = mc.world.getBlockState(pos);
        float hardness = state.getHardness(mc.world, pos);
        if (hardness < 0) return Float.MAX_VALUE;
        if (hardness == 0) return 1;
        ItemStack stack = slot == -1 ? ItemStack.EMPTY : mc.player.getInventory().getStack(slot);
        boolean canHarvest = stack.isSuitableFor(state);
        float speed = stack.getMiningSpeedMultiplier(state);
        int efficiency = InventoryUtil.getEnchantmentLevel(stack, Enchantments.EFFICIENCY);
        if (efficiency > 0 && speed > 1.0f) speed += efficiency * efficiency + 1;
        if (mc.player.hasStatusEffect(StatusEffects.HASTE)) {
            int amp = mc.player.getStatusEffect(StatusEffects.HASTE).getAmplifier();
            speed *= 1.0f + (amp + 1) * 0.2f;
        }
        if (mc.player.hasStatusEffect(StatusEffects.MINING_FATIGUE)) {
            int amp = mc.player.getStatusEffect(StatusEffects.MINING_FATIGUE).getAmplifier();
            speed *= switch (amp) {
                case 0 -> 0.3f;
                case 1 -> 0.09f;
                case 2 -> 0.0027f;
                default -> 0.00081f;
            };
        }
        float damage = speed / hardness / (canHarvest ? 30f : 100f);
        if (damage <= 0) return Float.MAX_VALUE;
        return 1f / damage;
    }

    private void renderAnimation(Render3DEvent event, double delta, double damage) {
        // 修复：添加空值检查
        if (targetPos == null) return;
        render = MathHelper.clamp(render + delta * 2, -2, 2);
        double max = getMineTicks(getTool(targetPos));
        double p = 1 - MathHelper.clamp(progress / (max * damage), 0, 1);
        p = Math.pow(p, animationExp.get());
        p = 1 - p;
        double size = p / 2;
        Box box = new Box(
            targetPos.getX() + 0.5 - size, targetPos.getY() + 0.5 - size, targetPos.getZ() + 0.5 - size,
            targetPos.getX() + 0.5 + size, targetPos.getY() + 0.5 + size, targetPos.getZ() + 0.5 + size);
        Color side = getColor(sideStartColor.get(), sideEndColor.get(), p);
        Color line = getColor(lineStartColor.get(), lineEndColor.get(), p);
        event.renderer.box(box, side, line, shapeMode.get(), 0);
    }

    private void renderSecondAnimation(Render3DEvent event, double delta, double damage) {
        // 修复：添加空值检查
        if (secondPos == null) return;
        secondRender = MathHelper.clamp(secondRender + delta * 2, -2, 2);
        double max = getMineTicks2(getTool(secondPos));
        double p = 1 - MathHelper.clamp(secondProgress / (max * damage), 0, 1);
        p = Math.pow(p, animationExp.get());
        p = 1 - p;
        double size = p / 2;
        Box box = new Box(
            secondPos.getX() + 0.5 - size, secondPos.getY() + 0.5 - size, secondPos.getZ() + 0.5 - size,
            secondPos.getX() + 0.5 + size, secondPos.getY() + 0.5 + size, secondPos.getZ() + 0.5 + size);
        Color side = getColor(secondSideStartColor.get(), secondSideEndColor.get(), p);
        Color line = getColor(secondLineStartColor.get(), secondLineEndColor.get(), p);
        event.renderer.box(box, side, line, shapeMode.get(), 0);
    }

    private Color getColor(Color start, Color end, double progress) {
        return new Color(lerp(start.r, end.r, progress), lerp(start.g, end.g, progress),
            lerp(start.b, end.b, progress), lerp(start.a, end.a, progress));
    }

    private int lerp(double start, double end, double d) {
        return (int) Math.round(start + (end - start) * d);
    }

    public boolean checkPause(boolean onlyMain) {
        if (mc.player == null) return false;  // 修复：添加空值检查
        return mc.options.useKey.isPressed() && (!onlyMain || mc.player.getActiveHand() == Hand.MAIN_HAND);
    }

    // ========== 外部 API ==========
    /** 是否正在挖掘（包括双挖） */
    public boolean isMining() {
        return targetPos != null || secondPos != null;
    }

    /** 获取当前主目标坐标（如果有双挖则返回主目标） */
    public BlockPos getTarget() {
        return targetPos;
    }

    /** 停止所有挖掘并重置状态 */
    public void stopMining() {
        targetPos = null;
        secondPos = null;
        started = false;
        secondStarted = false;
        completed = false;
        progress = 0;
        secondProgress = 0;
        publicProgress = 0;
        secondPublicProgress = 0;
        maxBreaksCount = 0;
        selfClickPos = null;
        if (hasSwitch) { InventoryUtil.switchToSlot(oldSlot); hasSwitch = false; }
        if (secondHasSwitch) { InventoryUtil.switchToSlot(oldSlot); secondHasSwitch = false; }
    }

    /** 外部直接指定一个方块开始挖掘 */
    public void startMining(BlockPos pos) {
        if (pos == null || mc.world == null) return;
        if (!BlockUtils.canBreak(pos)) return;
        selfClickPos = pos;
        mine(pos);
    }
}
