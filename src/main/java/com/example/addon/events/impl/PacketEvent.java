package com.example.addon.events.impl;

import meteordevelopment.meteorclient.events.Cancellable; // Meteor 已经提供 ICancellable，但原版没取消功能，可以不用
import net.minecraft.network.packet.Packet;

public class PacketEvent {
    private final Packet<?> packet;

    public PacketEvent(Packet<?> packet) {
        this.packet = packet;
    }

    public Packet<?> getPacket() {
        return this.packet;
    }

    public static class Receive extends PacketEvent {
        public Receive(Packet<?> packet) {
            super(packet);
        }
    }

    public static class Send extends PacketEvent {
        public Send(Packet<?> packet) {
            super(packet);
        }
    }

    public static class Sent extends PacketEvent {
        public Sent(Packet<?> packet) {
            super(packet);
        }
    }
}
