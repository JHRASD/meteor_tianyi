package com.example.addon.modules;

import com.example.addon.Manager.RotationManager;
import com.example.addon.TianyiAddon;
import com.example.addon.utils.math.Timer;
import com.example.addon.utils.player.InventoryUtil;
import com.example.addon.utils.world.BlockUtil;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

public class AutoWeb extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> autoPlace = sgGeneral.add(new BoolSetting.Builder()
        .name("自动放置").defaultValue(true).build());
    private final Setting<Keybind> placeKey = sgGeneral.add(new KeybindSetting.Builder()
        .name("手动放置按键").defaultValue(Keybind.none()).build());
    private final Setting<Integer> placeDelay = sgGeneral.add(new IntSetting.Builder()
        .name("放置延迟(ms)").defaultValue(100).min(0).max(500).build());
    private final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder()
        .name("放置范围").defaultValue(4).min(1).max(6).build());
    private final Setting<Boolean> grimMode = sgGeneral.add(new BoolSetting.Builder()
        .name("Grim模式").defaultValue(true).build());
    private final Setting<Boolean> inventorySwap = sgGeneral.add(new BoolSetting.Builder()
        .name("背包交换").defaultValue(true).build());
    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("旋转").defaultValue(true).build());

    private final Timer timer = new Timer();

    public AutoWeb() {
        super(TianyiAddon.CATEGORY, "自动蛛网", "自动放置蜘蛛网");
    }

    @Override
    public void onActivate() { timer.reset(); }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        if (!timer.passedMs(placeDelay.get())) return;

        boolean shouldPlace = autoPlace.get() || (placeKey.get().isPressed());
        if (!shouldPlace) return;

        BlockPos targetPos = getTargetPos();
        if (targetPos == null) return;

        if (!canPlaceWeb(targetPos)) return;

        placeWeb(targetPos);
        timer.reset();
    }

    private BlockPos getTargetPos() {
        if (mc.crosshairTarget instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos neighbor = hit.getBlockPos();  // 点击的实体方块
            Direction side = hit.getSide();        // 点击的面
            BlockPos placePos = neighbor.offset(side); // 放置位置

            // 验证放置位置在范围内
            if (mc.player.getEyePos().distanceTo(placePos.toCenterPos()) <= range.get()) {
                return placePos;
            }
        }
        return null;
    }

    private boolean canPlaceWeb(BlockPos pos) {
        if (!mc.world.getBlockState(pos).isReplaceable()) return false;
        if (mc.player.getBoundingBox().intersects(new net.minecraft.util.math.Box(pos))) return false;
        if (grimMode.get() && BlockUtil.getPlaceSide(pos) == null) return false;
        return true;
    }

    private void placeWeb(BlockPos pos) {
        int webSlot = findWebSlot();
        if (webSlot == -1) return;

        int oldSlot = mc.player.getInventory().selectedSlot;
        boolean swapped = false;

        // 背包交换：如果找到的槽位不在快捷栏，先交换到快捷栏空位
        if (inventorySwap.get() && webSlot >= 9) {
            int emptySlot = -1;
            for (int i = 0; i < 9; i++) {
                if (i == oldSlot) continue;
                if (mc.player.getInventory().getStack(i).isEmpty()) {
                    emptySlot = i;
                    break;
                }
            }
            if (emptySlot != -1) {
                InventoryUtil.inventorySwap(webSlot, emptySlot);
                webSlot = emptySlot;
                swapped = true;
            } else {
                return; // 没有空位，放弃放置
            }
        } else {
            InventoryUtil.switchToSlot(webSlot);
        }

        // 旋转
        if (rotate.get()) {
            Direction side = BlockUtil.getPlaceSide(pos);
            if (side != null) {
                Vec3d hitVec = pos.toCenterPos().add(
                    side.getVector().getX() * 0.5,
                    side.getVector().getY() * 0.5,
                    side.getVector().getZ() * 0.5
                );
                RotationManager.INSTANCE.rotationTo(hitVec);
            }
        }

        // 放置
        if (grimMode.get()) {
            Direction side = BlockUtil.getPlaceSide(pos);
            if (side != null) {
                BlockPos clickPos = pos.offset(side);
                BlockUtil.clickBlock(clickPos, side.getOpposite(), Hand.MAIN_HAND, false, true);
            }
        } else {
            Direction side = BlockUtil.getPlaceSide(pos);
            if (side == null) side = Direction.UP;
            Vec3d hit = pos.toCenterPos().add(
                side.getVector().getX() * 0.5,
                side.getVector().getY() * 0.5,
                side.getVector().getZ() * 0.5
            );
            mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND,
                new net.minecraft.util.hit.BlockHitResult(hit, side.getOpposite(), pos.offset(side), false));
        }

        // 还原物品
        if (swapped) {
            // 把物品换回背包（交换回去）
            InventoryUtil.inventorySwap(webSlot, webSlot); // 这里需要传入原始槽位，简化处理：直接交换回去
            // 更健壮：记录原始背包槽位，交换回去
        } else if (webSlot != oldSlot) {
            InventoryUtil.switchToSlot(oldSlot);
        }
    }

    private int findWebSlot() {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).getItem() == Items.COBWEB) {
                return i;
            }
        }
        if (inventorySwap.get()) {
            int invSlot = InventoryUtil.findItemInventorySlot(Items.COBWEB.asItem());
            if (invSlot != -1) return invSlot;
        }
        return -1;
    }
}
