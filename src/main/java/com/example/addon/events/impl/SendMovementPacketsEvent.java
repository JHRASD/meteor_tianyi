package com.example.addon.events.impl;

public class SendMovementPacketsEvent {
    public static final SendMovementPacketsEvent INSTANCE = new SendMovementPacketsEvent();
    private float yaw;
    private float pitch;

    private SendMovementPacketsEvent() {}

    public static SendMovementPacketsEvent get(float yaw, float pitch) {
        INSTANCE.yaw = yaw;
        INSTANCE.pitch = pitch;
        return INSTANCE;
    }

    public float getYaw() { return yaw; }
    public void setYaw(float yaw) { this.yaw = yaw; }
    public float getPitch() { return pitch; }
    public void setPitch(float pitch) { this.pitch = pitch; }
}
