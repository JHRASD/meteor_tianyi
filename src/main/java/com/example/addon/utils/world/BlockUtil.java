package com.example.addon.utils.world;

import com.example.addon.Manager.RotationManager;
import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.thrown.ExperienceBottleEntity;
import net.minecraft.item.Items;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.*;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.RaycastContext;

import java.util.*;
import java.util.function.Function;

import static meteordevelopment.meteorclient.MeteorClient.mc;

public class BlockUtil {

    // ========== 可配置参数 ==========
    public static boolean packetPlace = true;
    public static boolean multiPlace = false;
    public static boolean airPlaceEnabled = false;
    public static boolean replaceCobweb = true;
    public static double reachDistance = 5.0;
    public static boolean multiBlockPlace = false;
    public static int maxBlocksPerTick = 20;
    public static boolean grimAirBypass = true;

    public static boolean supportBlocks = true;
    public static Block supportBlockType = Blocks.COBBLESTONE;

    public static final List<BlockPos> placedPos = new ArrayList<>();
    public static int packetsSentThisTick = 0;

    public static boolean DEBUG = false;

    private static final List<Entity> entityCache = new ArrayList<>();
    private static long lastEntityCacheUpdate = 0;

    private static final Set<Block> SHIFT_BLOCKS = new HashSet<>(Arrays.asList(
        Blocks.ENDER_CHEST, Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.CRAFTING_TABLE,
        Blocks.ANVIL, Blocks.BREWING_STAND, Blocks.HOPPER, Blocks.DROPPER, Blocks.DISPENSER,
        Blocks.ENCHANTING_TABLE, Blocks.WHITE_SHULKER_BOX, Blocks.ORANGE_SHULKER_BOX,
        Blocks.MAGENTA_SHULKER_BOX, Blocks.LIGHT_BLUE_SHULKER_BOX, Blocks.YELLOW_SHULKER_BOX,
        Blocks.LIME_SHULKER_BOX, Blocks.PINK_SHULKER_BOX, Blocks.GRAY_SHULKER_BOX,
        Blocks.CYAN_SHULKER_BOX, Blocks.PURPLE_SHULKER_BOX, Blocks.BLUE_SHULKER_BOX,
        Blocks.BROWN_SHULKER_BOX, Blocks.GREEN_SHULKER_BOX, Blocks.RED_SHULKER_BOX, Blocks.BLACK_SHULKER_BOX
    ));

    private static int sequenceId = 0;
    private static long lastDebugTime = 0;
    private static final long DEBUG_COOLDOWN = 500;

    private static int nextSequenceId() { return sequenceId++; }

    private static void debug(String msg) {
        if (!DEBUG || mc.player == null) return;
        long now = System.currentTimeMillis();
        if (now - lastDebugTime < DEBUG_COOLDOWN) return;
        lastDebugTime = now;
        mc.player.sendMessage(net.minecraft.text.Text.literal("§7[BU] §f" + msg), false);
    }

    public static void tick() {
        if (!multiBlockPlace) placedPos.clear();
        packetsSentThisTick = 0;
        if (mc.world != null && (mc.world.getTime() != lastEntityCacheUpdate || entityCache.isEmpty())) {
            updateEntityCache();
            lastEntityCacheUpdate = mc.world.getTime();
        }
    }

    private static void updateEntityCache() {
        entityCache.clear();
        if (mc.world == null) return;
        try {
            for (Entity entity : mc.world.getEntities()) {
                if (entity != null) entityCache.add(entity);
            }
        } catch (Exception ignored) {}
    }

    public static void resetPlacedPos() { placedPos.clear(); }
    public static Block getBlock(BlockPos pos) { return mc.world == null || pos == null ? Blocks.AIR : mc.world.getBlockState(pos).getBlock(); }
    public static Vec3d getEyesPos() { return mc.player != null ? mc.player.getEyePos() : Vec3d.ZERO; }

    public static List<Entity> getEntities(Box box) {
        List<Entity> list = new ArrayList<>();
        if (mc.world == null || box == null) return list;
        try {
            for (Entity entity : entityCache) {
                if (entity == null || !entity.getBoundingBox().intersects(box)) continue;
                list.add(entity);
            }
        } catch (Exception ignored) {}
        return list;
    }

