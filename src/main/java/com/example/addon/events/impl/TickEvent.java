package com.example.addon.events.impl;

import com.example.addon.events.Event;

public class TickEvent extends Event {
    private static final TickEvent PRE  = new TickEvent(Stage.Pre);
    private static final TickEvent POST = new TickEvent(Stage.Post);

    private TickEvent(Stage stage) {
        this.stage = stage;
    }

    public static TickEvent get(Stage stage) {
        return stage == Stage.Pre ? PRE : POST;
    }
}
