package com.example.addon.utils.player;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.util.math.Vec3d;

public class MovementUtil {
    private static final MinecraftClient mc = MinecraftClient.getInstance();

    public static boolean isMoving() {
        return mc.player != null && (mc.player.input.movementForward != 0.0 || mc.player.input.movementSideways != 0.0);
    }

    public static boolean isJumping() {
        return mc.player != null && mc.player.input.jumping;
    }

    public static double getDistance2D() {
        if (mc.player == null) return 0;
        double xDist = mc.player.getX() - mc.player.prevX;
        double zDist = mc.player.getZ() - mc.player.prevZ;
        return Math.sqrt(xDist * xDist + zDist * zDist);
    }

    public static double getJumpSpeed() {
        if (mc.player == null) return 0.0;
        double defaultSpeed = 0.0;
        if (mc.player.hasStatusEffect(StatusEffects.JUMP_BOOST)) {
            int amplifier = mc.player.getStatusEffect(StatusEffects.JUMP_BOOST).getAmplifier();
            defaultSpeed += (amplifier + 1) * 0.1;
        }
        return defaultSpeed;
    }

    public static float getMoveForward() {
        return mc.player != null ? mc.player.input.movementForward : 0;
    }

    public static float getMoveStrafe() {
        return mc.player != null ? mc.player.input.movementSideways : 0;
    }

    private static final double DIAGONAL = 1 / Math.sqrt(2);

    /**
     * 根据输入方向计算水平速度向量（基于期望的每秒移动距离）
     */
    public static Vec3d getHorizontalVelocity(double bps) {
        if (mc.player == null) return Vec3d.ZERO;

        float yaw = mc.player.getYaw();
        Vec3d forward = Vec3d.fromPolar(0, yaw);
        Vec3d right = Vec3d.fromPolar(0, yaw + 90);

        double velX = 0;
        double velZ = 0;

        boolean pressingForward = mc.player.input.pressingForward;
        boolean pressingBack = mc.player.input.pressingBack;
        boolean pressingRight = mc.player.input.pressingRight;
        boolean pressingLeft = mc.player.input.pressingLeft;

        if (pressingForward) {
            velX += forward.x / 20 * bps;
            velZ += forward.z / 20 * bps;
        }
        if (pressingBack) {
            velX -= forward.x / 20 * bps;
            velZ -= forward.z / 20 * bps;
        }
        if (pressingRight) {
            velX += right.x / 20 * bps;
            velZ += right.z / 20 * bps;
        }
        if (pressingLeft) {
            velX -= right.x / 20 * bps;
            velZ -= right.z / 20 * bps;
        }

        boolean a = pressingForward || pressingBack;
        boolean b = pressingRight || pressingLeft;
        if (a && b) {
            velX *= DIAGONAL;
            velZ *= DIAGONAL;
        }

        return new Vec3d(velX, 0, velZ);
    }

    /**
     * 根据按键状态计算移动速度分量（返回 {x, z}）
     */
    public static double[] directionSpeedKey(double speed) {
        if (mc.player == null) return new double[]{0, 0};

        float forward = (mc.options.forwardKey.isPressed() ? 1 : 0) + (mc.options.backKey.isPressed() ? -1 : 0);
        float side = (mc.options.leftKey.isPressed() ? 1 : 0) + (mc.options.rightKey.isPressed() ? -1 : 0);
        float yaw = mc.player.prevYaw + (mc.player.getYaw() - mc.player.prevYaw) * mc.getRenderTickCounter().getTickDelta(true);

        if (forward != 0.0f) {
            if (side > 0.0f) {
                yaw += ((forward > 0.0f) ? -45 : 45);
            } else if (side < 0.0f) {
                yaw += ((forward > 0.0f) ? 45 : -45);
            }
            side = 0.0f;
            if (forward > 0.0f) {
                forward = 1.0f;
            } else if (forward < 0.0f) {
                forward = -1.0f;
            }
        }

        double sin = Math.sin(Math.toRadians(yaw + 90.0f));
        double cos = Math.cos(Math.toRadians(yaw + 90.0f));
        double posX = forward * speed * cos + side * speed * sin;
        double posZ = forward * speed * sin - side * speed * cos;
        return new double[]{posX, posZ};
    }

    /**
     * 根据玩家输入对象计算移动速度分量（返回 {x, z}）
     */
    public static double[] directionSpeed(double speed) {
        if (mc.player == null) return new double[]{0, 0};

        float forward = mc.player.input.movementForward;
        float side = mc.player.input.movementSideways;
        float yaw = mc.player.prevYaw + (mc.player.getYaw() - mc.player.prevYaw) * mc.getRenderTickCounter().getTickDelta(true);

        if (forward != 0.0f) {
            if (side > 0.0f) {
                yaw += ((forward > 0.0f) ? -45 : 45);
            } else if (side < 0.0f) {
                yaw += ((forward > 0.0f) ? 45 : -45);
            }
            side = 0.0f;
            if (forward > 0.0f) {
                forward = 1.0f;
            } else if (forward < 0.0f) {
                forward = -1.0f;
            }
        }

        double sin = Math.sin(Math.toRadians(yaw + 90.0f));
        double cos = Math.cos(Math.toRadians(yaw + 90.0f));
        double posX = forward * speed * cos + side * speed * sin;
        double posZ = forward * speed * sin - side * speed * cos;
        return new double[]{posX, posZ};
    }

    public static double getMotionX() {
        return mc.player != null ? mc.player.getVelocity().x : 0;
    }

    public static double getMotionY() {
        return mc.player != null ? mc.player.getVelocity().y : 0;
    }

    public static double getMotionZ() {
        return mc.player != null ? mc.player.getVelocity().z : 0;
    }

    public static void setMotionX(double x) {
        if (mc.player != null) {
            Vec3d v = mc.player.getVelocity();
            mc.player.setVelocity(x, v.y, v.z);
        }
    }

    public static void setMotionY(double y) {
        if (mc.player != null) {
            Vec3d v = mc.player.getVelocity();
            mc.player.setVelocity(v.x, y, v.z);
        }
    }

    public static void setMotionZ(double z) {
        if (mc.player != null) {
            Vec3d v = mc.player.getVelocity();
            mc.player.setVelocity(v.x, v.y, z);
        }
    }

    public static double getSpeed(boolean slowness) {
        return getSpeed(slowness, 0.2873);
    }

    public static double getSpeed(boolean slowness, double defaultSpeed) {
        if (mc.player == null) return defaultSpeed;

        if (mc.player.hasStatusEffect(StatusEffects.SPEED)) {
            int amplifier = mc.player.getStatusEffect(StatusEffects.SPEED).getAmplifier();
            defaultSpeed *= 1.0 + 0.2 * (amplifier + 1);
        }

        if (slowness && mc.player.hasStatusEffect(StatusEffects.SLOWNESS)) {
            int amplifier = mc.player.getStatusEffect(StatusEffects.SLOWNESS).getAmplifier();
            defaultSpeed /= 1.0 + 0.2 * (amplifier + 1);
        }

        if (mc.player.isSneaking()) defaultSpeed /= 5;
        return defaultSpeed;
    }
}
