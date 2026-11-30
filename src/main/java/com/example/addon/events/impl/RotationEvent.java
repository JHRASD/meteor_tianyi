package com.example.addon.events.impl;

import net.minecraft.util.math.Vec3d;

/**
 * 模块通过 RotationEvent 向 RotationManager 请求旋转。
 * - setTarget(Vec3d, speed, priority)：请求看向某个点
 * - setRotation(yaw, pitch, speed, priority)：请求直接设置角度
 * 优先级越高越优先。
 */
public class RotationEvent {
    private static final RotationEvent INSTANCE = new RotationEvent();

    public float priority;
    private Vec3d target;
    private float yaw;
    private float pitch;
    private boolean rotation;   // true = 直接角度, false = 看向目标点
    private float speed;

    private RotationEvent() {}

    public static RotationEvent get() {
        INSTANCE.priority = 0.0f;
        INSTANCE.target = null;
        INSTANCE.yaw = 0.0f;
        INSTANCE.pitch = 0.0f;
        INSTANCE.rotation = false;
        INSTANCE.speed = 0.0f;
        return INSTANCE;
    }

    // ─── getters ───

    public Vec3d getTarget() {
        return this.target;
    }

    public float getSpeed() {
        return this.speed;
    }

    public boolean getRotation() {
        return this.rotation;
    }

    public float getYaw() {
        return this.yaw;
    }

    public float getPitch() {
        return this.pitch;
    }

    // ─── setters（带优先级判断） ───

    public void setTarget(Vec3d target, float speed, float priority) {
        if (priority >= this.priority) {
            this.rotation = false;
            this.priority = priority;
            this.target = target;
            this.speed = speed;
        }
    }

    public void setRotation(float yaw, float pitch, float speed, float priority) {
        if (priority >= this.priority) {
            this.rotation = true;
            this.priority = priority;
            this.yaw = yaw;
            this.pitch = pitch;
            this.speed = speed;
        }
    }
}
