package com.example.addon.mixins.Accessor;

import net.minecraft.entity.projectile.FireworkRocketEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(FireworkRocketEntity.class)
public interface IFireworkRocketEntityAccessor {
    @Accessor("life")
    void setLife(int life);

    @Accessor("life")
    int getLife();

    @Accessor("lifeTime")
    int getLifeTime();
}
