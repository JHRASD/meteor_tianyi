package com.example.addon.events.impl;

import com.example.addon.events.Event;
import net.minecraft.entity.player.PlayerEntity;

public class TravelEvent extends Event {
    private static final TravelEvent INSTANCE = new TravelEvent();
    private PlayerEntity entity;

    private TravelEvent() {}

    public static TravelEvent get(Stage stage, PlayerEntity entity) {
        INSTANCE.entity = entity;
        INSTANCE.stage = stage;
        INSTANCE.setCancelled(false);
        return INSTANCE;
    }

    public PlayerEntity getEntity() {
        return this.entity;
    }
}
