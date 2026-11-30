package com.example.addon.Manager;

import com.example.addon.events.impl.*;
import com.example.addon.mixins.Accessor.IClientPlayerEntity;
import com.example.addon.utils.math.MathUtil;
import com.example.addon.utils.math.Timer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.example.addon.Manager.RotationSettings.*;

public class RotationManager {
    public static final RotationManager INSTANCE = new RotationManager();

    // ── 简易事件总线 ──
    private final Map<Class<?>, List<Consumer<Object>>> listeners = new HashMap<>();

    public <T> void on(Class<T> eventType, Consumer<T> handler) {
        listeners.computeIfAbsent(eventType, k -> new ArrayList<>())
            .add(obj -> handler.accept(eventType.cast(obj)));
    }

    @SuppressWarnings("unchecked")
    private void post(Object event) {
        List<Consumer<Object>> list = listeners.get(event.getClass());
        if (list != null) {
            for (Consumer<Object> handler : list) handler.accept(event);
        }
    }

    public static final Timer ROTATE_TIMER = new Timer();
    public static Vec3d directionVec = null;
    public static boolean snapBack = false;
    public static float fixYaw, fixPitch;
    public float nextYaw, nextPitch;
    public float rotationYaw, rotationPitch;
    public float lastYaw, lastPitch;
    public Vec3d crossHairUpdatePos;
    private int ticksExisted;

    private static float renderPitch;
    private static float renderYawOffset;
    private static float prevRenderPitch;
    private static float prevRenderYawOffset;
    private static float prevRotationYawHead;
    private static float rotationYawHead;

    private float prevYaw, prevPitch;
    private final Timer playerNullTimer = new Timer();

    // ★ 放置模块在放置瞬间设为 true，禁止移动修正，避免视角冲突
    public static boolean suppressMovementSync = false;

    // ★ 标记即将交互，让下一个移动包使用真实视角
    private boolean pendingInteract = false;

    // ★ 鞘翅飞行控制模式：true = 模块控制角度，false = 玩家自己控制
    public static boolean elytraModuleControl = false;

    // ★ 鞘翅飞行时模块请求的目标角度（由模块通过 RotationEvent 设置，我们在此缓存）
    private float elytraTargetYaw = 0;
    private float elytraTargetPitch = 0;
    private boolean elytraHasTarget = false;

    public RotationManager() {
        playerNullTimer.reset();

        on(InteractItemEvent.class, this::onInteractItem);
        on(InteractBlockEvent.class, this::onInteractBlock);
        on(DoAttackEvent.class, this::doAttack);
        on(TickMovementEvent.class, this::onTickMovement);
        on(SendMovementPacketsEvent.class, this::update);
        on(UpdateRotateEvent.class, this::onLastRotation);
        on(TravelEvent.class, this::travel);
        on(JumpEvent.class, this::onJump);
        on(FireworkShooterRotationEvent.class, this::onFirework);
        on(KeyboardInputEvent.class, this::onKeyInput);
        on(PacketEvent.Sent.class, this::onPacketSend);
        on(TickEvent.class, this::onUpdateWalkingPost);
    }

    public static void postEvent(Object event) {
        INSTANCE.post(event);
    }

    // ── 修复后的交互事件：不再发送额外的旋转包，改为劫持 fixYaw 让移动包携带真实视角 ──
    private void onInteractItem(InteractItemEvent event) {
        if (!interactRotation) return;
        var player = mc().player;
        if (player == null) return;
        // ★ 鞘翅飞行且模块控制时，交互也要保护（使用真实视角）
        if (player.isFallFlying() && elytraModuleControl) {
            // 模块控制飞行时交互，仍需要临时使用真实视角
        }

        if (event.isPre()) {
            pendingInteract = true;
            fixYaw = player.getYaw();
            fixPitch = player.getPitch();
        } else {
            pendingInteract = false;
        }
    }

    private void onInteractBlock(InteractBlockEvent event) {
        if (!interactRotation) return;
        var player = mc().player;
        if (player == null) return;

        if (event.isPre()) {
            pendingInteract = true;
            fixYaw = player.getYaw();
            fixPitch = player.getPitch();
        } else {
            pendingInteract = false;
        }
    }

    private void doAttack(DoAttackEvent event) {
        if (!interactRotation) return;
        var player = mc().player;
        if (player == null) return;

        if (event.isPre()) {
            pendingInteract = true;
            fixYaw = player.getYaw();
            fixPitch = player.getPitch();
        } else {
            pendingInteract = false;
        }
    }

