package com.example.addon;

import com.example.addon.Manager.RotationManager;
import com.example.addon.commands.CommandExample;
import com.example.addon.hud.EnemyInfoHud;
import com.example.addon.hud.HudExample;
import com.example.addon.modules.*;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.commands.Commands;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudGroup;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class TianyiAddon extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category CATEGORY = new Category("TianYi");
    public static final HudGroup HUD_GROUP = new HudGroup("TianYi");

    @Override
    public void onInitialize() {
        LOG.info("Initializing TianYi Addon");

        // 强制初始化旋转系统
        RotationManager.INSTANCE.hashCode();

        // Modules
        Modules.get().add(new RotationConfig());
        Modules.get().add(new KillAura());
        Modules.get().add(new MaceSpoof());
        Modules.get().add(new Surround());
        Modules.get().add(new AutoAnchor());
        Modules.get().add(new Criticals());
        Modules.get().add(new Velocity());
        Modules.get().add(new Hover());
        Modules.get().add(new FakePlayer());
        Modules.get().add(new Render());
        Modules.get().add(new AutoMend());
        Modules.get().add(new AutoPotion());
        Modules.get().add(new PacketMine());
        Modules.get().add(new AutoWeb());
        Modules.get().add(new AutoCrystal());
        Modules.get().add(new AutoAntiSurround());
        Modules.get().add(new AutoCevBreaker());
        Modules.get().add(new PistonCrystal());
        Modules.get().add(new ElytraQuickSwap());
        Modules.get().add(new PearlClip());
        Modules.get().add(new ElytraArmorSwap());
        Modules.get().add(new PacketManagerModule());

        // Commands
        Commands.add(new CommandExample());

        // HUD
        Hud.get().register(HudExample.INFO);
        Hud.get().register(EnemyInfoHud.INFO);
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(CATEGORY);
    }

    @Override
    public String getPackage() {
        return "com.example.addon";
    }

    @Override
    public GithubRepo getRepo() {
        return new GithubRepo("MeteorDevelopment", "meteor-addon-template");
    }
}
