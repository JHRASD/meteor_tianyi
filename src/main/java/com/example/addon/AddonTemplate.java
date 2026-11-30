package com.example.addon;

import com.example.addon.commands.CommandExample;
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

public class AddonTemplate extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category CATEGORY = new Category("tianyi");
    public static final HudGroup HUD_GROUP = new HudGroup("tianyi");

    @Override
    public void onInitialize() {
        LOG.info("Initializing Meteor Addon Template");

        // Modules

        Modules.get().add(new AntiPistonCrystalTriggerV2());//反活塞水晶
        Modules.get().add(new AntiTopCrystalBreakV3());//反头顶水晶
        Modules.get().add(new AutoSurroundPlusV2());//围脚
        Modules.get().add(new EnemyBlockChecker());//卡入渲染
        Modules.get().add(new FootBreaker());//自动挖掘
        Modules.get().add(new ChestplateEfly());//穿甲飞行
        Modules.get().add(new InstantRebreakPlus());//秒挖
        Modules.get().add(new NoCollision());//无碰撞 移植
        //Modules.get().add(new SurroundPlus());//更好的包围 移植
        Modules.get().add(new AntiAnchorRebreak());//秒挖反锚
        Modules.get().add(new ElytraNoFallSafe());//飞行包暂时干扰摔落伤害
        Modules.get().add(new SmartCritBypass());//卡暴击
        Modules.get().add(new ElytraDurabilityFreeze());//无限鞘翅耐久
        Modules.get().add(new SafeHoverModule());//悬浮
        Modules.get().add(new  ElytraController());//鞘翅控制
        Modules.get().add(new KillAuraPlus());
        Modules.get().add(new WeaponSwapAttack());//秒切
        Modules.get().add(new footSurround());
        Modules.get().add(new AnchorAuraPlus());
        Modules.get().add(new SmartCriticals());
        Modules.get().add(new PacketMineModule());//发包挖掘
        Modules.get().add(new CrystalAuraPlus());
        Modules.get().add(new BoatFly());//船控制
        Modules.get().add(new GhostBlockUtil());//幽灵方块
        Modules.get().add(new ElytraPhase());//鞘翅穿墙
        Modules.get().add(new Criticals());//暴击
        Modules.get().add(new AutoPot());//自动药水
        Modules.get().add(new AutoWasp());//鞘翅锁人
        Modules.get().add(new EnderPearlAim());//珍珠锁人
        Modules.get().add(new PearlPhase());//珍珠卡墙


   // Commands
        Commands.add(new CommandExample());

        // HUD
        Hud.get().register(HudExample.INFO);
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
