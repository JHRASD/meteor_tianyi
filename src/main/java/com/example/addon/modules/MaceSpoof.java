package com.example.addon.modules;

import com.example.addon.TianyiAddon;
import com.example.addon.utils.player.InventoryUtil;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import java.lang.reflect.Field;

public class MaceSpoof extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> noCrystal = sgGeneral.add(new BoolSetting.Builder()
        .name("无视水晶")
        .defaultValue(true)
        .build());
    private final Setting<Integer> swapBackDelay = sgGeneral.add(new IntSetting.Builder()
        .name("切回延迟(ms)")
        .defaultValue(50)
        .min(0)
        .max(200)
        .build());
    private final Setting<Boolean> debug = sgGeneral.add(new BoolSetting.Builder()
        .name("调试")
        .defaultValue(true)
        .build());

    private boolean swapping = false;
    private int oldSlot = -1;
    private long swapBackTime = 0;

    public MaceSpoof() {
        super(TianyiAddon.CATEGORY, "重锤秒切", "拦截攻击包，先发攻击包，再切重锤");
    }

    @Override
    public void onActivate() {
        swapping = false;
        info("§a[重锤秒切] 模块已激活");
    }

    @Override
    public void onDeactivate() {
        swapping = false;
        if (oldSlot != -1 && mc.player != null) {
            InventoryUtil.switchToSlot(oldSlot);
        }
        info("§c[重锤秒切] 模块已关闭");
    }

    // 监听所有发送的包，用于调试
    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (mc.player == null) return;
        // 只要模块激活，任何包都输出（只输出类型，避免刷屏，每10个包输出一次）
        if (debug.get() && event.packet != null) {
            // 限制输出频率，避免卡死
            if (System.currentTimeMillis() % 20 == 0) {
                info("§7包: " + event.packet.getClass().getSimpleName());
            }
        }
        // 重点处理 PlayerInteractEntityC2SPacket
        if (event.packet instanceof PlayerInteractEntityC2SPacket packet) {
            info("§e[重锤秒切] 捕获到 PlayerInteractEntityC2SPacket !");
            // 判断是否是攻击包
            if (isAttackPacket(packet)) {
                info("§6[重锤秒切] 是攻击包！开始处理");
                handleAttackPacket(event, packet);
            } else {
                info("§7[重锤秒切] 不是攻击包，忽略");
            }
        }
    }

    private void handleAttackPacket(PacketEvent.Send event, PlayerInteractEntityC2SPacket packet) {
        if (swapping) {
            info("§c[重锤秒切] 正在切换中，跳过");
            return;
        }
        int maceSlot = getMaceSlot();
        if (maceSlot == -1) {
            info("§c[重锤秒切] 未找到重锤");
            return;
        }
        Entity target = getAttackTarget(packet);
        if (target == null) {
            info("§c[重锤秒切] 无法获取目标");
            return;
        }
        if (noCrystal.get() && target instanceof EndCrystalEntity) {
            info("§7[重锤秒切] 目标是水晶，忽略");
            return;
        }
        info("§a[重锤秒切] 目标: " + target.getName().getString() + " , 重锤槽位: " + (maceSlot+1));

        // 取消原包
        event.cancel();
        swapping = true;
        oldSlot = mc.player.getInventory().selectedSlot;

        // 步骤1: 先发送原攻击包（此时手上还是原武器，通常是剑）
        mc.getNetworkHandler().sendPacket(packet);
        info("§a[1] 攻击包已发送（手持原武器）");

        // 步骤2: 立即发送切换重锤包
        InventoryUtil.switchToSlot(maceSlot);
        info("§a[2] 已切换到重锤槽位");

        swapBackTime = System.currentTimeMillis();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!swapping) return;
        if (System.currentTimeMillis() - swapBackTime >= swapBackDelay.get()) {
            if (oldSlot != -1) {
                InventoryUtil.switchToSlot(oldSlot);
                info("§a[3] 已切回原武器槽位: " + (oldSlot+1));
            }
            swapping = false;
            oldSlot = -1;
        }
    }

    private boolean isAttackPacket(PlayerInteractEntityC2SPacket packet) {
        // 方法1: toString 检查
        if (packet.toString().contains("ATTACK")) return true;
        // 方法2: 反射
        try {
            Field typeField = PlayerInteractEntityC2SPacket.class.getDeclaredField("type");
            typeField.setAccessible(true);
            Object typeHandler = typeField.get(packet);
            Field typeTypeField = typeHandler.getClass().getDeclaredField("type");
            typeTypeField.setAccessible(true);
            Object enumValue = typeTypeField.get(typeHandler);
            boolean isAttack = enumValue.toString().equals("ATTACK");
            return isAttack;
        } catch (Exception e) {
            return false;
        }
    }

    private Entity getAttackTarget(PlayerInteractEntityC2SPacket packet) {
        try {
            Field field = PlayerInteractEntityC2SPacket.class.getDeclaredField("entityId");
            field.setAccessible(true);
            int entityId = field.getInt(packet);
            return mc.world.getEntityById(entityId);
        } catch (Exception e) {
            return null;
        }
    }

    private int getMaceSlot() {
        if (mc.player == null) return -1;
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).getItem() == Items.MACE) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public String getInfoString() {
        if (mc.player == null) return "加载中";
        if (swapping) return "秒切中";
        int slot = getMaceSlot();
        if (slot != -1) return "重锤[" + (slot+1) + "]";
        return "无重锤";
    }
}
