package com.example.addon.utils.world;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public class InteractUtil {

    /**
     * 从 (x, y, z) 以 yaw/pitch 发射射线，
     * 优先返回命中的实体（如果在更近的距离且是 LivingEntity），
     * 否则返回命中的方块。
     */
    public static HitResult getRtxTarget(float yaw, float pitch, double x, double y, double z) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) return null;

        // 先射方块
        HitResult result = rayTrace(5.0, yaw, pitch, x, y, z);
        Vec3d start = new Vec3d(x, y, z);
        double distancePow2 = 25.0; // 5^2
        if (result != null) {
            distancePow2 = result.getPos().squaredDistanceTo(start);
        }

        // 再射实体
        Vec3d lookVec = getRotationVector(pitch, yaw);
        Vec3d end = start.add(lookVec.x * 5.0, lookVec.y * 5.0, lookVec.z * 5.0);
        Box box = new Box(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3)
            .stretch(lookVec.multiply(5.0))
            .expand(1.0, 1.0, 1.0);

        EntityHitResult entityHit = ProjectileUtil.raycast(
            mc.player, start, end, box,
            entity -> !entity.isSpectator() && entity.canHit(),
            distancePow2
        );

        if (entityHit != null) {
            Entity entity = entityHit.getEntity();
            Vec3d hitPos = entityHit.getPos();
            double dist = start.squaredDistanceTo(hitPos);
            if ((dist < distancePow2 || result == null) && entity instanceof LivingEntity) {
                return entityHit;
            }
        }
        return result;
    }

    public static HitResult rayTrace(double dst, float yaw, float pitch, double x, double y, double z) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return null;
        Vec3d start = new Vec3d(x, y, z);
        Vec3d dir = getRotationVector(pitch, yaw);
        Vec3d end = start.add(dir.x * dst, dir.y * dst, dir.z * dst);
        return mc.world.raycast(new RaycastContext(start, end,
            RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, mc.player));
    }

    private static Vec3d getRotationVector(float yaw, float pitch) {
        float yawRad = yaw * (float) Math.PI / 180;
        float pitchRad = pitch * (float) Math.PI / 180;
        return new Vec3d(
            MathHelper.sin(-pitchRad) * MathHelper.cos(yawRad),
            -MathHelper.sin(yawRad),
            MathHelper.cos(-pitchRad) * MathHelper.cos(yawRad)
        );
    }
}
