package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.item.PickaxeItem;
import net.minecraft.util.Hand;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;

import java.util.*;

public class FootBreaker extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgInstantRebreak = settings.createGroup("InstantRebreak联动");
    private final SettingGroup sgRender = settings.createGroup("渲染");

    // 基本设置
    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("范围")
        .description("检测敌人的范围")
        .defaultValue(5.0)
        .min(1.0)
        .max(10.0)
        .sliderRange(1.0, 10.0)
        .build()
    );

    private final Setting<Boolean> burrow = sgGeneral.add(new BoolSetting.Builder()
        .name("地鼠挖掘")
        .description("挖掘敌人脚下的方块")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> face = sgGeneral.add(new BoolSetting.Builder()
        .name("脸部挖掘")
        .description("挖掘敌人脸部的方块")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> down = sgGeneral.add(new BoolSetting.Builder()
        .name("下方挖掘")
        .description("挖掘敌人下方的方块")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> onlyGod = sgGeneral.add(new BoolSetting.Builder()
        .name("仅防爆方块")
        .description("只挖掘防爆方块")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> surround = sgGeneral.add(new BoolSetting.Builder()
        .name("环绕挖掘")
        .description("挖掘敌人周围的环绕方块")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> checkBurrow = sgGeneral.add(new BoolSetting.Builder()
        .name("检查地鼠")
        .description("挖掘环绕前检查目标是否在地鼠中")
        .defaultValue(true)
        .visible(surround::get)
        .build()
    );

    private final Setting<TargetPriority> priority = sgGeneral.add(new EnumSetting.Builder<TargetPriority>()
        .name("目标优先级")
        .description("目标选择优先级")
        .defaultValue(TargetPriority.LOWEST_HEALTH)
        .build()
    );

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("挖掘延迟")
        .description("挖掘方块之间的延迟")
        .defaultValue(2)
        .min(0)
        .max(20)
        .build()
    );

    // InstantRebreak联动设置
    private final Setting<Boolean> useInstantRebreak = sgInstantRebreak.add(new BoolSetting.Builder()
        .name("使用InstantRebreak")
        .description("使用InstantRebreakPlus模块进行秒挖")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoSwitch = sgInstantRebreak.add(new BoolSetting.Builder()
        .name("自动切换镐子")
        .description("自动切换到镐子进行挖掘")
        .defaultValue(true)
        .visible(useInstantRebreak::get)
        .build()
    );

    private final Setting<Boolean> rotate = sgInstantRebreak.add(new BoolSetting.Builder()
        .name("旋转视角")
        .description("挖掘时自动旋转视角")
        .defaultValue(true)
        .visible(useInstantRebreak::get)
        .build()
    );

    private final Setting<Boolean> swingHand = sgInstantRebreak.add(new BoolSetting.Builder()
        .name("挥手动作")
        .description("是否发送挥手动作包")
        .defaultValue(true)
        .visible(useInstantRebreak::get)
        .build()
    );

    private final Setting<Integer> instantDelay = sgInstantRebreak.add(new IntSetting.Builder()
        .name("秒挖延迟")
        .description("InstantRebreak秒挖的延迟")
        .defaultValue(1)
        .min(0)
        .max(20)
        .visible(useInstantRebreak::get)
        .build()
    );

    private final Setting<SwitchMode> switchMode = sgInstantRebreak.add(new EnumSetting.Builder<SwitchMode>()
        .name("切换模式")
        .description("Normal = 正常模式, Silent = 静默快速切换镐")
        .defaultValue(SwitchMode.Silent)
        .visible(useInstantRebreak::get)
        .build()
    );

    // 渲染设置
    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("渲染方块")
        .description("渲染当前挖掘的方块")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("渲染模式")
        .description("方块渲染模式")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("侧面颜色")
        .description("渲染方块侧面颜色")
        .defaultValue(new SettingColor(255, 0, 0, 50))
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("线条颜色")
        .description("渲染方块边框颜色")
        .defaultValue(new SettingColor(255, 0, 0, 255))
        .build()
    );

    // 模块内部状态
    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final List<Block> godBlocks = Arrays.asList(
        Blocks.OBSIDIAN,
        Blocks.CRYING_OBSIDIAN,
        Blocks.RESPAWN_ANCHOR,
        Blocks.ANCIENT_DEBRIS,
        Blocks.NETHERITE_BLOCK,
        Blocks.BEDROCK,
        Blocks.ENDER_CHEST,
        Blocks.ENCHANTING_TABLE,
        Blocks.ANVIL,
        Blocks.CHIPPED_ANVIL,
        Blocks.DAMAGED_ANVIL,
        Blocks.REINFORCED_DEEPSLATE
    );

    private BlockPos currentMinePos = null;
    private PlayerEntity currentTarget = null;
    private int delayCounter = 0;
    private int mineCounter = 0;
    private int instantTickCounter = 0;
    private boolean isFirstMine = true;

    public FootBreaker() {
        super(AddonTemplate.CATEGORY, "自动挖掘", "自动挖掘敌人周围的防爆方块，支持InstantRebreak秒挖");
    }

    public enum TargetPriority {
        LOWEST_HEALTH("最低生命值"),
        HIGHEST_HEALTH("最高生命值"),
        CLOSEST("最近"),
        FARTHEST("最远");

        private final String title;

        TargetPriority(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public enum SwitchMode {
        Normal, Silent
    }

    @EventHandler
    private void onLogin(GameJoinedEvent event) {
        reset();
    }

    @Override
    public void onActivate() {
        reset();
    }

    @Override
    public void onDeactivate() {
        currentMinePos = null;
        currentTarget = null;
    }

    private void reset() {
        currentMinePos = null;
        currentTarget = null;
        delayCounter = 0;
        mineCounter = 0;
        instantTickCounter = 0;
        isFirstMine = true;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        // 延迟控制
        delayCounter++;
        if (delayCounter < delay.get()) return;
        delayCounter = 0;

        // 获取目标
        currentTarget = getTarget();
        if (currentTarget == null) {
            currentMinePos = null;
            return;
        }

        // 寻找需要挖掘的方块
        currentMinePos = findBlockToMine(currentTarget);
        if (currentMinePos == null) return;

        // 使用InstantRebreak技术挖掘方块
        if (useInstantRebreak.get()) {
            mineWithInstantRebreak(currentMinePos);
        } else {
            // 使用普通挖掘
            mineNormally(currentMinePos);
        }

        mineCounter++;
    }

    private PlayerEntity getTarget() {
        List<PlayerEntity> players = new ArrayList<>();

        // 获取所有玩家
        for (PlayerEntity player : mc.world.getPlayers()) {
            if (player == mc.player) continue;
            if (mc.player.distanceTo(player) > range.get()) continue;

            players.add(player);
        }

        if (players.isEmpty()) return null;

        // 按优先级排序
        switch (priority.get()) {
            case LOWEST_HEALTH:
                players.sort(Comparator.comparing(PlayerEntity::getHealth));
                break;
            case HIGHEST_HEALTH:
                players.sort(Comparator.comparing(p -> -p.getHealth()));
                break;
            case CLOSEST:
                players.sort(Comparator.comparing(p -> mc.player.distanceTo(p)));
                break;
            case FARTHEST:
                players.sort(Comparator.comparing(p -> -mc.player.distanceTo(p)));
                break;
        }

        return players.get(0);
    }

    private BlockPos findBlockToMine(PlayerEntity target) {
        BlockPos targetPos = target.getBlockPos();
        List<BlockPos> positions = new ArrayList<>();

        // 添加可能的挖掘位置
        if (down.get()) {
            BlockPos downPos = targetPos.down();
            if (shouldMineBlock(downPos)) {
                positions.add(downPos);
            }
        }

        if (burrow.get()) {
            // 检查目标是否在方块中
            BlockPos[] burrowPositions = {
                targetPos,                      // 脚下
                targetPos.add(0, 1, 0),         // 身体
                targetPos.add(0, 2, 0)          // 头部
            };

            for (BlockPos pos : burrowPositions) {
                if (shouldMineBlock(pos)) {
                    positions.add(pos);
                }
            }
        }

        if (face.get()) {
            BlockPos facePos = targetPos.add(0, 1, 0);  // 脸部位置
            if (shouldMineBlock(facePos)) {
                positions.add(facePos);
            }
        }

        if (surround.get() && (!checkBurrow.get() || isInBurrow(target))) {
            // 环绕位置
            for (Direction direction : Direction.values()) {
                if (direction == Direction.UP || direction == Direction.DOWN) continue;

                BlockPos surroundPos = targetPos.offset(direction);
                if (shouldMineBlock(surroundPos)) {
                    positions.add(surroundPos);
                }
            }
        }

        // 对角位置
        if (surround.get()) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (x == 0 && z == 0) continue;
                    BlockPos pos = targetPos.add(x, 0, z);
                    if (shouldMineBlock(pos)) {
                        positions.add(pos);
                    }
                }
            }
        }

        // 选择最近的位置
        if (!positions.isEmpty()) {
            positions.sort(Comparator.comparing(pos -> mc.player.squaredDistanceTo(Vec3d.ofCenter(pos))));
            return positions.get(0);
        }

        return null;
    }

    private boolean isInBurrow(PlayerEntity player) {
        BlockPos pos = player.getBlockPos();
        BlockState state = mc.world.getBlockState(pos);
        return !state.isAir() && state.getBlock() != Blocks.BEDROCK;
    }

    private boolean shouldMineBlock(BlockPos pos) {
        BlockState state = mc.world.getBlockState(pos);
        if (state.isAir()) return false;

        // 检查是否是防爆方块
        boolean isGodBlock = godBlocks.contains(state.getBlock());

        if (onlyGod.get() && !isGodBlock) return false;

        // 检查是否可以被破坏
        return BlockUtils.canBreak(pos) && mc.player.squaredDistanceTo(Vec3d.ofCenter(pos)) <= range.get() * range.get();
    }

    private void mineWithInstantRebreak(BlockPos pos) {
        if (!BlockUtils.canBreak(pos)) return;

        // 自动切换到镐子
        if (autoSwitch.get()) {
            if (!switchToPickaxe()) {
                return; // 没有镐子，无法挖掘
            }
        }

        // 旋转视角
        if (rotate.get()) {
            rotateToBlock(pos);
        }

        // 获取挖掘方向
        Direction direction = BlockUtils.getDirection(pos);
        if (direction == null) direction = Direction.UP;

        // 检查镐子
        FindItemResult pick = InvUtils.findInHotbar(item -> item.getItem() instanceof PickaxeItem);
        if (!pick.found()) return;

        // 切换到镐（Silent模式支持）
        boolean silent = switchMode.get() == SwitchMode.Silent;
        InvUtils.swap(pick.slot(), silent);

        // InstantRebreak核心逻辑
        if (isFirstMine) {
            // 第一次挖掘，建立服务端状态
            sendStartMiningPacket(pos, direction);
            isFirstMine = false;
        } else {
            // 后续挖掘，使用秒挖
            instantTickCounter++;
            if (instantTickCounter < instantDelay.get()) return;
            instantTickCounter = 0;

            // 发送秒挖包（STOP_DESTROY_BLOCK）
            sendStopMiningPacket(pos, direction);
        }

        // 挥手动画
        if (swingHand.get()) {
            mc.player.swingHand(Hand.MAIN_HAND);
        } else {
            mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));
        }

        // 恢复工具栏（Silent模式）
        if (silent) InvUtils.swapBack();
    }

    private void mineNormally(BlockPos pos) {
        if (!BlockUtils.canBreak(pos)) return;

        // 自动切换到镐子
        if (autoSwitch.get()) {
            if (!switchToPickaxe()) {
                return; // 没有镐子，无法挖掘
            }
        }

        // 旋转视角
        if (rotate.get()) {
            rotateToBlock(pos);
        }

        // 发送挖掘数据包
        Direction direction = BlockUtils.getDirection(pos);
        if (direction == null) direction = Direction.UP;

        // 完整的挖掘流程
        sendStartMiningPacket(pos, direction);
        sendStopMiningPacket(pos, direction);

        // 挥手动画
        if (swingHand.get()) {
            mc.player.swingHand(Hand.MAIN_HAND);
        } else {
            mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));
        }
    }

    private void sendStartMiningPacket(BlockPos pos, Direction direction) {
        mc.player.networkHandler.sendPacket(
            new PlayerActionC2SPacket(
                PlayerActionC2SPacket.Action.START_DESTROY_BLOCK,
                pos,
                direction
            )
        );
    }

    private void sendStopMiningPacket(BlockPos pos, Direction direction) {
        mc.player.networkHandler.sendPacket(
            new PlayerActionC2SPacket(
                PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK,
                pos,
                direction
            )
        );
    }

    private boolean switchToPickaxe() {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).getItem() instanceof PickaxeItem) {
                mc.player.getInventory().selectedSlot = i;
                return true;
            }
        }
        return false; // 没有找到镐子
    }

    private void rotateToBlock(BlockPos pos) {
        // 使用Meteor的Rotations工具类
        if (rotate.get()) {
            double distance = mc.player.getPos().distanceTo(pos.toCenterPos());
            if (distance < 6 && !mc.world.getBlockState(pos).isAir()) {
                Rotations.rotate(Rotations.getYaw(pos), Rotations.getPitch(pos));
            }
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get() || currentMinePos == null) return;

        event.renderer.box(currentMinePos, sideColor.get(), lineColor.get(), shapeMode.get(), 0);

        // 可选：渲染目标玩家
        if (currentTarget != null) {
            // 可以添加目标玩家的渲染
        }
    }

    @Override
    public String getInfoString() {
        if (currentTarget != null) {
            String mode = useInstantRebreak.get() ? "秒挖" : "普通";
            return currentTarget.getName().getString() + " (" + mode + ")";
        }
        return null;
    }
}
