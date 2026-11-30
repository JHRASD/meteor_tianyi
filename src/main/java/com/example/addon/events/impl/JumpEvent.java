package com.example.addon.events.impl;

import com.example.addon.events.Event;

public class JumpEvent extends Event {
    private static final JumpEvent INSTANCE = new JumpEvent();

    private JumpEvent() {}

    public static JumpEvent get(Stage stage) {
        INSTANCE.stage = stage;
        return INSTANCE;
    }
}
