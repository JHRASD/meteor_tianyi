package com.example.addon.Manager;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.packet.Packet;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class PacketManager {
    public static final PacketManager INSTANCE = new PacketManager();
    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private boolean enabled = false;
    private String currentIP = "";
    private Path serverDir;

    // ====== 阶段开关 ======
    public boolean modifyLogin = true, modifyConfig = true, modifyGame = true, modifyStatus = true;

    // ====== 伪装设置 ======
    public String fakeBrand = "vanilla";
    public boolean spoofBrand = true, hideModList = true;
    public String fakeLanguage = "en_US";
    public int fakeViewDistance = 8;
    public boolean spoofSettings = true;
    public boolean delayKeepAlive = false;
    public int keepAliveDelayMs = 100;
    public boolean forceDeclineResourcePack = false, forceAcceptResourcePack = false;
    public boolean hideSwing = false;
    public boolean spoofSlotSwitch = false;
    public int forceSlot = -1;

    // ====== 假退出 ======
    public boolean fakeLogout = false;
    private Thread keepAliveThread;
    private volatile boolean keepAliveRunning = false;

    // ====== 收集到的信息 ======
    public String serverBrand = "", serverVersion = "", serverMOTD = "", antiCheat = "";
    public int onlinePlayers = 0, maxPlayers = 0;
    public final List<String> players = new ArrayList<>();
    public final Map<String, Integer> pings = new LinkedHashMap<>();
    public final Map<String, String> gamemodes = new LinkedHashMap<>();
    public final Map<String, String> plugins = new LinkedHashMap<>();
    public final List<String> commands = new ArrayList<>();
    public final List<String> chat = new ArrayList<>();
    public final List<String> bans = new ArrayList<>();

    public void setEnabled(boolean b) {
        enabled = b;
        if (b && mc.getCurrentServerEntry() != null) {
            currentIP = mc.getCurrentServerEntry().address.replace(":", "_");
            serverDir = Paths.get(System.getProperty("user.dir"), "TianYi", "servers", currentIP);
            try { Files.createDirectories(serverDir); } catch (IOException ignored) {}
        }
    }

    public boolean isEnabled() { return enabled; }

    // ====== 假退出：不断开连接，只发心跳 ======
    public void startFakeLogout() {
        if (fakeLogout) return;
        fakeLogout = true;
        keepAliveRunning = true;

        keepAliveThread = new Thread(() -> {
            while (keepAliveRunning && mc.getNetworkHandler() != null) {
                try {
                    Thread.sleep(3000);
                    if (mc.getNetworkHandler().getConnection() != null) {
                        Class<?> kaClass = Class.forName("net.minecraft.network.packet.c2s.common.KeepAliveC2SPacket");
                        Object ka = kaClass.getDeclaredConstructor(long.class).newInstance(System.currentTimeMillis());
                        mc.getNetworkHandler().getConnection().send((Packet<?>) ka);
                    }
                } catch (InterruptedException e) {
                    break;
                } catch (Exception ignored) {}
            }
        });
        keepAliveThread.setDaemon(true);
        keepAliveThread.start();
    }

    public void stopFakeLogout() {
        fakeLogout = false;
        keepAliveRunning = false;
        if (keepAliveThread != null) {
            keepAliveThread.interrupt();
            keepAliveThread = null;
        }
    }

    // ====== 发送包拦截 ======
    public boolean onPacketSend(Packet<?> p) {
        String cls = p.getClass().getSimpleName();

        // 假退出时：只发心跳包，拦截其他所有包
        if (fakeLogout) {
            return !cls.contains("KeepAlive");
        }

        if (!enabled) return false;

        // 隐藏模组列表
        if (cls.contains("CustomPayload") && hideModList && modifyLogin) {
            try {
                Field f = findField(p.getClass(), "payload");
                if (f != null) {
                    f.setAccessible(true);
                    Object payload = f.get(p);
                    String channel = payload.toString();
                    if (channel.contains("fabric") || channel.contains("forge") || channel.contains("modlist")) return true;
                }
            } catch (Exception ignored) {}
        }

        // 伪装客户端设置
        if (cls.contains("ClientSettings") && spoofSettings && modifyConfig) {
            setDeclaredField(p, "language", fakeLanguage);
            setDeclaredFieldInt(p, "viewDistance", fakeViewDistance);
        }

        // 心跳延迟
        if (cls.contains("KeepAlive") && delayKeepAlive && modifyGame) {
            try { Thread.sleep(keepAliveDelayMs); } catch (Exception ignored) {}
        }

        // 资源包
        if (cls.contains("ResourcePackStatus") && modifyGame && (forceAcceptResourcePack || forceDeclineResourcePack)) {
            try {
                Field f = findField(p.getClass(), "status");
                if (f != null) {
                    f.setAccessible(true);
                    Object[] constants = f.getType().getEnumConstants();
                    for (Object c : constants) {
                        String name = c.toString();
                        if (forceAcceptResourcePack && name.contains("ACCEPTED")) { f.set(p, c); break; }
                        if (forceDeclineResourcePack && name.contains("DECLINED")) { f.set(p, c); break; }
                    }
                }
            } catch (Exception ignored) {}
        }

        // 隐藏挥手
        if (cls.contains("HandSwing") && hideSwing && modifyGame) return true;

        // 伪装槽位
        if (cls.contains("UpdateSelectedSlot") && spoofSlotSwitch && modifyStatus && forceSlot >= 0) {
            setDeclaredFieldInt(p, "selectedSlot", forceSlot);
        }

        return false;
    }

    // ====== 接收包收集信息 ======
    public void onPacketReceive(Packet<?> p) {
        // 假退出时不处理任何包
        if (fakeLogout) return;

        if (!enabled) return;
        String cls = p.getClass().getSimpleName();

        // MOTD
        if (cls.contains("ServerMetadata")) {
            try {
                Field descF = findField(p.getClass(), "description");
                if (descF != null) {
                    descF.setAccessible(true);
                    Object desc = descF.get(p);
                    if (desc != null) {
                        Method getString = desc.getClass().getMethod("getString");
                        serverMOTD = (String) getString.invoke(desc);
                    }
                }
                Field playersF = findField(p.getClass(), "players");
                if (playersF != null) {
                    playersF.setAccessible(true);
                    Object pl = playersF.get(p);
                    if (pl != null) {
                        Method onlineM = pl.getClass().getMethod("online");
                        Method maxM = pl.getClass().getMethod("max");
                        onlinePlayers = (int) onlineM.invoke(pl);
                        maxPlayers = (int) maxM.invoke(pl);
                    }
                }
            } catch (Exception ignored) {}
            save();
        }

        // 加入游戏
        if (cls.contains("GameJoin")) {
            serverBrand = getServerBrand();
            serverVersion = getServerVersion();
            save();
        }

        // 玩家列表
        if (cls.contains("PlayerList")) {
            refreshPlayers();
            save();
        }

        // 聊天
        if (cls.contains("ChatMessage")) {
            String msg = getTextFromPacket(p, "unsignedContent");
            if (!msg.isEmpty()) {
                chat.add(msg);
                detectPlugins(msg);
                detectAC(msg);
            }
        }

        // 系统消息
        if (cls.contains("GameMessage")) {
            String msg = getTextFromPacket(p, "content");
            if (!msg.isEmpty()) {
                if (msg.contains("ban") || msg.contains("封")) bans.add(msg);
                detectPlugins(msg);
            }
        }

        // 命令补全
        if (cls.contains("CommandSuggestions")) {
            try {
                Field f = findField(p.getClass(), "suggestions");
                if (f != null) {
                    f.setAccessible(true);
                    Object list = f.get(p);
                    if (list instanceof Iterable<?> it) {
                        for (Object s : it) {
                            Method getText = s.getClass().getMethod("getText");
                            String cmd = (String) getText.invoke(s);
                            if (!commands.contains(cmd)) { commands.add(cmd); detectCmd(cmd); }
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
    }

    // ====== 获取服务器信息 ======
    private String getServerBrand() {
        try {
            if (mc.player != null && mc.player.networkHandler != null) {
                Method m = mc.player.networkHandler.getClass().getMethod("getBrand");
                Object result = m.invoke(mc.player.networkHandler);
                return result != null ? result.toString() : "";
            }
        } catch (Exception ignored) {}
        return "";
    }

    private String getServerVersion() {
        try {
            if (mc.player != null && mc.player.networkHandler != null) {
                Method m = mc.player.networkHandler.getClass().getMethod("getServerVersion");
                Object result = m.invoke(mc.player.networkHandler);
                return result != null ? result.toString() : "";
            }
        } catch (Exception ignored) {}
        return "";
    }

    private String getTextFromPacket(Packet<?> p, String fieldName) {
        try {
            Field f = findField(p.getClass(), fieldName);
            if (f != null) {
                f.setAccessible(true);
                Object txt = f.get(p);
                if (txt != null) {
                    Method getString = txt.getClass().getMethod("getString");
                    return (String) getString.invoke(txt);
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    private void refreshPlayers() {
        players.clear();
        pings.clear();
        gamemodes.clear();
        if (mc.player == null || mc.player.networkHandler == null) return;
        try {
            Method getPlayerList = mc.player.networkHandler.getClass().getMethod("getPlayerList");
            Object collection = getPlayerList.invoke(mc.player.networkHandler);
            if (collection instanceof Iterable<?> it) {
                for (Object entry : it) {
                    Method getProfile = entry.getClass().getMethod("getProfile");
                    Object profile = getProfile.invoke(entry);
                    Method getName = profile.getClass().getMethod("getName");
                    String name = (String) getName.invoke(profile);
                    players.add(name);

                    Method getLatency = entry.getClass().getMethod("getLatency");
                    int lat = (int) getLatency.invoke(entry);
                    pings.put(name, lat);

                    Method getGameMode = entry.getClass().getMethod("getGameMode");
                    Object gm = getGameMode.invoke(entry);
                    gamemodes.put(name, gm != null ? gm.toString() : "?");
                }
            }
        } catch (Exception ignored) {}
    }

    private void detectPlugins(String s) {
        String lower = s.toLowerCase();
        String[] known = {"essentials","worldedit","worldguard","luckperms","vault","citizens","dynmap","coreprotect","litebans"};
        for (String k : known) if (lower.contains(k)) plugins.put(k, "检测到");
    }

    private void detectCmd(String c) {
        String lower = c.toLowerCase().replace("/", "");
        String[] known = {"essentials:","worldedit:","luckperms:","lp:","pex:","gm","vanish","god","heal","fly","tpa","ban","kick","mute"};
        for (String k : known) if (lower.contains(k)) plugins.putIfAbsent(k, "命令");
    }

    private void detectAC(String s) {
        String lower = s.toLowerCase();
        String[] acs = {"grim","verus","intave","vulcan","spartan","matrix","aac"};
        for (String a : acs) if (lower.contains(a) && antiCheat.isEmpty()) antiCheat = a;
    }

    // ====== 反射工具 ======
    private Field findField(Class<?> clazz, String partialName) {
        for (Field f : clazz.getDeclaredFields()) {
            if (f.getName().equals(partialName) || f.getName().contains(partialName)) return f;
        }
        return null;
    }

    private void setDeclaredField(Object obj, String name, Object val) {
        try {
            Field f = findField(obj.getClass(), name);
            if (f != null) {
                f.setAccessible(true);
                f.set(obj, val);
            }
        } catch (Exception ignored) {}
    }

    private void setDeclaredFieldInt(Object obj, String name, int val) {
        try {
            Field f = findField(obj.getClass(), name);
            if (f != null) {
                f.setAccessible(true);
                f.set(obj, val);
            }
        } catch (Exception ignored) {}
    }

    private void save() {
        if (serverDir == null) return;
        try {
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("ip", currentIP);
            info.put("brand", serverBrand);
            info.put("version", serverVersion);
            info.put("motd", serverMOTD);
            info.put("online", onlinePlayers);
            info.put("max", maxPlayers);
            info.put("players", players);
            info.put("plugins", plugins);
            info.put("anticheat", antiCheat);
            info.put("time", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            Files.write(serverDir.resolve("info.json"), gson.toJson(info).getBytes());
        } catch (IOException ignored) {}
    }

    public void saveAll() { save(); }
}
