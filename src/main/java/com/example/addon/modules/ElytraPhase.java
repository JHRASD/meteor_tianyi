package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Vec3d;

public class ElytraPhase extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // 模块设置
    private final Setting<Double> 穿墙速度 = sgGeneral.add(new DoubleSetting.Builder()
        .name("穿墙速度")
        .description("穿墙时的速度倍数")
        .defaultValue(1.0)
        .min(0.1)
        .max(5.0)
        .build()
    );

    private final Setting<Boolean> 垂直控制 = sgGeneral.add(new BoolSetting.Builder()
        .name("垂直控制")
        .description("穿墙时允许垂直移动")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> 反作弊绕过 = sgGeneral.add(new BoolSetting.Builder()
        .name("反作弊绕过")
        .description("添加随机偏移来绕过反作弊检测")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> 最大距离 = sgGeneral.add(new DoubleSetting.Builder()
        .name("最大距离")
        .description("每tick最大穿墙距离")
        .defaultValue(0.5)
        .min(0.1)
        .max(2.0)
        .build()
    );

    private final Setting<Boolean> 无碰撞模式 = sgGeneral.add(new BoolSetting.Builder()
        .name("无碰撞模式")
        .description("完全禁用碰撞检测")
        .defaultValue(true)
        .build()
    );

    public ElytraPhase() {
        super(AddonTemplate.CATEGORY, "鞘翅穿墙", "鞘翅飞行时允许穿过方块");
    }

    @Override
    public void onActivate() {
        info("鞘翅穿墙已激活! 开始鞘翅飞行来穿过方块。");
    }

    @Override
    public void onDeactivate() {
        if (mc.player != null) {
            mc.player.noClip = false;
        }
        info("鞘翅穿墙已关闭。");
    }

    @EventHandler
    private void on发送数据包(PacketEvent.Send event) {
        if (!(event.packet instanceof PlayerMoveC2SPacket 数据包)) return;

        ClientPlayerEntity 玩家 = mc.player;
        if (玩家 == null || !玩家.isFallFlying()) return;

        // 获取玩家当前运动向量
        Vec3d 速度向量 = 玩家.getVelocity();
        double 速度倍数 = 穿墙速度.get();

        // 限制最大移动距离
        double 移动距离X = 速度向量.x * 速度倍数;
        double 移动距离Y = 垂直控制.get() ? 速度向量.y * 速度倍数 : 0;
        double 移动距离Z = 速度向量.z * 速度倍数;

        double 最大移动距离 = 最大距离.get();
        移动距离X = Math.max(Math.min(移动距离X, 最大移动距离), -最大移动距离);
        移动距离Y = Math.max(Math.min(移动距离Y, 最大移动距离), -最大移动距离);
        移动距离Z = Math.max(Math.min(移动距离Z, 最大移动距离), -最大移动距离);

        // 计算新的位置
        double 新X坐标 = 玩家.getX() + 移动距离X;
        double 新Y坐标 = 玩家.getY() + 移动距离Y;
        double 新Z坐标 = 玩家.getZ() + 移动距离Z;

        // 反作弊绕过：添加微小随机偏移
        if (反作弊绕过.get()) {
            新X坐标 += (Math.random() - 0.5) * 0.008;
            新Z坐标 += (Math.random() - 0.5) * 0.008;
        }

        // 创建新的移动数据包
        PlayerMoveC2SPacket 新数据包;
        if (数据包 instanceof PlayerMoveC2SPacket.Full) {
            新数据包 = new PlayerMoveC2SPacket.Full(
                新X坐标, 新Y坐标, 新Z坐标,
                数据包.getYaw(0), 数据包.getPitch(0),
                数据包.isOnGround()
            );
        } else if (数据包 instanceof PlayerMoveC2SPacket.PositionAndOnGround) {
            新数据包 = new PlayerMoveC2SPacket.PositionAndOnGround(
                新X坐标, 新Y坐标, 新Z坐标, 数据包.isOnGround()
            );
        } else if (数据包 instanceof PlayerMoveC2SPacket.LookAndOnGround) {
            新数据包 = new PlayerMoveC2SPacket.LookAndOnGround(
                数据包.getYaw(0), 数据包.getPitch(0), 数据包.isOnGround()
            );
        } else {
            return; // 不处理其他类型的包
        }

        // 取消原始包并发送修改后的包
        event.setCancelled(true);
        mc.getNetworkHandler().sendPacket(新数据包);
    }

    @EventHandler
    private void on游戏刻(TickEvent.Pre event) {
        // 在鞘翅飞行时禁用碰撞检测
        if (mc.player != null && mc.player.isFallFlying() && 无碰撞模式.get()) {
            mc.player.noClip = true;
        }
    }

    @EventHandler
    private void on后游戏刻(TickEvent.Post event) {
        // 确保玩家不会卡在方块里
        if (mc.player != null && mc.player.isFallFlying() && 无碰撞模式.get()) {
            mc.player.noClip = true;
        }
    }
}
