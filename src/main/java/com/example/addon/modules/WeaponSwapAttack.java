package com.example.addon.modules;

import meteordevelopment.meteorclient.events.entity.player.AttackEntityEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.util.Hand;
import org.apache.commons.lang3.mutable.MutableDouble;

public class WeaponSwapAttack extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // ==================== 核心设置 ====================
    private final Setting<Item> 附魔武器 = sgGeneral.add(new ItemSetting.Builder()
        .name("附魔武器")
        .description("用于提供附魔效果的武器（如带致密附魔的锤）")
        .defaultValue(Items.MACE)
        .build());

    private final Setting<Boolean> 静默模式 = sgGeneral.add(new BoolSetting.Builder()
        .name("静默模式")
        .description("客户端不显示武器切换")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> 精确冷却 = sgGeneral.add(new BoolSetting.Builder()
        .name("精确冷却")
        .description("基于武器攻击速度精确计算冷却")
        .defaultValue(true)
        .build());

    private final Setting<Double> 固定冷却 = sgGeneral.add(new DoubleSetting.Builder()
        .name("固定冷却")
        .description("固定冷却时间（秒）（精确冷却关闭时使用）")
        .defaultValue(0.6)
        .min(0.1)
        .max(2.0)
        .sliderMin(0.2)
        .sliderMax(1.5)
        .visible(() -> !精确冷却.get())
        .build());

    private final Setting<Boolean> 检查冷却 = sgGeneral.add(new BoolSetting.Builder()
        .name("检查冷却")
        .description("检查攻击冷却")
        .defaultValue(true)
        .build());

    // ==================== 状态 ====================
    private int 原槽位 = -1;
    private long 最后攻击时间 = 0;
    private boolean 正在处理 = false;

    // 参考MaceSpoof的ignore机制
    private PlayerInteractEntityC2SPacket 待处理攻击包 = null;

    public WeaponSwapAttack() {
        super(Categories.Combat, "附魔秒切", "使用主武器攻击，但应用副武器的附魔效果");
    }

    @Override
    public void onActivate() {
        重置状态();
    }

    @Override
    public void onDeactivate() {
        恢复原槽位();
        重置状态();
    }

    // ==================== 核心逻辑 ====================
    // 直接拦截攻击包（参考MaceSpoof的PacketEvent.Send）
    @EventHandler(priority = 200) // 高优先级
    private void onAttack(AttackEntityEvent event) {
        if (mc.player == null || 正在处理) return;

        // 1. 冷却检查
        if (检查冷却.get() && !冷却检查()) {
            return;
        }

        // 2. 查找附魔武器
        FindItemResult 附魔武器结果 = InvUtils.findInHotbar(附魔武器.get());
        if (!附魔武器结果.found()) {
            return;
        }

        // 3. 检查是否已经在附魔武器槽位
        if (mc.player.getInventory().selectedSlot == 附魔武器结果.slot()) {
            // 已经在正确的槽位，不需要切换
            最后攻击时间 = System.currentTimeMillis();
            return;
        }

        // 4. 取消原攻击事件
        event.cancel();

        // 5. 开始处理流程
        开始攻击流程(附魔武器结果, event.entity);
    }

    private void 开始攻击流程(FindItemResult 附魔武器结果, net.minecraft.entity.Entity 目标) {
        正在处理 = true;
        原槽位 = mc.player.getInventory().selectedSlot;

        // 保存攻击信息（参考MaceSpoof的lastPacket机制）
        if (目标 != null) {
            待处理攻击包 = PlayerInteractEntityC2SPacket.attack(目标, mc.player.isSneaking());
        }

        // 第一步：切换到附魔武器
        if (静默模式.get()) {
            // 只发数据包，不改变客户端显示（参考MaceSpoof的inventorySwap）
            mc.getNetworkHandler().sendPacket(
                new UpdateSelectedSlotC2SPacket(附魔武器结果.slot())
            );
        } else {
            InvUtils.swap(附魔武器结果.slot(), false);
        }

        // 标记攻击开始时间
        最后攻击时间 = System.currentTimeMillis();

        // 立即执行攻击（参考MaceSpoof的doSpoof方法）
        // 这里可能需要等待1个tick，但我们先尝试立即执行
        mc.execute(() -> {
            if (待处理攻击包 != null && mc.getNetworkHandler() != null) {
                // 发送攻击包
                mc.getNetworkHandler().sendPacket(待处理攻击包);
                mc.player.swingHand(Hand.MAIN_HAND);

                // 立即恢复原槽位（关键步骤）
                if (静默模式.get()) {
                    mc.getNetworkHandler().sendPacket(
                        new UpdateSelectedSlotC2SPacket(原槽位)
                    );
                } else {
                    InvUtils.swap(原槽位, false);
                }
            }

            // 重置状态
            重置状态();
        });
    }

    // 备用方案：使用Tick事件确保时序
    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || !正在处理) return;

        // 这里可以添加更精确的时序控制
        // 但核心逻辑已经在onAttack中处理
    }

    // ==================== 精确冷却检查 ====================
    private boolean 冷却检查() {
        if (!精确冷却.get()) {
            // 使用固定冷却时间
            return System.currentTimeMillis() - 最后攻击时间 >= 固定冷却.get() * 1000;
        }

        // 精确冷却计算
        ItemStack 当前物品 = mc.player.getMainHandStack();

        // 获取基础攻击速度
        MutableDouble 攻击速度 = new MutableDouble(
            mc.player.getAttributeBaseValue(EntityAttributes.GENERIC_ATTACK_SPEED)
        );

        // 计算物品的攻击速度加成
        AttributeModifiersComponent 属性修饰器 = 当前物品.get(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        if (属性修饰器 != null) {
            属性修饰器.applyModifiers(EquipmentSlot.MAINHAND, (属性, 修饰器值) -> {
                if (属性 == EntityAttributes.GENERIC_ATTACK_SPEED) {
                    攻击速度.add(修饰器值.value());
                }
            });
        }

        // 计算攻击冷却Tick数
        double 攻击冷却Ticks = 1.0 / 攻击速度.getValue() * 20.0;

        // 检查是否冷却完成
        double 经过的Ticks = (System.currentTimeMillis() - 最后攻击时间) / 50.0;

        return 经过的Ticks > 攻击冷却Ticks;
    }

    // ==================== 辅助方法 ====================
    private void 恢复原槽位() {
        if (原槽位 != -1 && mc.player != null && mc.getNetworkHandler() != null) {
            if (原槽位 >= 0 && 原槽位 < 9) {
                if (静默模式.get()) {
                    mc.getNetworkHandler().sendPacket(
                        new UpdateSelectedSlotC2SPacket(原槽位)
                    );
                } else {
                    InvUtils.swap(原槽位, false);
                }
            }
        }
    }

    private void 重置状态() {
        原槽位 = -1;
        正在处理 = false;
        待处理攻击包 = null;
    }

    @Override
    public String getInfoString() {
        if (!isActive()) return null;

        // 显示冷却状态
        if (精确冷却.get()) {
            float 进度 = mc.player.getAttackCooldownProgress(0.0f);
            return String.format("%.0f%%", 进度 * 100);
        }

        if (正在处理) {
            return "处理中";
        }

        return "就绪";
    }
}
