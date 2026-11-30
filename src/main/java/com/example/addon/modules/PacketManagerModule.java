package com.example.addon.modules;

import com.example.addon.Manager.PacketManager;
import com.example.addon.TianyiAddon;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.meteorclient.events.world.TickEvent;

public class PacketManagerModule extends Module {
    public static PacketManagerModule INSTANCE;

    private final PacketManager mgr = PacketManager.INSTANCE;

    // ====== 设置组 ======
    private final SettingGroup sgInfo = settings.createGroup("信息收集");
    private final SettingGroup sgLogin = settings.createGroup("登录阶段");
    private final SettingGroup sgConfig = settings.createGroup("配置阶段");
    private final SettingGroup sgGame = settings.createGroup("游戏阶段");
    private final SettingGroup sgStatus = settings.createGroup("状态数据");
    private final SettingGroup sgFakeLogout = settings.createGroup("假退出");

    // ====== 阶段开关 ======
    private final Setting<Boolean> enableLogin = sgLogin.add(new BoolSetting.Builder()
        .name("启用登录阶段").defaultValue(true).build());
    private final Setting<Boolean> enableConfig = sgConfig.add(new BoolSetting.Builder()
        .name("启用配置阶段").defaultValue(true).build());
    private final Setting<Boolean> enableGame = sgGame.add(new BoolSetting.Builder()
        .name("启用游戏阶段").defaultValue(true).build());
    private final Setting<Boolean> enableStatus = sgStatus.add(new BoolSetting.Builder()
        .name("启用状态伪装").defaultValue(true).build());

    // ====== 登录阶段 ======
    private final Setting<Boolean> spoofBrand = sgLogin.add(new BoolSetting.Builder()
        .name("伪装品牌").defaultValue(true).build());
    private final Setting<String> fakeBrand = sgLogin.add(new StringSetting.Builder()
        .name("伪装品牌名").defaultValue("vanilla").visible(spoofBrand::get).build());
    private final Setting<Boolean> hideModList = sgLogin.add(new BoolSetting.Builder()
        .name("隐藏模组列表").defaultValue(true).build());

    // ====== 配置阶段 ======
    private final Setting<Boolean> spoofSettings = sgConfig.add(new BoolSetting.Builder()
        .name("伪装客户端设置").defaultValue(true).build());
    private final Setting<String> fakeLanguage = sgConfig.add(new StringSetting.Builder()
        .name("伪装语言").defaultValue("en_US").visible(spoofSettings::get).build());
    private final Setting<Integer> fakeViewDistance = sgConfig.add(new IntSetting.Builder()
        .name("伪装渲染距离").defaultValue(8).min(2).max(32).visible(spoofSettings::get).build());

    // ====== 游戏阶段 ======
    private final Setting<Boolean> delayKeepAlive = sgGame.add(new BoolSetting.Builder()
        .name("延迟心跳").defaultValue(false).build());
    private final Setting<Integer> keepAliveDelay = sgGame.add(new IntSetting.Builder()
        .name("心跳延迟(ms)").defaultValue(100).min(0).max(500).visible(delayKeepAlive::get).build());
    private final Setting<Boolean> forceDeclineRP = sgGame.add(new BoolSetting.Builder()
        .name("强制拒绝资源包").defaultValue(false).build());
    private final Setting<Boolean> forceAcceptRP = sgGame.add(new BoolSetting.Builder()
        .name("强制接受资源包").defaultValue(false).build());
    private final Setting<Boolean> hideSwing = sgGame.add(new BoolSetting.Builder()
        .name("隐藏挥手").defaultValue(false).build());

    // ====== 状态伪装 ======
    private final Setting<Boolean> spoofSlot = sgStatus.add(new BoolSetting.Builder()
        .name("伪装槽位").defaultValue(false).build());
    private final Setting<Integer> forceSlot = sgStatus.add(new IntSetting.Builder()
        .name("伪装选中槽位").defaultValue(0).min(0).max(8).visible(spoofSlot::get).build());

