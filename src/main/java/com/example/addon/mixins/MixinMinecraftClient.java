package com.example.addon.mixins;

import com.example.addon.Manager.PacketManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.network.ClientConnection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public class MixinMinecraftClient {

    @Inject(method = "disconnect()V", at = @At("HEAD"), cancellable = true)
    private void onDisconnect(CallbackInfo ci) {
        if (PacketManager.INSTANCE.fakeLogout) {
            ci.cancel();
            MinecraftClient.getInstance().setScreen(new MultiplayerScreen(new TitleScreen()));
        }
    }

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screen/Screen;)V", at = @At("HEAD"), cancellable = true)
    private void onDisconnectScreen(Screen screen, CallbackInfo ci) {
        if (PacketManager.INSTANCE.fakeLogout) {
            ci.cancel();
            MinecraftClient.getInstance().setScreen(new MultiplayerScreen(new TitleScreen()));
        }
    }
}
