package com.example.addon.events.impl;

import net.minecraft.util.Hand;

public class InteractItemEvent {
    private static final InteractItemEvent INSTANCE = new InteractItemEvent();

    public enum Stage { Pre, Post }

    private Stage stage;
    public Hand hand;
    private boolean cancelled;

    private InteractItemEvent() {
        this.stage = Stage.Pre;
    }

    public static InteractItemEvent getPre(Hand hand) {
        INSTANCE.stage = Stage.Pre;
        INSTANCE.hand = hand;
        INSTANCE.cancelled = false;
        return INSTANCE;
    }

    public static InteractItemEvent getPost(Hand hand) {
        INSTANCE.stage = Stage.Post;
        INSTANCE.hand = hand;
        return INSTANCE;
    }

    public boolean isPre() { return stage == Stage.Pre; }
    public boolean isPost() { return stage == Stage.Post; }

    public void cancel() { this.cancelled = true; }
    public boolean isCancelled() { return this.cancelled; }
}