    public static boolean hasEntity(BlockPos pos, boolean ignoreCrystal) {
        if (pos == null || mc.world == null) return false;
        Box box = new Box(pos);
        try {
            for (Entity entity : entityCache) {
                if (entity == null || !entity.isAlive() || !entity.getBoundingBox().intersects(box)) continue;
                if (entity instanceof ItemEntity || entity instanceof ExperienceOrbEntity ||
                    entity instanceof ExperienceBottleEntity || entity instanceof ArrowEntity) continue;
                if (ignoreCrystal && entity instanceof EndCrystalEntity) continue;
                if (entity instanceof ArmorStandEntity) continue;
                return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static boolean canReplace(BlockPos pos) {
        if (pos == null || mc.world == null || pos.getY() >= 320) return false;
        if (replaceCobweb && mc.world.getBlockState(pos).getBlock() == Blocks.COBWEB) return true;
        if (multiPlace && placedPos.contains(pos)) return false;
        return mc.world.getBlockState(pos).isReplaceable();
    }

    public static boolean canClick(BlockPos pos) {
        if (pos == null || mc.player == null || mc.world == null) return false;
        if (multiPlace && placedPos.contains(pos)) return true;
        BlockState state = mc.world.getBlockState(pos);
        if (state.isAir()) return false;
        Block block = state.getBlock();
        if (block == Blocks.COBWEB && replaceCobweb) return false;
        if (SHIFT_BLOCKS.contains(block) || block instanceof BedBlock) {
            return mc.player.isSneaking();
        }
        return true;
    }

    public static boolean canSee(BlockPos pos, Direction side) {
        if (mc.player == null || mc.world == null) return false;
        Vec3d start = mc.player.getEyePos();
        Vec3d end = Vec3d.ofCenter(pos).add(
            side.getVector().getX() * 0.5, side.getVector().getY() * 0.5, side.getVector().getZ() * 0.5);
        RaycastContext context = new RaycastContext(start, end,
            RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player);
        BlockHitResult result = mc.world.raycast(context);
        return result == null || result.getType() == HitResult.Type.MISS;
    }

    public static boolean canSee(Vec3d from, Vec3d to) {
        if (mc.player == null || mc.world == null) return false;
        RaycastContext context = new RaycastContext(from, to,
            RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player);
        BlockHitResult result = mc.world.raycast(context);
        return result == null || result.getType() == HitResult.Type.MISS;
    }

    // ============ Grim 严格方向检查（已修复 UP/DOWN 逻辑） ============
    private static Box getCombinedBox(BlockPos pos) {
        if (mc.world == null) return new Box(pos);
        VoxelShape shape = mc.world.getBlockState(pos).getCollisionShape(mc.world, pos)
            .offset(pos.getX(), pos.getY(), pos.getZ());
        Box combined = new Box(pos);
        for (Box box : shape.getBoundingBoxes()) {
            double minX = Math.max(box.minX, combined.minX);
            double minY = Math.max(box.minY, combined.minY);
            double minZ = Math.max(box.minZ, combined.minZ);
            double maxX = Math.min(box.maxX, combined.maxX);
            double maxY = Math.min(box.maxY, combined.maxY);
            double maxZ = Math.min(box.maxZ, combined.maxZ);
            combined = new Box(minX, minY, minZ, maxX, maxY, maxZ);
        }
        return combined;
    }

    private static boolean isIntersected(Box bb, Box other) {
        return other.maxX - 1e-7 > bb.minX && other.minX + 1e-7 < bb.maxX &&
            other.maxY - 1e-7 > bb.minY && other.minY + 1e-7 < bb.maxY &&
            other.maxZ - 1e-7 > bb.minZ && other.minZ + 1e-7 < bb.maxZ;
    }

    private static Box getEyeArea() {
        if (mc.player == null) return new Box(0, 0, 0, 0, 0, 0);
        return new Box(
            mc.player.getX(), mc.player.getY() + 0.4, mc.player.getZ(),
            mc.player.getX(), mc.player.getY() + 1.62, mc.player.getZ()
        ).expand(1e-2); // 扩大容错，避免边缘情况
    }

    public static boolean isStrictDirection(BlockPos pos, Direction direction) {
        if (mc.player == null || mc.world == null) return false;

        Box combined = getCombinedBox(pos);
        Box eye = getEyeArea();

        if (isIntersected(eye, combined)) return true;

        // 修复后的逻辑：与 Minecraft 原版点击方向一致
        return switch (direction) {
            case DOWN -> {
                boolean ok = eye.maxY < combined.minY; // 眼睛最高点低于方块底部 -> 可以点击底侧
                if (!ok && DEBUG) debug("Grim DOWN失败: eye.maxY=" + String.format("%.3f", eye.maxY) + " combined.minY=" + String.format("%.3f", combined.minY));
                yield ok;
            }
            case UP -> {
                boolean ok = eye.minY > combined.maxY; // 眼睛最低点高于方块顶部 -> 可以点击顶侧
                if (!ok && DEBUG) debug("Grim UP失败: eye.minY=" + String.format("%.3f", eye.minY) + " combined.maxY=" + String.format("%.3f", combined.maxY));
                yield ok;
            }
            case NORTH -> eye.maxZ < combined.minZ;
            case SOUTH -> eye.minZ > combined.maxZ;
            case WEST -> eye.maxX < combined.minX;
            case EAST -> eye.minX > combined.maxX;
        };
    }

    // ============ 点击面（对齐别人：无严格面时返回 UP） ============
    public static Direction getClickSide(BlockPos pos) {
        if (mc.player == null) return Direction.UP;
        Direction side = Direction.UP;  // 默认 UP，对齐别人
        double minDistance = Double.MAX_VALUE;
        int passed = 0;
        for (Direction dir : Direction.values()) {
            if (!isStrictDirection(pos, dir)) continue;
            passed++;
            double dist = mc.player.getEyePos().squaredDistanceTo(pos.offset(dir).toCenterPos());
            if (dist < minDistance) {
                minDistance = dist;
                side = dir;
            }
        }
        if (passed == 0 && DEBUG) debug("getClickSide: " + pos.toShortString() + " 严格检查全部失败 -> 返回默认 UP");
        return side;
    }

    // 对齐别人：严格模式，全部不通过返回 null
    public static Direction getClickSideStrict(BlockPos pos) {
        if (mc.player == null) return null;
        Direction side = null;
        double minDistance = Double.MAX_VALUE;
        int passed = 0;
        for (Direction dir : Direction.values()) {
            if (!isStrictDirection(pos, dir)) continue;
            passed++;
            double dist = mc.player.getEyePos().squaredDistanceTo(pos.offset(dir).toCenterPos());
            if (dist < minDistance) {
                minDistance = dist;
                side = dir;
            }
        }
        if (passed == 0 && DEBUG) debug("getClickSideStrict: " + pos.toShortString() + " 严格检查全部失败 -> null");
        return side;
    }

    // ============ 放置面（对齐别人 split 支持 AirPlace + 距离） ============
    public static Direction getPlaceSide(BlockPos pos) {
        return getPlaceSide(pos, reachDistance);
    }

    public static Direction getPlaceSide(BlockPos pos, double getDistance) {
        if (mc.player == null) return null;

        if (allowAirPlace()) {
            Direction side = getClickSide(pos);
            double vecDis = mc.player.getEyePos().distanceTo(
                pos.toCenterPos().add(side.getVector().getX() * 0.5, side.getVector().getY() * 0.5, side.getVector().getZ() * 0.5));
            if (vecDis > getDistance) {
                if (DEBUG) debug("getPlaceSide(AirPlace): " + pos.toShortString() + " 距离超限 " + String.format("%.2f", vecDis));
                return null;
            }
            return side;
        }

        Direction side = null;
        double minDistance = Double.MAX_VALUE;

        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.offset(dir);
            if (!canClick(neighbor)) continue;
            if (canReplace(neighbor)) continue;
            if (!isStrictDirection(neighbor, dir.getOpposite())) continue;

            double vecDis = mc.player.getEyePos().distanceTo(
                pos.toCenterPos().add(dir.getVector().getX() * 0.5, dir.getVector().getY() * 0.5, dir.getVector().getZ() * 0.5));
            if (vecDis > getDistance || vecDis >= minDistance) continue;

            side = dir;
            minDistance = vecDis;
        }

        if (side == null && DEBUG) debug("getPlaceSide: " + pos.toShortString() + " -> null (距离=" + String.format("%.1f", getDistance) + ")");
        return side;
    }

    public static boolean allowAirPlace() { return airPlaceEnabled; }

    // ============ canPlace 重载（对齐别人：无参 + 带距离 + 带距离带ignoreCrystal） ============
    public static boolean canPlace(BlockPos pos) {
        return canPlace(pos, 1000.0);
    }

    public static boolean canPlace(BlockPos pos, double getDistance) {
        if (getPlaceSide(pos, getDistance) == null) return false;
        if (!canReplace(pos)) return false;
        return !hasEntity(pos, false);
    }

    public static boolean canPlace(BlockPos pos, double getDistance, boolean ignoreCrystal) {
        if (getPlaceSide(pos, getDistance) == null) return false;
        if (!canReplace(pos)) return false;
        return !hasEntity(pos, ignoreCrystal);
    }

    public static boolean clientCanPlace(BlockPos pos, boolean ignoreEntity) {
        if (mc.world == null) return false;
        if (!mc.world.getBlockState(pos).isReplaceable()) return false;
        return ignoreEntity || !hasEntity(pos, false);
    }

    public static boolean canPlaceCrystal(BlockPos pos) {
        if (mc.world == null) return false;
        BlockPos obs = pos.down();
        Block block = getBlock(obs);
        if (block != Blocks.BEDROCK && block != Blocks.OBSIDIAN) return false;
        if (getClickSideStrict(obs) == null) return false;
        if (!mc.world.isAir(pos)) return false;
        if (hasEntity(pos, true)) return false;
        if (hasEntity(pos.up(), true)) return false;
        return true;
    }

    public static boolean placeCrystal(BlockPos pos, int rotateMode) {
        if (mc.player == null || mc.world == null || !canPlaceCrystal(pos)) return false;

        boolean mainHand = mc.player.getMainHandStack().getItem() == Items.END_CRYSTAL;
        boolean offhand = mc.player.getOffHandStack().getItem() == Items.END_CRYSTAL;
        if (!mainHand && !offhand) return false;

        BlockPos obsidianPos = pos.down();
        Direction side = Direction.UP;
        Vec3d hitVec = obsidianPos.toCenterPos().add(0, 0.5, 0);
        Hand hand = mainHand ? Hand.MAIN_HAND : Hand.OFF_HAND;

        switch (rotateMode) {
            case 1 -> {
                RotationManager.INSTANCE.rotationTo(hitVec);
                float[] angles = RotationManager.getRotation(hitVec);
                if (mc.getNetworkHandler() != null)
                    mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(angles[0], angles[1], mc.player.isOnGround()));
            }
            case 2 -> {
                float[] angles = RotationManager.getRotation(hitVec);
                if (mc.getNetworkHandler() != null)
                    mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.Full(mc.player.getX(), mc.player.getY(), mc.player.getZ(), angles[0], angles[1], mc.player.isOnGround()));
            }
        }

        swingHand(hand, packetPlace);
        BlockHitResult result = new BlockHitResult(hitVec, side, obsidianPos, false);

        if (packetPlace) {
            sendSequencedPacket(id -> new PlayerInteractBlockC2SPacket(hand, result, id));
            packetsSentThisTick++;
        } else {
            mc.interactionManager.interactBlock(mc.player, hand, result);
        }

        if (rotateMode == 1) RotationManager.INSTANCE.snapBack();
        return true;
    }

