package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.entity.SortPriority;
import meteordevelopment.meteorclient.utils.entity.TargetUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;

import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.shape.VoxelShape;

import java.util.ArrayList;
import java.util.List;

public class EnemyBlockChecker extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> maxDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("最大检测距离")
        .description("检测敌人是否卡入方块的最大距离")
        .defaultValue(20.0)
        .min(1.0)
        .sliderMax(100.0)
        .build()
    );

    private final Setting<Boolean> chatNotify = sgGeneral.add(new BoolSetting.Builder()
        .name("聊天提示")
        .description("敌人卡入时是否在聊天框显示提示")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> renderHighlight = sgGeneral.add(new BoolSetting.Builder()
        .name("渲染高亮")
        .description("是否在世界中高亮显示卡入的方块")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgGeneral.add(new ColorSetting.Builder()
        .name("填充颜色")
        .description("卡入方块填充颜色")
        .defaultValue(new SettingColor(225, 0, 0, 75))
        .build()
    );

    private final Setting<SettingColor> lineColor = sgGeneral.add(new ColorSetting.Builder()
        .name("边框颜色")
        .description("卡入方块边框颜色")
        .defaultValue(new SettingColor(225, 0, 0, 255))
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgGeneral.add(new EnumSetting.Builder<ShapeMode>()
        .name("渲染形状")
        .description("渲染模式（边框、填充或两者）")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private PlayerEntity target;
    private final List<BlockPos> stuckBlocks = new ArrayList<>();

    public EnemyBlockChecker() {
        super(AddonTemplate.CATEGORY,  "卡入渲染", "检测敌人是否卡入方块，并提示与渲染");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        stuckBlocks.clear();
        target = TargetUtils.getPlayerTarget(maxDistance.get(), SortPriority.LowestDistance);

        if (target == null || !target.isAlive()) return;

        Box hitBox = target.getBoundingBox();
        BlockPos min = new BlockPos((int) Math.floor(hitBox.minX), (int) Math.floor(hitBox.minY), (int) Math.floor(hitBox.minZ));
        BlockPos max = new BlockPos((int) Math.floor(hitBox.maxX), (int) Math.floor(hitBox.maxY), (int) Math.floor(hitBox.maxZ));

        int minX = min.getX(), minY = min.getY(), minZ = min.getZ();
        int maxX = max.getX(), maxY = max.getY(), maxZ = max.getZ();

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState state = target.getEntityWorld().getBlockState(pos);
                    // 版本兼容：使用 isSolid() 替代 getMaterial().blocksMovement()
                    if (state.isAir() || !state.isSolid()) continue;

                    VoxelShape shape = state.getCollisionShape(target.getEntityWorld(), pos);
                    if (shape.isEmpty()) continue;

                    for (Box box : shape.getBoundingBoxes()) {
                        if (hitBox.intersects(box.offset(pos.getX(), pos.getY(), pos.getZ()))) {
                            stuckBlocks.add(pos);
                            if (chatNotify.get()) {
                                String blockName = state.getBlock().getName().getString();
                                info("§c敌人 §f%s §c卡入方块：§e%s".formatted(target.getName().getString(), blockName));
                            }
                            break;
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!renderHighlight.get() || stuckBlocks.isEmpty()) return;

        for (BlockPos pos : stuckBlocks) {
            event.renderer.box(pos, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
        }
    }
}
