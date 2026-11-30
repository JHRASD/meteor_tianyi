package com.example.addon.events.impl;

/**
 * 在每 tick 的 tickMovement() 头部由 Mixin 抛出。
 * 单例，不需要携带数据，只作为一个信号。
 */
public class TickMovementEvent {
    public static final TickMovementEvent INSTANCE = new TickMovementEvent();
}
