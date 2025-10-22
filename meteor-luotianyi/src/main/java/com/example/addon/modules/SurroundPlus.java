package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import com.example.addon.Utils;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.meteor.KeyEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.mixininterface.IClientPlayerInteractionManager;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.movement.Step;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.network.packet.c2s.play.*;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;

import java.util.*;

public class SurroundPlus extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgPlace = settings.createGroup("放置");
    private final SettingGroup sgCenter = settings.createGroup("居中");
    private final SettingGroup sgCrystal = settings.createGroup("水晶");
    private final SettingGroup sgOther = settings.createGroup("其他");

    // 通用设置
    private final Setting<Boolean> onlyOnGround = sgGeneral.add(new BoolSetting.Builder()
        .name("仅在地面")
        .description("只有在地面时才放置方块。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> disableOnYChange = sgOther.add(new BoolSetting.Builder()
        .name("Y轴变化时禁用")
        .description("Y轴变化时自动关闭模块。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> disableStep = sgOther.add(new BoolSetting.Builder()
        .name("禁用踏步")
        .description("开启围绕时禁用Step模块。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> tolerance = sgGeneral.add(new DoubleSetting.Builder()
        .name("高度容差")
        .description("站在非满方块时的高度容差。")
        .defaultValue(0.25)
        .min(0)
        .sliderMin(0)
        .sliderMax(0.5)
        .build()
    );

    // 放置设置
    private final Setting<PlaceMode> placeMode = sgPlace.add(new EnumSetting.Builder<PlaceMode>()
        .name("放置模式")
        .description("方块的放置方式。")
        .defaultValue(PlaceMode.Normal)
        .build()
    );

    private final Setting<Boolean> placeRangeBypass = sgPlace.add(new BoolSetting.Builder()
        .name("放置范围绕过")
        .description("允许尽可能靠近目标方块进行放置。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> blocksPerTick = sgPlace.add(new IntSetting.Builder()
        .name("每Tick放置数量")
        .description("每个Tick放置多少方块。")
        .defaultValue(1)
        .min(1)
        .noSlider()
        .build()
    );

    private final Setting<List<Block>> blocks = sgPlace.add(new BlockListSetting.Builder()
        .name("放置方块")
        .description("用于围绕的方块类型。")
        .defaultValue(List.of(
            Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN, Blocks.ANCIENT_DEBRIS, Blocks.NETHERITE_BLOCK,
            Blocks.ENDER_CHEST, Blocks.RESPAWN_ANCHOR, Blocks.ENCHANTING_TABLE, Blocks.ANVIL,
            Blocks.CHIPPED_ANVIL, Blocks.DAMAGED_ANVIL
        ))
        .filter(block -> block.getBlastResistance() >= 600.0F)
        .build()
    );

    private final Setting<Integer> replaceDelay = sgPlace.add(new IntSetting.Builder()
        .name("重试延迟")
        .description("方块放置失败后重试的Tick间隔。")
        .defaultValue(2)
        .min(0)
        .sliderMin(0)
        .sliderMax(4)
        .build()
    );

    // 居中设置
    private final Setting<CenterMode> centerMode = sgCenter.add(new EnumSetting.Builder<CenterMode>()
        .name("居中模式")
        .description("模块启动或围绕时何时居中玩家。")
        .defaultValue(CenterMode.OnActivate)
        .build()
    );

    private final Setting<CenterType> centerType = sgCenter.add(new EnumSetting.Builder<CenterType>()
        .name("居中方式")
        .description("如何居中玩家。")
        .defaultValue(CenterType.Fast)
        .visible(() -> centerMode.get() != CenterMode.Never)
        .build()
    );

    private final Setting<Boolean> centerInAir = sgCenter.add(new BoolSetting.Builder()
        .name("空中居中")
        .description("即使在空中也进行居中。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> rangeFromCenter = sgCenter.add(new DoubleSetting.Builder()
        .name("距离中心范围")
        .description("距离中心点超过此值时重新居中。")
        .defaultValue(0.15)
        .min(0)
        .max(0.5)
        .sliderMin(0)
        .sliderMax(0.5)
        .visible(() -> centerMode.get() != CenterMode.Never)
        .build()
    );

    private final Setting<Double> centerSpeed = sgCenter.add(new DoubleSetting.Builder()
        .name("居中速度")
        .description("居中移动的速度。")
        .defaultValue(0.5)
        .min(0)
        .sliderMin(0.25)
        .sliderMax(0.75)
        .visible(() -> centerMode.get() != CenterMode.Never && centerType.get() == CenterType.Smooth)
        .build()
    );

    // 水晶设置
    private final Setting<CrystalBreakMode> crystalBreakMode = sgCrystal.add(new EnumSetting.Builder<CrystalBreakMode>()
        .name("水晶破坏方式")
        .description("如何破坏干扰的水晶。")
        .defaultValue(CrystalBreakMode.Quick)
        .build()
    );

    private final Setting<Integer> attackDelay = sgCrystal.add(new IntSetting.Builder()
        .name("水晶攻击延迟")
        .description("破坏水晶的延迟Tick。")
        .defaultValue(5)
        .min(0)
        .sliderMin(0)
        .sliderMax(10)
        .build()
    );

    private final Setting<CrystalReplaceMode> crystalReplaceMode = sgCrystal.add(new EnumSetting.Builder<CrystalReplaceMode>()
        .name("水晶破坏后替换方块")
        .description("破坏水晶后替换方块的方式。")
        .defaultValue(CrystalReplaceMode.None)
        .build()
    );

    private final Setting<Boolean> keepPositions = sgCrystal.add(new BoolSetting.Builder()
        .name("保留位置")
        .description("保留水晶放置的方块位置用于再次替换。")
        .defaultValue(false)
        .visible(() -> crystalReplaceMode.get() == CrystalReplaceMode.Normal)
        .build()
    );

    // 其他设置
    private final Setting<Keybind> doubleKeybind = sgOther.add(new KeybindSetting.Builder()
        .name("强制双高")
        .description("强制开启双层围绕。")
        .defaultValue(Keybind.fromKey(-1))
        .build()
    );

    private final Setting<Boolean> swapBack = sgOther.add(new BoolSetting.Builder()
        .name("切回原格")
        .description("操作结束后切回之前选择的格子。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> message = sgOther.add(new BoolSetting.Builder()
        .name("消息提示")
        .description("按下Keybind时显示提示信息。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> renderSwing = sgOther.add(new BoolSetting.Builder()
        .name("动画挥手")
        .description("放置方块时显示手部挥动动画。")
        .defaultValue(true)
        .build()
    );

    // 构造器
    public SurroundPlus() {
        super(AddonTemplate.CATEGORY, "更好的包围", "用方块包围自己以防止爆炸伤害。");
    }
    private List<BlockPos> crystals;
    private HashMap<BlockPos, Integer> places;

    private boolean stepWasActive;
    private boolean doubleHeight;

    private int timer;

    // Overrides

    @Override
    public void onActivate() {
        crystals = new ArrayList<>();
        places = new HashMap<>();

        stepWasActive = Modules.get().isActive(Step.class);
        doubleHeight = false;

        timer = 0;

        // Centering

        if ((centerMode.get() == CenterMode.OnActivate || centerMode.get() == CenterMode.Always || centerMode.get() == CenterMode.Incomplete)
            && (centerInAir.get() && !mc.player.isOnGround() || mc.player.isOnGround())) {
            boolean incomplete = centerMode.get() != CenterMode.Incomplete;

            if (!incomplete) {
                Block block = getBlock();

                for (Direction direction : Direction.values()) {
                    if (direction != Direction.UP && direction != Direction.DOWN) {
                        Vec3d position = mc.player.getPos().add(0, tolerance.get(), 0);

                        BlockPos pos = new BlockPos(
                            (int) Math.floor(position.getX()),
                            (int) Math.floor(position.getY()),
                            (int) Math.floor(position.getZ())
                        );

                        pos = pos.offset(direction);

                        if (mc.world.getBlockState(pos).getBlock().getBlastResistance() < 600.0F && canPlace(pos, block == null ? Blocks.OBSIDIAN.getDefaultState() : block.getDefaultState(), mc.world.getBlockState(pos))) {
                            incomplete = true;
                            break;
                        }
                    }
                }
            }

            if (incomplete) {
                center();
            }
        }
    }

    @Override
    public void onDeactivate() {
        if (stepWasActive && disableStep.get()) {
            if (!Modules.get().isActive(Step.class)) {
                Modules.get().get(Step.class).toggle();
            }
        }
    }

    // Game Left Event

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        toggle();
    }

    // Packet Event

    @EventHandler
    private void onReceivePacket(PacketEvent.Receive event) {
        if (event.packet instanceof BlockUpdateS2CPacket packet) {
            int slot = getSlot();
            Block block = getBlock();

            surround(block, slot, packet);

            for (BlockPos pos : new HashSet<>(places.keySet())) {
                if (packet.getPos().equals(pos)) {
                    places.remove(pos);
                }
            }
        }
    }

    // Key Event

    @EventHandler
    private void onKey(KeyEvent event) {
        if (doubleKeybind.get().isPressed()) {
            doubleHeight = !doubleHeight;

            if (message.get()) {
                info(Text.literal("Toggled Double Height ").append(Text.literal(doubleHeight ? "On" : "Off").setStyle(Style.EMPTY.withColor(doubleHeight ? Formatting.GREEN : Formatting.RED))));
            }
        }
    }

    // Main Tick

    @EventHandler
    private void onPreTick(TickEvent.Pre event) {
        if (mc.player.prevY + 0.015 < mc.player.getY() && disableOnYChange.get()) {
            this.toggle();
            return;
        }

        // Timers

        if (timer <= attackDelay.get()) timer++;

        for (BlockPos pos : new HashSet<>(places.keySet())) {
            if (places.get(pos) >= replaceDelay.get()) {
                places.remove(pos);
            } else {
                places.replace(pos, places.get(pos) + 1);
            }
        }

        // Disabling Step

        if (Modules.get().isActive(Step.class) && disableStep.get() && mc.world != null && mc.currentScreen == null) {
            Modules.get().get(Step.class).toggle();
            stepWasActive = true;
        }

        // Item Picking

        int slot = getSlot();
        Block block = getBlock();

        // Centering

        if (centerMode.get() != CenterMode.Never && (centerInAir.get() && !mc.player.isOnGround() || mc.player.isOnGround())) {
            if (centerMode.get() == CenterMode.Always || centerInAir.get() && !mc.player.isOnGround()) {
                center();
            } else if (centerMode.get() == CenterMode.Incomplete && block != null) {
                boolean incomplete = false;

                for (Direction direction : Direction.values()) {
                    if (direction != Direction.UP && direction != Direction.DOWN) {
                        Vec3d position = mc.player.getPos().add(0, tolerance.get(), 0);

                        BlockPos pos = new BlockPos(
                            (int) Math.floor(position.getX()),
                            (int) Math.floor(position.getY()),
                            (int) Math.floor(position.getZ())
                        );

                        pos = pos.offset(direction);

                        if (mc.world.getBlockState(pos).getBlock().getBlastResistance() < 600.0F && canPlace(pos, block.getDefaultState(), mc.world.getBlockState(pos))) {
                            incomplete = true;
                            break;
                        }
                    }
                }

                if (incomplete) {
                    center();
                }
            }
        }

        // Crystal Breaking

        if (crystalBreakMode.get() == CrystalBreakMode.Both || crystalBreakMode.get() == CrystalBreakMode.Normal) {
            for (EndCrystalEntity crystal : getCrystalsAroundSurround()) {
                if (timer >= attackDelay.get()) {
                    BlockPos pos = crystal.getBlockPos();
                    if (crystalReplaceMode.get() != CrystalReplaceMode.None && canPlace(pos, block.getDefaultState(), mc.world.getBlockState(pos))) crystals.add(pos);
                    mc.player.networkHandler.sendPacket(PlayerInteractEntityC2SPacket.attack(crystal, mc.player.isSneaking()));
                    swingHand(Hand.MAIN_HAND);
                    timer = 0;
                } else {
                    break;
                }
            }
        }

        // Checks

        if (onlyOnGround.get() && !mc.player.isOnGround()) {
            return;
        }

        // Default Surround

        surround(block, slot, null);
    }

    // Surround Logic

    private void surround(Block block, int slot, BlockUpdateS2CPacket packet) {
        if (block != null && (slot >= 0 && slot <= 8 || slot == 45)) {
            List<BlockPos> positions = new ArrayList<>();

            for (Direction direction : Direction.values()) {
                if (direction != Direction.UP && direction != Direction.DOWN) {
                    BlockPos pos = new BlockPos(
                        mc.player.getBlockX(),
                        (int) Math.floor(mc.player.getY() + tolerance.get()),
                        mc.player.getBlockZ()
                    ).offset(direction);

                    if (mc.world.getBlockState(pos).getBlock().getBlastResistance() < 600.0F && canPlace(pos, block.getDefaultState(), mc.world.getBlockState(pos))) {
                        positions.add(pos);
                    }

                    if (doubleHeight) {
                        BlockPos position = pos.up();

                        if (packet == null && mc.world.getBlockState(position).getBlock().getBlastResistance() < 600.0F
                            && canPlace(position, block.getDefaultState(), mc.world.getBlockState(position))
                            || packet != null && position.equals(packet.getPos()) && packet.getState().getBlock().getBlastResistance() < 600.0F
                            && canPlace(position, block.getDefaultState(), packet.getState())) {
                            positions.add(position);
                        }
                    }
                }
            }

            if (crystalReplaceMode.get() == CrystalReplaceMode.Normal) {
                for (BlockPos pos : new ArrayList<>(crystals)) {
                    if (mc.world.getBlockState(pos).getBlock().getBlastResistance() < 600.0F && canPlace(pos, block.getDefaultState(), mc.world.getBlockState(pos))) {
                        positions.add(pos);

                        if (!keepPositions.get()) crystals.remove(pos);
                    }
                }
            }

            if (!positions.isEmpty()) {
                int prevSlot = -1;
                if (mc.player.getInventory().selectedSlot != slot && slot != 45) {
                    prevSlot = mc.player.getInventory().selectedSlot;

                    swapTo(slot);
                }

                int blocks = 0;

                for (BlockPos pos : positions) {
                    if (blocks < blocksPerTick.get() && (replaceDelay.get() == 0 || !places.containsKey(pos))) {
                        place(pos, slot);

                        if (replaceDelay.get() > 0) {
                            places.put(pos, 0);
                        }

                        blocks++;
                    }
                }

                if (prevSlot != -1 && swapBack.get()) {
                    swapTo(prevSlot);
                }
            }
        }
    }


    // Utils


    private void place(BlockPos pos, int slot) {
        if (pos != null && (slot >= 0 && slot <= 8 || slot == 45)) {
            if (slot == 45) {
                place(pos, Hand.OFF_HAND, slot);
            } else {
                place(pos, Hand.MAIN_HAND, slot);
            }
        }
    }

    private void place(BlockPos pos, Hand hand, int slot) {
        Direction side = getSide(pos);
        BlockPos neighbour = getNeighbourPos(pos);
        Vec3d hitPos = getHitPos(pos, side);

        boolean sneak = !mc.player.isSneaking() && isClickable(mc.world.getBlockState(neighbour).getBlock());

        if (crystalBreakMode.get() == CrystalBreakMode.Both || crystalBreakMode.get() == CrystalBreakMode.Quick) {
            for (EndCrystalEntity crystal : getCrystalsAroundBlock(pos)) {
                if (timer >= attackDelay.get()) {
                    BlockPos position = crystal.getBlockPos();
                    if (crystalReplaceMode.get() != CrystalReplaceMode.None && canPlace(position, Blocks.OBSIDIAN.getDefaultState(), mc.world.getBlockState(position))) crystals.add(position);
                    mc.player.networkHandler.sendPacket(PlayerInteractEntityC2SPacket.attack(crystal, mc.player.isSneaking()));
                    swingHand(Hand.MAIN_HAND);
                    timer = 0;
                } else {
                    break;
                }
            }

            if (crystalReplaceMode.get() == CrystalReplaceMode.Bypass) {
                for (BlockPos position : crystals) {
                    if (replaceDelay.get() == 0 || !places.containsKey(position)) {
                        place(position, slot);

                        if (replaceDelay.get() > 0) {
                            places.put(position, 0);
                        }
                    }
                }
            }
        }

        place(new BlockHitResult(hitPos, side, neighbour, false), hand, sneak);
    }

    // Placing

    private void place(BlockHitResult result, Hand hand, boolean sneak) {
        if (hand != null && result != null) {
            if (sneak) {
                mc.getNetworkHandler().sendPacket(new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY));
            }

            if (placeMode.get() == PlaceMode.Packet) {
                mc.interactionManager.hasExperienceBar();
            } else {
                mc.interactionManager.interactBlock(mc.player, hand, result);
            }

            swingHand(hand);

            if (sneak) {
                mc.getNetworkHandler().sendPacket(new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY));
            }
        }
    }

    private boolean isClickable(Block block) {
        return block instanceof CraftingTableBlock || block instanceof AnvilBlock || block instanceof ButtonBlock || block instanceof AbstractPressurePlateBlock || block instanceof BlockWithEntity || block instanceof BedBlock || block instanceof FenceGateBlock || block instanceof DoorBlock || block instanceof NoteBlock || block instanceof TrapdoorBlock;
    }

    private Direction getSide(BlockPos pos) {
        Direction side = getPlaceSide(pos);

        return side == null ? (mc.player.getEyeY() > pos.getY() + 0.5 ? Direction.UP : Direction.DOWN) : side;
    }

    private Direction getPlaceSide(BlockPos pos) {
        List<Direction> sides = new ArrayList<>();

        for (Direction side : Direction.values()) {
            BlockState state = mc.world.getBlockState(pos.offset(side));

            if (!state.isReplaceable() && state.getFluidState().isEmpty()) {
                sides.add(side.getOpposite());
            }
        }

        if (sides.size() == 1) {
            return sides.get(0);
        } else if (!sides.isEmpty()) {
            sides.sort(Comparator.comparingDouble(side -> Utils.distance(mc.player.getPos(), Vec3d.ofCenter(pos.offset(side)))));

            return sides.get(0);
        }

        return null;
    }

    private BlockPos getNeighbourPos(BlockPos pos) {
        BlockPos neighbour;
        Direction side = getPlaceSide(pos);

        if (side == null) {
            neighbour = pos;
        } else {
            neighbour = pos.offset(side.getOpposite());
        }

        return neighbour;
    }

    private Vec3d getHitPos(BlockPos pos, Direction side) {
        Vec3d hitPos = new Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);

        if (side != null) {
            Direction opposite = side.getOpposite();

            if (!placeRangeBypass.get()) {
                hitPos = hitPos.add(
                    opposite.getOffsetX() == 0 ? 0 : (opposite.getOffsetX() > 0 ? 0.5 : -0.5),
                    opposite.getOffsetY() == 0 ? 0 : (opposite.getOffsetY() > 0 ? 0.5 : -0.5),
                    opposite.getOffsetZ() == 0 ? 0 : (opposite.getOffsetZ() > 0 ? 0.5 : -0.5)
                );
            } else {
                Vec3d target = mc.player.getEyePos();
                VoxelShape shape = mc.world.getBlockState(pos).getOutlineShape(mc.world, pos);

                if (shape != null && !shape.isEmpty()) {
                    Box box = new Box(
                        pos.getX() + (opposite == Direction.EAST ? shape.getMax(Direction.Axis.X) : shape.getMin(Direction.Axis.X)),
                        pos.getY() + (opposite == Direction.UP ? shape.getMax(Direction.Axis.Y) : shape.getMin(Direction.Axis.Y)),
                        pos.getZ() + (opposite == Direction.SOUTH ? shape.getMax(Direction.Axis.Z) : shape.getMin(Direction.Axis.Z)),
                        pos.getX() + (opposite != Direction.WEST ? shape.getMax(Direction.Axis.X) : shape.getMin(Direction.Axis.X)),
                        pos.getY() + (opposite != Direction.DOWN ? shape.getMax(Direction.Axis.Y) : shape.getMin(Direction.Axis.Y)),
                        pos.getZ() + (opposite != Direction.NORTH ? shape.getMax(Direction.Axis.Z) : shape.getMin(Direction.Axis.Z))
                    );

                    double x = MathHelper.clamp(target.getX(), box.minX, box.maxX);
                    double y = MathHelper.clamp(target.getY(), box.minY, box.maxY);
                    double z = MathHelper.clamp(target.getZ(), box.minZ, box.maxZ);

                    hitPos = new Vec3d(x, y, z);
                } else {
                    Box box = new Box(
                        pos.getX() + (opposite == Direction.EAST ? 1.0 : 0.0),
                        pos.getY() + (opposite == Direction.UP ? 1.0 : 0.0),
                        pos.getZ() + (opposite == Direction.SOUTH ? 1.0 : 0.0),
                        pos.getX() + (opposite != Direction.WEST ? 1.0 : 0.0),
                        pos.getY() + (opposite != Direction.DOWN ? 1.0 : 0.0),
                        pos.getZ() + (opposite != Direction.NORTH ? 1.0 : 0.0)
                    );

                    double x = MathHelper.clamp(target.getX(), box.minX, box.maxX);
                    double y = MathHelper.clamp(target.getY(), box.minY, box.maxY);
                    double z = MathHelper.clamp(target.getZ(), box.minZ, box.maxZ);

                    hitPos = new Vec3d(x, y, z);
                }
            }
        }

        return hitPos;
    }

    private boolean canPlace(BlockPos pos, BlockState state, BlockState original) {
        if (pos == null || mc.world == null || !World.isValid(pos) || original != null && !original.isReplaceable()) return false;
        return mc.world.getWorldBorder().contains(pos) && canPlace(pos, state);
    }

    private boolean canPlace(BlockPos pos, BlockState state) {
        VoxelShape shape = state.getCollisionShape(mc.world, pos, ShapeContext.absent());
        return shape.isEmpty() || mc.world.doesNotIntersectEntities(null, shape.offset(pos.getX(), pos.getY(), pos.getZ()));
    }

    // Other

    private int getSlot() {
        int slot = -1;

        for (Block block : blocks.get()) {
            if (mc.player.getMainHandStack().getItem() instanceof BlockItem item && block.asItem().equals(item)) {
                slot = mc.player.getInventory().selectedSlot;
            } else if (mc.player.getOffHandStack().getItem() instanceof BlockItem item && block.asItem().equals(item)) {
                slot = 45;
            } else {
                for (int i = 0; i <= 8; i++) {
                    if (mc.player.getInventory().getStack(i).getItem() instanceof BlockItem item && block.asItem().equals(item)) {
                        slot = i;
                        break;
                    }
                }
            }

            if (slot != -1) break;
        }

        return slot;
    }

    private Block getBlock() {
        Block block = null;

        for (Block stack : blocks.get()) {
            if (mc.player.getMainHandStack().getItem() instanceof BlockItem item && stack.asItem().equals(item)) {
                block = item.getBlock();
            } else if (mc.player.getOffHandStack().getItem() instanceof BlockItem item && stack.asItem().equals(item)) {
                block = item.getBlock();
            } else {
                for (int i = 0; i <= 8; i++) {
                    if (mc.player.getInventory().getStack(i).getItem() instanceof BlockItem item && stack.asItem().equals(item)) {
                        block = item.getBlock();
                        break;
                    }
                }
            }

            if (block != null) break;
        }

        return block;
    }

    private Direction getOppositePlaceSide(BlockPos pos) {
        for (Direction direction : Direction.values()) {
            if (direction != Direction.UP && direction != Direction.DOWN) {
                BlockPos position = new BlockPos(
                    mc.player.getBlockX(),
                    (int) Math.floor(mc.player.getY() + tolerance.get()),
                    mc.player.getBlockZ()
                );

                if (position.offset(direction).equals(pos)) {
                    return direction;
                }
            }
        }

        return null;
    }

    private List<EndCrystalEntity> getCrystalsAroundBlock(BlockPos pos) {
        List<EndCrystalEntity> crystals = new ArrayList<>();

        for (Entity entity : mc.world.getEntities()) {
            if (entity instanceof EndCrystalEntity crystal) {
                for (BlockPos position : possibles) {
                    if (pos.add(position).equals(crystal.getBlockPos()) || pos.add(position).down().equals(crystal.getBlockPos())) {
                        crystals.add(crystal);
                        break;
                    }
                }
            }
        }

        return crystals;
    }

    private List<EndCrystalEntity> getCrystalsAroundSurround() {
        List<EndCrystalEntity> crystals = new ArrayList<>();

        for (Entity entity : mc.world.getEntities()) {
            if (entity instanceof EndCrystalEntity crystal) {
                for (Direction direction : Direction.values()) {
                    if (direction != Direction.UP && direction != Direction.DOWN) {
                        BlockPos pos = new BlockPos(
                            mc.player.getBlockX(),
                            (int) Math.floor(mc.player.getY() + tolerance.get()),
                            mc.player.getBlockZ()
                        ).offset(direction);

                        for (BlockPos position : possibles) {
                            if (pos.add(position).equals(crystal.getBlockPos()) || pos.add(position).down().equals(crystal.getBlockPos())) {
                                crystals.add(crystal);
                                break;
                            }
                        }
                    }
                }
            }
        }

        return crystals;
    }

    private void swingHand(Hand hand) {
        if (renderSwing.get()) {
            mc.player.swingHand(hand);
        } else {
            mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(hand));
        }
    }

    private void swapTo(int slot) {
        if (slot >= 0 && slot <= 8) {
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
            mc.player.getInventory().selectedSlot = slot;
            ((IClientPlayerInteractionManager) mc.interactionManager).meteor$syncSelected();
        }
    }

    // Centering

    private void center() {
        Vec3d pos = new Vec3d(
            mc.player.getBlockX() + 0.5D,
            mc.player.getY(),
            mc.player.getBlockZ() + 0.5D
        );

        if (rangeFromCenter.get() == 0 || Utils.distance(mc.player.getPos(), pos) >= rangeFromCenter.get()) {
            switch (centerType.get()) {
                case TP -> {
                    mc.getNetworkHandler().sendPacket(
                        new PlayerMoveC2SPacket.PositionAndOnGround(
                            pos.getX(),
                            mc.player.getY(),
                            pos.getZ(),
                            mc.player.isOnGround()
                        )
                    );

                    mc.player.updatePosition(pos.getX(), mc.player.getY(), pos.getZ());
                }

                case Fast -> {
                    mc.getNetworkHandler().sendPacket(
                        new PlayerMoveC2SPacket.PositionAndOnGround(
                            mc.player.getX() + (pos.getX() - mc.player.getX()) / 2,
                            mc.player.getY(),
                            mc.player.getZ() + (pos.getZ() - mc.player.getZ()) / 2,
                            mc.player.isOnGround()
                        )
                    );

                    mc.getNetworkHandler().sendPacket(
                        new PlayerMoveC2SPacket.PositionAndOnGround(
                            pos.getX(),
                            mc.player.getY(),
                            pos.getZ(),
                            mc.player.isOnGround()
                        )
                    );

                    mc.player.updatePosition(pos.getX(), mc.player.getY(), pos.getZ());
                }

                case Smooth -> {
                    double deltaX = clamp(pos.getX() - mc.player.getX(), -0.05, 0.05);
                    double deltaZ = clamp(pos.getX() - mc.player.getZ(), -0.05, 0.05);

                    double speed = centerSpeed.get() + 1.0D;

                    double x = deltaX * speed;
                    double z = deltaZ * speed;

                    mc.player.setVelocity(x, mc.player.getVelocity().y, z);
                }
            }
        }
    }

    private double clamp(double value, double min, double max) {
        if (value < min) return min;
        return Math.min(value, max);
    }

    // Constants

    private final List<BlockPos> possibles = new ArrayList<>() {{
        add(new BlockPos(0, 0, 0));
        add(new BlockPos(1, 0, 0));
        add(new BlockPos(-1, 0, 0));
        add(new BlockPos(0, 0, 1));
        add(new BlockPos(0, 0, -1));
        add(new BlockPos(1, 0, 1));
        add(new BlockPos(-1, 0, -1));
        add(new BlockPos(-1, 0, 1));
        add(new BlockPos(1, 0, -1));
    }};

    // Enums

    public enum PlaceMode {
        Normal,
        Packet
    }

    public enum StabilizeType {
        None,
        Wait
    }

    public enum CenterMode {
        Never,
        OnActivate,
        Always,
        Incomplete
    }

    public enum CenterType {
        Normal,
        Smooth,
        Fast,
        TP
    }

    public enum CrystalBreakMode {
        None,
        Quick,
        Normal,
        Both
    }

    public enum CrystalReplaceMode {
        None,
        Bypass,
        Normal
    }
}