    // ── Snap 机制（保留原样供其他模块使用） ──
    public void snapBack() {
        var player = mc().player;
        if (player == null) return;
        if (snapBackForce) {
            mc().getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.Full(
                player.getX(), player.getY(), player.getZ(),
                this.rotationYaw, this.rotationPitch,
                player.isOnGround()
            ));
        } else if (snapBackTick) {
            snapBack = true;
        }
    }

    public void snapAt(float yaw, float pitch) {
        var player = mc().player;
        if (player == null) return;
        setRenderRotation(yaw, pitch, true);
        if (grimRotation) {
            mc().getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.Full(
                player.getX(), player.getY(), player.getZ(),
                yaw, pitch, player.isOnGround()
            ));
        } else {
            mc().getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
                yaw, pitch, player.isOnGround()
            ));
        }
    }

    public void snapAt(Vec3d directionVec) {
        float[] angle = getRotation(directionVec);
        snapAt(angle[0], angle[1]);
    }

    public void lookAt(Vec3d directionVec) {
        rotationTo(directionVec);
        snapAt(directionVec);
    }

    public void lookAt(BlockPos pos, Direction side) {
        Vec3d hitVec = pos.toCenterPos().add(
            new Vec3d(side.getVector().getX() * 0.5,
                side.getVector().getY() * 0.5,
                side.getVector().getZ() * 0.5)
        );
        lookAt(hitVec);
    }

    public void rotationTo(Vec3d vec3d) {
        ROTATE_TIMER.reset();
        directionVec = vec3d;
    }

    // ── FOV ──
    public boolean inFov(Vec3d target, float fov) {
        var player = mc().player;
        if (player == null) return false;
        Vec3d eyes = crossHairUpdatePos != null ? crossHairUpdatePos
            : new Vec3d(player.getX(), player.getY() + player.getEyeHeight(player.getPose()), player.getZ());
        float[] angle = getRotation(eyes, target);
        return inFov(angle[0], angle[1], fov);
    }

    public boolean inFov(float yaw, float pitch, float fov) {
        float yawDiff = MathHelper.angleBetween(yaw, this.rotationYaw);
        float pitchDiff = Math.abs(pitch - this.rotationPitch);
        return yawDiff * yawDiff + pitchDiff * pitchDiff <= fov * fov;
    }

    // ── Tick ──
    private void onTickMovement(TickMovementEvent event) {
        var player = mc().player;
        if (player == null) return;
        crossHairUpdatePos = new Vec3d(player.getX(),
            player.getY() + player.getEyeHeight(player.getPose()), player.getZ());

        if (player.isFallFlying()) {
            // ★ 鞘翅飞行时
            if (elytraModuleControl) {
                // 模块控制模式：从 RotationEvent 获取目标角度
                UpdateRotateEvent ure = UpdateRotateEvent.get(player.getYaw(), player.getPitch());
                post(ure);
                this.nextYaw = ure.getYaw();
                this.nextPitch = ure.getPitch();

                // 同时处理 RotationEvent，支持平滑转向
                RotationEvent rotEvent = RotationEvent.get();
                post(rotEvent);
                if (rotEvent.getRotation()) {
                    elytraTargetYaw = rotEvent.getYaw();
                    elytraTargetPitch = rotEvent.getPitch();
                    elytraHasTarget = true;
                } else if (rotEvent.getTarget() != null) {
                    float[] angles = getRotation(rotEvent.getTarget());
                    elytraTargetYaw = angles[0];
                    elytraTargetPitch = angles[1];
                    elytraHasTarget = true;
                } else {
                    elytraHasTarget = false;
                }

                if (!pendingInteract) {
                    fixYaw = this.nextYaw;
                    fixPitch = this.nextPitch;
                }
            } else {
                // 玩家控制模式：跟随玩家实时视角，不做任何模块角度覆盖
                // 不清除 nextYaw/Pitch，让 update 方法使用 player.getYaw()
                if (!pendingInteract) {
                    fixYaw = player.getYaw();
                    fixPitch = player.getPitch();
                }
            }
        } else if (movementSync && !isBaritoneActive()) {
            // 非飞行时的正常模块角度处理
            UpdateRotateEvent ure = UpdateRotateEvent.get(player.getYaw(), player.getPitch());
            post(ure);
            this.nextYaw = ure.getYaw();
            this.nextPitch = ure.getPitch();
            if (!pendingInteract) {
                fixYaw = this.nextYaw;
                fixPitch = this.nextPitch;
            }
        }
    }

    // ── 发包前 ──
    private void update(SendMovementPacketsEvent event) {
        var player = mc().player;
        if (player == null) return;

        float yawToSend, pitchToSend;

        // ★ 交互 tick 强制使用真实视角，过 Grim 检查
        if (pendingInteract) {
            yawToSend = player.getYaw();
            pitchToSend = player.getPitch();
        }
        // ★ 鞘翅飞行处理
        else if (player.isFallFlying()) {
            if (elytraModuleControl && elytraHasTarget) {
                // 模块控制模式：使用平滑步进计算角度
                float[] smoothed = injectStep(
                    new float[]{elytraTargetYaw, elytraTargetPitch},
                    steps  // 使用全局 steps 或飞行专用步长
                );
                yawToSend = smoothed[0];
                pitchToSend = smoothed[1];
                // 更新 nextYaw/Pitch 用于下次步进
                this.nextYaw = yawToSend;
                this.nextPitch = pitchToSend;
            } else {
                // 玩家控制模式：使用实时视角
                yawToSend = player.getYaw();
                pitchToSend = player.getPitch();
            }
        }
        // ★ 长期放置且禁止移动修正时，使用实时视角保证一致性
        else if (suppressMovementSync) {
            yawToSend = player.getYaw();
            pitchToSend = player.getPitch();
        }
        else if (movementSync && !isBaritoneActive()) {
            yawToSend = this.nextYaw;
            pitchToSend = this.nextPitch;
        } else {
            UpdateRotateEvent ure = UpdateRotateEvent.get(event.getYaw(), event.getPitch());
            post(ure);
            yawToSend = ure.getYaw();
            pitchToSend = ure.getPitch();
        }

        event.setYaw(yawToSend);
        event.setPitch(pitchToSend);

        // ★ 更新当前旋转为已发送的角度，供 FOV 判断等方法使用
        this.rotationYaw = yawToSend;
        this.rotationPitch = pitchToSend;
    }

    // ── 最终旋转处理 ──
    private void onLastRotation(UpdateRotateEvent event) {
        RotationEvent rotEvent = RotationEvent.get();
        post(rotEvent);
        if (rotEvent.getRotation()) {
            float[] s = injectStep(new float[]{rotEvent.getYaw(), rotEvent.getPitch()}, rotEvent.getSpeed());
            event.setYaw(s[0]); event.setPitch(s[1]);
        } else if (rotEvent.getTarget() != null) {
            float[] s = injectStep(rotEvent.getTarget(), rotEvent.getSpeed());
            event.setYaw(s[0]); event.setPitch(s[1]);
        } else if (!event.isModified() && look && directionVec != null
            && !ROTATE_TIMER.passed((long) (rotateTime * 1000.0))) {
            float[] s = injectStep(directionVec, steps);
            event.setYaw(s[0]); event.setPitch(s[1]);
        } else {
            var player = mc().player;
            if (player != null) {
                event.setYaw(player.getYaw());
                event.setPitch(player.getPitch());
            }
        }
    }

    // ── MovementSync 移动修正 ──
    private void travel(TravelEvent e) {
        if (!movementSync || isBaritoneActive() || suppressMovementSync) return;
        var player = mc().player;
        if (player == null || player.isRiding()) return;

        // ★ 鞘翅飞行时的移动修正
        if (player.isFallFlying()) {
            if (elytraModuleControl) {
                // 模块控制模式：执行移动修正，让移动方向跟随模块角度
                if (e.isPre()) {
                    prevYaw = player.getYaw();
                    prevPitch = player.getPitch();
                    player.setYaw(fixYaw);
                    player.setPitch(fixPitch);
                } else {
                    player.setYaw(prevYaw);
                    player.setPitch(prevPitch);
                }
            }
            // 玩家控制模式：不修正，让玩家自己控制
            return;
        }

        // 非飞行模式的原逻辑
        if (e.isPre()) {
            prevYaw = player.getYaw();
            prevPitch = player.getPitch();
            player.setYaw(fixYaw);
            player.setPitch(fixPitch);
        } else {
            player.setYaw(prevYaw);
            player.setPitch(prevPitch);
        }
    }

    private void onJump(JumpEvent e) {
        if (!movementSync || isBaritoneActive() || suppressMovementSync) return;
        var player = mc().player;
        if (player == null || player.isRiding()) return;

        // ★ 鞘翅飞行时的跳跃处理
        if (player.isFallFlying()) {
            if (elytraModuleControl && fixYaw != 0 && fixPitch != 0) {
                if (e.isPre()) {
                    prevYaw = player.getYaw();
                    prevPitch = player.getPitch();
                    player.setYaw(fixYaw);
                    player.setPitch(fixPitch);
                } else {
                    player.setYaw(prevYaw);
                    player.setPitch(prevPitch);
                }
            }
            return;
        }

        // 非飞行模式的原逻辑
        if (e.isPre()) {
            prevYaw = player.getYaw();
            prevPitch = player.getPitch();
            player.setYaw(fixYaw);
            player.setPitch(fixPitch);
        } else {
            player.setYaw(prevYaw);
            player.setPitch(prevPitch);
        }
    }

    private void onFirework(FireworkShooterRotationEvent event) {
        if (!movementSync || isBaritoneActive()) return;
        if (event.shooter == mc().player) {
            event.yaw = fixYaw;
            event.pitch = fixPitch;
            event.cancel();
        }
    }

    private void onKeyInput(KeyboardInputEvent e) {
        if (!movementSync || isBaritoneActive()) return;
        var player = mc().player;
        if (player == null || player.isRiding()) return;

        // ★ 鞘翅飞行时的键盘输入处理
        if (player.isFallFlying()) {
            if (elytraModuleControl) {
                // 模块控制模式：根据模块角度修正键盘输入
                float mF = player.input.movementForward;
                float mS = player.input.movementSideways;
                float delta = (player.getYaw() - fixYaw) * ((float) Math.PI / 180);
                float cos = MathHelper.cos(delta);
                float sin = MathHelper.sin(delta);
                player.input.movementSideways = Math.round(mS * cos - mF * sin);
                player.input.movementForward = Math.round(mF * cos + mS * sin);
            }
            // 玩家控制模式：不修正，键盘输入按照玩家视角
            return;
        }

        // 非飞行模式的原逻辑
        float mF = player.input.movementForward;
        float mS = player.input.movementSideways;
        float delta = (player.getYaw() - fixYaw) * ((float) Math.PI / 180);
        float cos = MathHelper.cos(delta);
        float sin = MathHelper.sin(delta);
        player.input.movementSideways = Math.round(mS * cos - mF * sin);
        player.input.movementForward = Math.round(mF * cos + mS * sin);
    }

    // ── 平滑步进算法 ──
    public float[] injectStep(Vec3d vec, float steps) {
        var player = mc().player;
        if (player == null) return new float[]{0, 0};
        float currentYaw = serverSide ? getLastYaw() : this.rotationYaw;
        float currentPitch = serverSide ? getLastPitch() : this.rotationPitch;
        double dx = vec.x - player.getX(), dz = vec.z - player.getZ();
        float targetYaw = MathHelper.wrapDegrees((float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0f);
        double diffY = vec.y - (player.getPos().y + player.getEyeHeight(player.getPose()));
        float targetPitch = (float) (-Math.toDegrees(Math.atan2(diffY, Math.sqrt(dx * dx + dz * dz))));
        // ★ 修复：使用 wrapDegrees 正确归一化角度差
        float yawDelta = MathHelper.wrapDegrees(targetYaw - currentYaw);
        float pitchDelta = targetPitch - currentPitch;
        if (random) {
            float a = (float) Math.toRadians(27 * (player.age % 30));
            yawDelta += Math.sin(a) * 3.0f + MathUtil.random(-1.0f, 1.0f);
            pitchDelta += MathUtil.random(-0.6f, 0.6f);
        }
        float yawStep = 180.0f * steps;
        float cy = MathHelper.clamp(Math.abs(yawDelta), -yawStep, yawStep);
        float cp = MathHelper.clamp(pitchDelta, -45.0f, 45.0f);
        float ny = currentYaw + (yawDelta > 0 ? cy : -cy);
        float np = MathHelper.clamp(currentPitch + cp, -90.0f, 90.0f);
        return new float[]{ny, np};
    }

    public float[] injectStep(float[] angle, float steps) {
        var player = mc().player;
        if (player == null) return new float[]{0, 0};
        float currentYaw = serverSide ? getLastYaw() : this.rotationYaw;
        float currentPitch = serverSide ? getLastPitch() : this.rotationPitch;
        // ★ 修复：使用 wrapDegrees 正确归一化角度差
        float yawDelta = MathHelper.wrapDegrees(angle[0] - currentYaw);
        float pitchDelta = angle[1] - currentPitch;
        if (random) {
            float a = (float) Math.toRadians(27 * (player.age % 30));
            yawDelta += Math.sin(a) * 3.0f + MathUtil.random(-1.0f, 1.0f);
            pitchDelta += MathUtil.random(-0.6f, 0.6f);
        }
        float yawStep = 180.0f * steps, pitchStep = 90.0f * steps;
        float cy = MathHelper.clamp(Math.abs(yawDelta), -yawStep, yawStep);
        float cp = MathHelper.clamp(pitchDelta, -pitchStep, pitchStep);
        float ny = currentYaw + (yawDelta > 0 ? cy : -cy);
        float np = MathHelper.clamp(currentPitch + cp, -90.0f, 90.0f);
        return new float[]{ny, np};
    }

    // ── 包发送后更新 ──
    private void onPacketSend(PacketEvent.Sent event) {
        var player = mc().player;
        if (player == null) return;
        Packet<?> pkt = event.getPacket();
        if (pkt instanceof PlayerMoveC2SPacket movePkt && movePkt.changesLook()) {
            setLastYaw(movePkt.getYaw(getLastYaw()));
            setLastPitch(movePkt.getPitch(getLastPitch()));
            setRenderRotation(getLastYaw(), getLastPitch(), clientSync);
            // ★ 同步更新 rotationYaw/Pitch 为服务器端记录的角度
            this.rotationYaw = getLastYaw();
            this.rotationPitch = getLastPitch();
        }
    }

    private void onUpdateWalkingPost(TickEvent event) {
        if (event.isPost()) {
            setRenderRotation(getLastYaw(), getLastPitch(), false);
        }
    }

    // ── 渲染旋转 ──
    public void setRenderRotation(float yaw, float pitch, boolean force) {
        var player = mc().player;
        if (player == null) return;
        if (player.age == this.ticksExisted && !force) return;
        this.ticksExisted = player.age;
        prevRenderPitch = renderPitch;
        prevRenderYawOffset = renderYawOffset;
        renderYawOffset = getRenderYawOffset(yaw, prevRenderYawOffset);
        prevRotationYawHead = rotationYawHead;
        rotationYawHead = yaw;
        renderPitch = pitch;
    }

    private float getRenderYawOffset(float yaw, float offsetIn) {
        var player = mc().player;
        if (player == null) return offsetIn;
        float result = offsetIn;
        double xDif = player.getX() - player.prevX;
        double zDif = player.getZ() - player.prevZ;
        if (xDif * xDif + zDif * zDif > 0.0025) {
            float offset = (float) (MathHelper.atan2(zDif, xDif) * 57.295776f - 90.0f);
            float wrap = Math.abs(MathHelper.wrapDegrees(yaw) - offset);
            result = (95.0f < wrap && wrap < 265.0f) ? offset - 180.0f : offset;
        }
        if (player.handSwingProgress > 0.0f) result = yaw;
        float deltaWrap = MathHelper.wrapDegrees(result - offsetIn);
        result = offsetIn + deltaWrap * 0.3f;
        float offset = MathHelper.wrapDegrees(yaw - result);
        if (offset < -75.0f) offset = -75.0f;
        else if (offset >= 75.0f) offset = 75.0f;
        result = yaw - offset;
        if (offset * offset > 2500.0f) result += offset * 0.2f;
        return result;
    }

    // ── 静态工具 ──
    public static float[] getRotation(Vec3d eyesPos, Vec3d vec) {
        double dx = vec.x - eyesPos.x, dy = vec.y - eyesPos.y, dz = vec.z - eyesPos.z;
        double distXZ = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0f;
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, distXZ)));
        return new float[]{MathHelper.wrapDegrees(yaw), MathHelper.wrapDegrees(pitch)};
    }

    public static float[] getRotation(Vec3d vec) {
        var player = mc().player;
        if (player == null) return new float[]{0, 0};
        return getRotation(player.getEyePos(), vec);
    }

    public static float getRenderPitch() { return renderPitch; }
    public static float getRotationYawHead() { return rotationYawHead; }
    public static float getRenderYawOffset() { return renderYawOffset; }
    public static float getPrevRenderPitch() { return prevRenderPitch; }
    public static float getPrevRotationYawHead() { return prevRotationYawHead; }
    public static float getPrevRenderYawOffset() { return prevRenderYawOffset; }

    public float getLastYaw() { return this.lastYaw; }
    public void setLastYaw(float val) {
        this.lastYaw = val;
        if (forceSync && playerNullTimer.passedS(0.15)) {
            var player = mc().player;
            if (player != null) ((IClientPlayerEntity) player).setLastYaw(val);
        }
    }

    public float getLastPitch() { return this.lastPitch; }
    public void setLastPitch(float val) {
        this.lastPitch = val;
        if (forceSync && playerNullTimer.passedS(0.15)) {
            var player = mc().player;
            if (player != null) ((IClientPlayerEntity) player).setLastPitch(val);
        }
    }

    private static MinecraftClient mc() { return MinecraftClient.getInstance(); }
    private static boolean isBaritoneActive() { return false; }
}
