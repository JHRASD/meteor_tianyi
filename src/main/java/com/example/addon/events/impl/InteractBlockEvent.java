package com.example.addon.events.impl;
import com.example.addon.events.Event;
import net.minecraft.util.Hand;

public class InteractBlockEvent extends Event {
    private static final InteractBlockEvent INSTANCE = new InteractBlockEvent();

    public enum Stage { Pre, Post }

    private Stage stage;
    public Hand hand;
    private boolean cancelled;

    private InteractBlockEvent() {
        this.stage = Stage.Pre;
    }

    public static InteractBlockEvent getPre(Hand hand) {
        INSTANCE.stage = Stage.Pre;
        INSTANCE.hand = hand;
        INSTANCE.cancelled = false;
        return INSTANCE;
    }

    public static InteractBlockEvent getPost(Hand hand) {
        INSTANCE.stage = Stage.Post;
        INSTANCE.hand = hand;
        return INSTANCE;
    }

    public boolean isPre() { return stage == Stage.Pre; }
    public boolean isPost() { return stage == Stage.Post; }

    public void cancel() { this.cancelled = true; }
    public boolean isCancelled() { return this.cancelled; }
}
