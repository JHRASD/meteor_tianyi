package com.example.addon.mixins;

import com.example.addon.Manager.RotationManager;   // 我们即将移植的 RotationManager
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class MixinLivingEntityRenderer<T extends LivingEntity, M extends EntityModel<T>> {

    @Unique private LivingEntity lastEntity;
    @Unique private float originalYaw, originalHeadYaw, originalBodyYaw, originalPitch;
    @Unique private float originalPrevYaw, originalPrevHeadYaw, originalPrevBodyYaw, originalPrevPitch;

    @Inject(method = "render*", at = @At("HEAD"))
    private void onRenderPre(T livingEntity, float f, float g, MatrixStack matrixStack,
                             VertexConsumerProvider vertexConsumerProvider, int i, CallbackInfo ci) {
        // 暂时去掉 ClientSetting.INSTANCE.rotations 的判断，或者用一个简单的 boolean 代替
        if (MinecraftClient.getInstance().player != null
            && livingEntity == MinecraftClient.getInstance().player
            /* && YourSettings.rotations */) {

            originalYaw = livingEntity.getYaw();
            originalHeadYaw = livingEntity.headYaw;
            originalBodyYaw = livingEntity.bodyYaw;
            originalPitch = livingEntity.getPitch();
            originalPrevYaw = livingEntity.prevYaw;
            originalPrevHeadYaw = livingEntity.prevHeadYaw;
            originalPrevBodyYaw = livingEntity.prevBodyYaw;
            originalPrevPitch = livingEntity.prevPitch;

            livingEntity.setYaw(RotationManager.getRenderYawOffset());
            livingEntity.headYaw = RotationManager.getRotationYawHead();
            livingEntity.bodyYaw = RotationManager.getRenderYawOffset();
            livingEntity.setPitch(RotationManager.getRenderPitch());
            livingEntity.prevYaw = RotationManager.getPrevRenderYawOffset();
            livingEntity.prevHeadYaw = RotationManager.getPrevRotationYawHead();
            livingEntity.prevBodyYaw = RotationManager.getPrevRenderYawOffset();
            livingEntity.prevPitch = RotationManager.getPrevRenderPitch();
        }
        lastEntity = livingEntity;
    }

    @Inject(method = "render*", at = @At("TAIL"))
    private void onRenderPost(T livingEntity, float f, float g, MatrixStack matrixStack,
                              VertexConsumerProvider vertexConsumerProvider, int i, CallbackInfo ci) {
        if (MinecraftClient.getInstance().player != null
            && livingEntity == MinecraftClient.getInstance().player
            /* && YourSettings.rotations */) {
            livingEntity.setYaw(originalYaw);
            livingEntity.headYaw = originalHeadYaw;
            livingEntity.bodyYaw = originalBodyYaw;
            livingEntity.setPitch(originalPitch);
            livingEntity.prevYaw = originalPrevYaw;
            livingEntity.prevHeadYaw = originalPrevHeadYaw;
            livingEntity.prevBodyYaw = originalPrevBodyYaw;
            livingEntity.prevPitch = originalPrevPitch;
        }
    }

    // NoRender 相关暂时去掉，避免依赖其他模块，后续可加回
}
