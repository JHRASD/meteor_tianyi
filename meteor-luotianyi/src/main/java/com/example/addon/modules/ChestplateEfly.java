package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.PlaySoundEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Identifier;
import net.minecraft.util.Hand;

import java.util.List;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

/**
 * 🧠 ChestplateEfly 模块原理说明：
 *
 * 实现“穿甲飞行”效果。
 * 每 tick 保持 START_FALL_FLYING 发包与伪装冲刺状态，
 * 使用烟花时用 Meteor 的 SWAP 临时切换发射，再立即切回，
 * 模拟合法滑翔姿态，避免鞘翅耐久消耗。
 */
public class ChestplateEfly extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // 🧩 玩家初始状态记录
    private boolean startSprinting;
    private boolean startForward;
    private boolean startJump;

    private boolean wantFirework = false;
    private int lastHotbarSlot = -1;

    public ChestplateEfly() {
        super(AddonTemplate.CATEGORY, "胸甲飞行", "使用胸甲实现假飞行，使鞘翅不消耗耐久并保持自然滑翔状态。");
    }

    @Override
    public void onActivate() {
        if (mc.player == null) return;
        startSprinting = mc.player.isSprinting();
        startForward = mc.options.forwardKey.isPressed();
        startJump = mc.options.jumpKey.isPressed();
    }

    @Override
    public void onDeactivate() {
        if (mc.player == null) return;
        mc.player.setSprinting(startSprinting);
        mc.options.forwardKey.setPressed(startForward);
        mc.options.jumpKey.setPressed(startJump);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;

        // 若在地面上则不执行飞行逻辑
        if (mc.player.isOnGround()) return;

        // 每 tick 保持前进与跳跃键被按下（自然滑翔姿态）
        mc.options.forwardKey.setPressed(true);
        mc.options.jumpKey.setPressed(true);

        // 每 tick 保持伪装冲刺状态
        mc.player.setSprinting(true); // 等价于 player.method_5728(true)

        // 查找鞘翅位置（背包或热键栏）
        FindItemResult elytra = InvUtils.find(Items.ELYTRA);
        if (!elytra.found()) return;

        // ✅ 确保进入滑翔状态（每 tick 发一次 START_FALL_FLYING）
        swapToItemPacket(elytra.slot());
        sendStartFlyingPacket();
        swapToItemPacket(elytra.slot());
        mc.player.networkHandler.sendPacket(new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));

        // 🎆 烟花推进逻辑
        if (wantFirework && mc.player.isFallFlying()) {
            FindItemResult firework = InvUtils.findInHotbar(Items.FIREWORK_ROCKET);
            if (firework.found()) {
                int currentSlot = mc.player.getInventory().selectedSlot;
                lastHotbarSlot = currentSlot;

                // 临时切换到烟花槽发射再切回
                InvUtils.swap(firework.slot(), true);
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
                InvUtils.swap(lastHotbarSlot, true);
            }
            wantFirework = false;
        }
    }

    // 外部调用请求使用烟花推进
    public void requestFirework() {
        wantFirework = true;
    }

    // 发送伪装飞行包
    private void sendStartFlyingPacket() {
        if (mc.player == null) return;
        mc.player.networkHandler.sendPacket(
            new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING)
        );
    }

    // 发包方式交换 Elytra 与 Chestplate
    private void swapToItemPacket(int slot) {
        ItemStack chestItem = mc.player.getInventory().getStack(38);
        ItemStack hotbarSwapItem = mc.player.getInventory().getStack(slot);

        Int2ObjectMap<ItemStack> changedSlots = new Int2ObjectOpenHashMap<>();
        changedSlots.put(6, hotbarSwapItem);
        changedSlots.put(slot + 36, chestItem);

        int syncId = mc.player.currentScreenHandler.syncId;
        int stateId = mc.player.currentScreenHandler.getRevision();

        mc.player.networkHandler.sendPacket(new ClickSlotC2SPacket(
            syncId,
            stateId,
            6,
            slot,
            SlotActionType.SWAP,
            new ItemStack(Items.AIR),
            changedSlots
        ));
    }

    // 屏蔽装备音效增强隐蔽性
    @EventHandler
    private void onPlaySound(PlaySoundEvent event) {
        List<Identifier> armorEquipSounds = List.of(
            Identifier.of("minecraft:item.armor.equip_generic"),
            Identifier.of("minecraft:item.armor.equip_netherite"),
            Identifier.of("minecraft:item.armor.equip_diamond"),
            Identifier.of("minecraft:item.armor.equip_gold"),
            Identifier.of("minecraft:item.armor.equip_iron"),
            Identifier.of("minecraft:item.armor.equip_chain"),
            Identifier.of("minecraft:item.armor.equip_leather"),
            Identifier.of("minecraft:item.elytra.flying")
        );
        if (armorEquipSounds.contains(event.sound.getId())) event.cancel();
    }
}
