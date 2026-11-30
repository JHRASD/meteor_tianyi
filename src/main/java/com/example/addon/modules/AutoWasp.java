package com.example.addon.modules;

import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.entity.EntityUtils;
import meteordevelopment.meteorclient.utils.entity.SortPriority;
import meteordevelopment.meteorclient.utils.entity.Target;
import meteordevelopment.meteorclient.utils.entity.TargetUtils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.GameMode;

import java.util.ArrayList;
import java.util.List;

public class AutoWasp extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");
    private final SettingGroup sgSeparateView = settings.createGroup("分离视角");

    private final List<Entity> targets = new ArrayList<>();
    private boolean isRotating = false;
    private float prevYaw = 0;
    private float prevPitch = 0;
    private float serverYaw = 0;
    private float serverPitch = 0;
    private long lastPacketTime = 0;

    // 通用设置
    private final Setting<SortPriority> priority = sgGeneral.add(new EnumSetting.Builder<SortPriority>()
        .name("范围内多个敌人的选择优先级")
        .description("范围内多个敌人的选择优先级")
        .defaultValue(SortPriority.ClosestAngle)
        .build()
    );

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("检测范围")
        .description("检测范围")
        .defaultValue(50.0)
        .range(0, 192)
        .sliderRange(0, 192)
        .build()
    );

    private final Setting<Boolean> dynamic = sgGeneral.add(new BoolSetting.Builder()
        .name("动态索敌")
        .description("动态索敌")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> onlyAir = sgGeneral.add(new BoolSetting.Builder()
        .name("仅限空中")
        .description("仅限空中")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> preventGround = sgGeneral.add(new BoolSetting.Builder()
        .name("防落地")
        .description("防落地")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> compat = sgGeneral.add(new BoolSetting.Builder()
        .name("rotation-compat")
        .description("转头兼容")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoFirework = sgGeneral.add(new BoolSetting.Builder()
        .name("自动使用烟花火箭")
        .description("自动使用烟花火箭")
        .defaultValue(true)
        .build()
    );

    // 分离视角设置
    private final Setting<Boolean> separateView = sgSeparateView.add(new BoolSetting.Builder()
        .name("分离视角")
        .description("分离视角: 摄像机自由移动，身体朝向目标")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> rotationSpeed = sgSeparateView.add(new DoubleSetting.Builder()
        .name("身体旋转速度")
        .description("身体旋转速度 (度/秒)")
        .defaultValue(180.0)
        .min(1.0)
        .max(360.0)
        .sliderMin(1.0)
        .sliderMax(360.0)
        .build()
    );

    private final Setting<Integer> packetDelay = sgSeparateView.add(new IntSetting.Builder()
        .name("发包延迟")
        .description("发包延迟 (毫秒)")
        .defaultValue(20)
        .min(1)
        .max(100)
        .sliderMin(1)
        .sliderMax(100)
        .build()
    );

    // 渲染设置
    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("是否渲染")
        .description("是否渲染")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("渲染模式")
        .description("渲染模式")
        .defaultValue(ShapeMode.Both)
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("边颜色")
        .description("边颜色")
        .defaultValue(new SettingColor(160, 0, 225, 35))
        .visible(() -> render.get() && shapeMode.get().sides())
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("轮廓颜色r")
        .description("轮廓颜色")
        .defaultValue(new SettingColor(255, 255, 255, 50))
        .visible(() -> render.get() && shapeMode.get().lines())
        .build()
    );

    public AutoWasp() {
        super(Categories.Combat, "鞘翅追人", "鞘翅追人 - 自动追踪玩家");
    }

    @Override
    public void onActivate() {
        targets.clear();
        isRotating = false;
        lastPacketTime = 0;
        serverYaw = 0;
        serverPitch = 0;

        if (mc.player != null) {
            prevYaw = mc.player.getYaw();
            prevPitch = mc.player.getPitch();
            serverYaw = prevYaw;
            serverPitch = prevPitch;
        }

        if (!dynamic.get()) {
            findTarget();
        }

        // 自动使用烟花火箭
        if (autoFirework.get() && mc.player != null) {
            useFirework();
        }
    }

    @Override
    public void onDeactivate() {
        targets.clear();
        stopRotation();
    }

    private void useFirework() {
        if (mc.player == null || mc.interactionManager == null) return;

        // 查找烟花火箭
        FindItemResult firework = InvUtils.find(Items.FIREWORK_ROCKET);

        if (firework.found()) {
            // 切换到烟花火箭
            InvUtils.swap(firework.slot(), false);

            // 使用烟花火箭
            if (mc.player.getMainHandStack().getItem() == Items.FIREWORK_ROCKET) {
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            }
        }
    }

    private void findTarget() {
        TargetUtils.getList(targets, entity -> {
            if (!(entity instanceof PlayerEntity player)) return false;

            // 排除友军和自己
            if (Friends.get().isFriend(player) || entity == mc.player) return false;

            // 检查距离
            Box hitbox = entity.getBoundingBox();
            double closestX = MathHelper.clamp(mc.player.getX(), hitbox.minX, hitbox.maxX);
            double closestY = MathHelper.clamp(mc.player.getY(), hitbox.minY, hitbox.maxY);
            double closestZ = MathHelper.clamp(mc.player.getZ(), hitbox.minZ, hitbox.maxZ);

            return PlayerUtils.isWithin(closestX, closestY, closestZ, range.get());
        }, priority.get(), 1);
    }

    @EventHandler
    private void onRender3d(Render3DEvent event) {
        // 安全检查
        if (mc.player == null || !mc.player.isAlive() ||
            PlayerUtils.getGameMode() == GameMode.SPECTATOR) {
            stopRotation();
            return;
        }

        // 动态索敌
        if (dynamic.get() || targets.isEmpty()) {
            findTarget();
        }

        // 检查是否应该旋转
        boolean shouldYaw = shouldRotateYaw();
        boolean shouldPitch = shouldRotatePitch();

        // 处理目标追踪
        if (!targets.isEmpty()) {
            Entity primary = targets.get(0);

            // 检查条件：是否在空中、目标是否在地面
            boolean airCondition = !onlyAir.get() || !mc.player.isOnGround();
            boolean groundCondition = !preventGround.get() || !primary.isOnGround();

            if (airCondition) {
                // 分离视角模式
                if (separateView.get()) {
                    // 计算目标角度
                    float targetYaw = (float) Rotations.getYaw(primary);
                    float targetPitch = primary.isOnGround() && preventGround.get()
                        ? -90.0f  // 向下看地面
                        : (float) Rotations.getPitch(primary, Target.Body);

                    // 平滑旋转到目标角度
                    float delta = (float) (rotationSpeed.get() * event.frameTime);

                    // 更新服务器角度（身体朝向）
                    serverYaw = rotateTowards(serverYaw, targetYaw, delta);
                    serverPitch = rotateTowards(serverPitch, targetPitch, delta);

                    // 发送旋转包给服务器（控制身体朝向）
                    if (shouldYaw && groundCondition) {
                        sendRotationPacket(serverYaw, serverPitch);
                    }

                    isRotating = true;

                    // 注意：不修改本地摄像机角度，玩家可以自由移动鼠标

                } else {
                    // 原始模式：同时控制摄像机和身体
                    if (shouldYaw && groundCondition) {
                        float targetYaw = (float) Rotations.getYaw(primary);
                        if (isRotating || Math.abs(mc.player.getYaw() - targetYaw) > 1.0f) {
                            startRotation();
                            mc.player.setYaw(targetYaw);
                            serverYaw = targetYaw;
                        }
                    }

                    if (shouldPitch) {
                        float targetPitch;
                        if (primary.isOnGround() && preventGround.get()) {
                            targetPitch = -90.0f; // 向下看地面
                        } else {
                            targetPitch = (float) Rotations.getPitch(primary, Target.Body);
                        }

                        if (isRotating || Math.abs(mc.player.getPitch() - targetPitch) > 1.0f) {
                            startRotation();
                            mc.player.setPitch(targetPitch);
                            serverPitch = targetPitch;
                        }
                    }
                }

                // 渲染目标框
                if (render.get() && primary != null) {
                    renderTargetBox(event, primary);
                }

                // 自动使用烟花火箭
                if (autoFirework.get() && mc.player.isFallFlying()) {
                    useFirework();
                }
            }
        } else {
            stopRotation();
        }

        // 停止旋转的条件
        if (!shouldYaw && !shouldPitch && !separateView.get()) {
            stopRotation();
        }
    }

    private float rotateTowards(float current, float target, float maxStep) {
        float difference = MathHelper.wrapDegrees(target - current);

        if (Math.abs(difference) > maxStep) {
            difference = Math.copySign(maxStep, difference);
        }

        return MathHelper.wrapDegrees(current + difference);
    }

    private void sendRotationPacket(float yaw, float pitch) {
        if (mc.player == null || mc.getNetworkHandler() == null) return;

        long currentTime = System.currentTimeMillis();

        // 控制发包频率
        if (currentTime - lastPacketTime >= packetDelay.get()) {
            // 发送旋转包给服务器
            PlayerMoveC2SPacket.LookAndOnGround packet =
                new PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch, mc.player.isOnGround());
            mc.getNetworkHandler().sendPacket(packet);

            lastPacketTime = currentTime;
        }
    }

    private void renderTargetBox(Render3DEvent event, Entity entity) {
        try {
            // 计算插值位置
            double x = MathHelper.lerp(event.tickDelta, entity.lastRenderX, entity.getX()) - entity.getX();
            double y = MathHelper.lerp(event.tickDelta, entity.lastRenderY, entity.getY()) - entity.getY();
            double z = MathHelper.lerp(event.tickDelta, entity.lastRenderZ, entity.getZ()) - entity.getZ();

            Box box = entity.getBoundingBox();

            // 渲染盒子
            event.renderer.box(
                x + box.minX, y + box.minY, z + box.minZ,
                x + box.maxX, y + box.maxY, z + box.maxZ,
                sideColor.get(), lineColor.get(), shapeMode.get(), 0
            );
        } catch (Exception ignored) {
            // 渲染错误忽略
        }
    }

    private void startRotation() {
        if (!isRotating && mc.player != null) {
            prevYaw = mc.player.getYaw();
            prevPitch = mc.player.getPitch();
            isRotating = true;
        }
    }

    private void stopRotation() {
        if (isRotating && mc.player != null) {
            // 可选：恢复原来的视角
            // mc.player.setYaw(prevYaw);
            // mc.player.setPitch(prevPitch);
            isRotating = false;
        }
    }

    private boolean shouldRotateYaw() {
        if (!compat.get()) return true;

        return mc.options != null &&
            !mc.options.backKey.isPressed() &&
            !mc.options.leftKey.isPressed() &&
            !mc.options.rightKey.isPressed();
    }

    private boolean shouldRotatePitch() {
        if (!compat.get()) return true;

        return mc.options != null &&
            !mc.options.jumpKey.isPressed() &&
            !mc.options.sneakKey.isPressed();
    }

    @Override
    public String getInfoString() {
        if (!targets.isEmpty() && targets.get(0) != null) {
            String targetName = EntityUtils.getName(targets.get(0));
            if (separateView.get() && isRotating) {
                return targetName + " [分离]";
            }
            return targetName;
        }
        return null;
    }
}