    // ====== 假退出 ======
    private final Setting<Boolean> fakeLogout = sgFakeLogout.add(new BoolSetting.Builder()
        .name("假退出").defaultValue(false).build());
    private final Setting<Integer> keepAliveInterval = sgFakeLogout.add(new IntSetting.Builder()
        .name("心跳间隔(秒)").defaultValue(3).min(1).max(10).visible(fakeLogout::get).build());

    // ====== 信息显示 ======
    private final Setting<Boolean> showHUD = sgInfo.add(new BoolSetting.Builder()
        .name("HUD显示").defaultValue(true).build());
    private final Setting<Boolean> saveToFile = sgInfo.add(new BoolSetting.Builder()
        .name("保存到文件").defaultValue(true).build());
    private final Setting<Boolean> notifyPlugins = sgInfo.add(new BoolSetting.Builder()
        .name("检测到插件时通知").defaultValue(false).build());
    private final Setting<Boolean> notifyAC = sgInfo.add(new BoolSetting.Builder()
        .name("检测到反作弊时通知").defaultValue(true).build());

    private String lastAC = "";

    public PacketManagerModule() {
        super(TianyiAddon.CATEGORY, "包管理器", "修改数据包 + 收集服务器信息");
        INSTANCE = this;
    }

    @Override
    public void onActivate() {
        syncAllSettings();
        mgr.setEnabled(true);
        lastAC = mgr.antiCheat;
    }

    @Override
    public void onDeactivate() {
        mgr.setEnabled(false);
        mgr.stopFakeLogout();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (!isActive()) return;

        // 同步假退出状态
        if (fakeLogout.get() && !mgr.fakeLogout) {
            mgr.startFakeLogout();
        } else if (!fakeLogout.get() && mgr.fakeLogout) {
            mgr.stopFakeLogout();
        }

        // 同步其他设置
        syncAllSettings();

        // 检测到反作弊通知
        if (notifyAC.get() && !mgr.antiCheat.isEmpty() && !mgr.antiCheat.equals("未检测到") && !mgr.antiCheat.equals(lastAC)) {
            ChatUtils.sendMsg(net.minecraft.text.Text.literal("§c[包管理器] §f检测到反作弊: §e" + mgr.antiCheat));
            lastAC = mgr.antiCheat;
        }
    }

    private void syncAllSettings() {
        mgr.modifyLogin = enableLogin.get();
        mgr.modifyConfig = enableConfig.get();
        mgr.modifyGame = enableGame.get();
        mgr.modifyStatus = enableStatus.get();

        mgr.spoofBrand = spoofBrand.get();
        mgr.fakeBrand = fakeBrand.get();
        mgr.hideModList = hideModList.get();

        mgr.spoofSettings = spoofSettings.get();
        mgr.fakeLanguage = fakeLanguage.get();
        mgr.fakeViewDistance = fakeViewDistance.get();

        mgr.delayKeepAlive = delayKeepAlive.get();
        mgr.keepAliveDelayMs = keepAliveDelay.get();
        mgr.forceDeclineResourcePack = forceDeclineRP.get();
        mgr.forceAcceptResourcePack = forceAcceptRP.get();
        mgr.hideSwing = hideSwing.get();

        mgr.spoofSlotSwitch = spoofSlot.get();
        mgr.forceSlot = forceSlot.get();
    }

    @Override
    public String getInfoString() {
        if (!isActive()) return null;
        StringBuilder sb = new StringBuilder();
        if (mgr.fakeLogout) sb.append("§c假退出 ");
        else {
            sb.append("§a运行中 ");
            if (mgr.spoofBrand) sb.append("B");
            if (mgr.hideModList) sb.append("M");
            if (mgr.spoofSettings) sb.append("S");
        }
        if (!mgr.antiCheat.isEmpty() && !mgr.antiCheat.equals("未检测到")) {
            sb.append(" §e").append(mgr.antiCheat);
        }
        return sb.toString().trim();
    }
}
