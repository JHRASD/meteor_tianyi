package com.example.addon.events.impl;

public class DoAttackEvent {
    public static final DoAttackEvent INSTANCE = new DoAttackEvent();

    public enum Stage { Pre, Post }

    private Stage stage;
    private boolean cancelled;

    private DoAttackEvent() {
        this.stage = Stage.Pre;
    }

    public static DoAttackEvent getPre() {
        INSTANCE.stage = Stage.Pre;
        INSTANCE.cancelled = false;
        return INSTANCE;
    }

    public static DoAttackEvent getPost() {
        INSTANCE.stage = Stage.Post;
        return INSTANCE;
    }

    public boolean isPre() { return stage == Stage.Pre; }
    public boolean isPost() { return stage == Stage.Post; }

    public void cancel() { this.cancelled = true; }
    public boolean isCancelled() { return this.cancelled; }
}
