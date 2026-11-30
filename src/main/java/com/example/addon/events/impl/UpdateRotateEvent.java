package com.example.addon.events.impl;

public class UpdateRotateEvent {
    private static final UpdateRotateEvent INSTANCE = new UpdateRotateEvent();
    private float yaw;
    private float pitch;
    private boolean modified;

    private UpdateRotateEvent() {}

    public static UpdateRotateEvent get(float yaw, float pitch) {
        INSTANCE.yaw = yaw;
        INSTANCE.pitch = pitch;
        INSTANCE.modified = false;
        return INSTANCE;
    }

    public float getYaw() { return yaw; }
    public void setYaw(float yaw) {
        this.modified = true;
        this.yaw = yaw;
    }

    public float getPitch() { return pitch; }
    public void setPitch(float pitch) {
        this.modified = true;
        this.pitch = pitch;
    }

    public boolean isModified() { return modified; }

    public void setRotation(float yaw, float pitch) {
        setYaw(yaw);
        setPitch(pitch);
    }
}