    // ============ 发包相关 ============
    private static void sendSequencedPacket(Function<Integer, Packet<?>> packetFactory) {
        if (mc.getNetworkHandler() != null)
            mc.getNetworkHandler().sendPacket(packetFactory.apply(nextSequenceId()));
    }

    private static void swingHand(Hand hand, boolean packet) {
        if (packet) {
            if (mc.getNetworkHandler() != null) mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(hand));
        } else if (mc.player != null) {
            mc.player.swingHand(hand);
        }
    }

    // ============ 点击/放置/空放 ============
    public static void clickBlock(BlockPos pos, Direction side, Hand hand) {
        clickBlock(pos, side, hand, false);
    }

    public static void clickBlock(BlockPos pos, Direction side, Hand hand, boolean useRotation) {
        clickBlock(pos, side, hand, useRotation, packetPlace);
    }

    public static void clickBlock(BlockPos pos, Direction side, Hand hand, boolean useRotation, boolean packet) {
        if (pos == null || side == null || mc.player == null) return;
        if (multiBlockPlace && packetsSentThisTick >= maxBlocksPerTick) return;

        Vec3d hitVec = Vec3d.ofCenter(pos).add(
            side.getVector().getX() * 0.5, side.getVector().getY() * 0.5, side.getVector().getZ() * 0.5);

        debug("clickBlock: " + pos.toShortString() + " 面=" + side + " 旋转=" + useRotation + " 发包=" + packet);

        if (useRotation) RotationManager.INSTANCE.rotationTo(hitVec);

        BlockHitResult result = new BlockHitResult(hitVec, side, pos, false);
        swingHand(hand, packet);

        if (packet) {
            sendSequencedPacket(id -> new PlayerInteractBlockC2SPacket(hand, result, id));
            packetsSentThisTick++;
        } else {
            mc.interactionManager.interactBlock(mc.player, hand, result);
        }
        // 已移除强制冷却，避免干扰右键充能/引爆

        if (useRotation) RotationManager.INSTANCE.snapBack();
    }

    public static void airPlace(BlockPos pos) { airPlace(pos, false); }

    public static void airPlace(BlockPos pos, boolean useRotation) {
        if (!allowAirPlace() || (multiBlockPlace && packetsSentThisTick >= maxBlocksPerTick)) return;

        Hand hand = Hand.MAIN_HAND;
        boolean bypass = grimAirBypass;

        if (bypass && mc.getNetworkHandler() != null) {
            mc.getNetworkHandler().sendPacket(new PlayerActionC2SPacket(
                PlayerActionC2SPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ORIGIN, Direction.DOWN));
            hand = Hand.OFF_HAND;
        }

        Direction side = getClickSide(pos);
        Vec3d hitVec = Vec3d.ofCenter(pos).add(
            side.getVector().getX() * 0.5, side.getVector().getY() * 0.5, side.getVector().getZ() * 0.5);

        debug("airPlace: " + pos.toShortString() + " 面=" + side + " 旋转=" + useRotation);

        if (useRotation) RotationManager.INSTANCE.rotationTo(hitVec);

        BlockHitResult result = new BlockHitResult(hitVec, side, pos, false);
        swingHand(hand, packetPlace);

        if (packetPlace) {
            Hand finalHand = hand;
            sendSequencedPacket(id -> new PlayerInteractBlockC2SPacket(finalHand, result, id));
            packetsSentThisTick++;
        } else {
            mc.interactionManager.interactBlock(mc.player, hand, result);
        }
        // 已移除强制冷却

        if (bypass && mc.getNetworkHandler() != null)
            mc.getNetworkHandler().sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ORIGIN, Direction.DOWN));
        if (useRotation) RotationManager.INSTANCE.snapBack();
    }

    public static boolean placeBlock(BlockPos pos) { return placeBlock(pos, false); }

    public static boolean placeBlock(BlockPos pos, boolean useRotation) {
        if (pos == null || mc.player == null || (multiBlockPlace && packetsSentThisTick >= maxBlocksPerTick)) return false;

        if (allowAirPlace()) {
            placedPos.add(pos);
            airPlace(pos, useRotation);
            return true;
        }

        Direction side = getPlaceSide(pos);
        if (side == null) {
            debug("placeBlock失败: " + pos.toShortString() + " getPlaceSide=null");
            return false;
        }

        BlockPos clickPos = pos.offset(side);
        Direction clickSide = side.getOpposite();
        debug("placeBlock: " + pos.toShortString() + " → 点击支撑 " + clickPos.toShortString() + " 面=" + clickSide);

        if (multiPlace) placedPos.add(pos);
        clickBlock(clickPos, clickSide, Hand.MAIN_HAND, useRotation, packetPlace);
        return true;
    }

    public static boolean hasCrystal(BlockPos pos) {
        if (mc.world == null) return false;
        Box box = new Box(pos);
        return !mc.world.getEntitiesByClass(EndCrystalEntity.class, box, e -> true).isEmpty();
    }

    public static EndCrystalEntity getCrystalAt(BlockPos pos) {
        if (mc.world == null) return null;
        Box box = new Box(pos);
        List<EndCrystalEntity> list = mc.world.getEntitiesByClass(EndCrystalEntity.class, box, e -> true);
        return list.isEmpty() ? null : list.get(0);
    }

    public static List<BlockPos> getSphere(double radius, Vec3d center) {
        List<BlockPos> list = new ArrayList<>();
        int r = (int) Math.ceil(radius);
        for (int x = -r; x <= r; x++)
            for (int y = -r; y <= r; y++)
                for (int z = -r; z <= r; z++) {
                    BlockPos pos = new BlockPos((int)(center.x + x), (int)(center.y + y), (int)(center.z + z));
                    if (center.distanceTo(Vec3d.ofCenter(pos)) <= radius) list.add(pos);
                }
        return list;
    }

    public static void syncInventory() {
        if (mc.player != null && mc.player.currentScreenHandler != null && mc.getNetworkHandler() != null)
            mc.getNetworkHandler().sendPacket(new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
    }
}
