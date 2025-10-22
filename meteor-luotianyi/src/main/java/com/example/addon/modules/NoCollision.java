package com.example.addon.modules; // ← 请根据你的插件包名修改

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.CollisionShapeEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.block.Block;
import net.minecraft.util.shape.VoxelShapes;

import java.util.List;

public class NoCollision extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // 设置项：方块列表

    private final Setting<List<Block>> blocks = sgGeneral.add(new BlockListSetting.Builder()
        .name("方块列表")
        .description("你希望移除碰撞体积的方块。")
        .defaultValue(List.of())
        .build()
    );

    // 设置项：列表模式（白名单 / 黑名单）

    private final Setting<ListMode> blockFilter = sgGeneral.add(new EnumSetting.Builder<ListMode>()
        .name("列表模式")
        .description("如何使用方块列表：白名单或黑名单。")
        .defaultValue(ListMode.Whitelist)
        .build()
    );

    // 设置项：世界边界碰撞

    private final Setting<Boolean> borderCollision = sgGeneral.add(new BoolSetting.Builder()
        .name("移除世界边界碰撞")
        .description("允许你穿过世界边界。")
        .defaultValue(true)
        .build()
    );

    // 构造函数：设置模块分类、名称、描述

    public NoCollision() {
        super(AddonTemplate.CATEGORY, "无碰撞", "客户端移除指定方块和世界边界的碰撞体积。");
    }

    // 碰撞事件处理：移除指定方块的碰撞体积

    @EventHandler(priority = EventPriority.LOWEST + 25)
    private void onCollisionShape(CollisionShapeEvent event) {
        if (validBlock(event.state.getBlock())) event.shape = VoxelShapes.empty();
    }

    // 工具方法：判断方块是否符合过滤条件

    private boolean validBlock(Block block) {
        if (blockFilter.get() == ListMode.Blacklist && blocks.get().contains(block)) return false;
        else return blockFilter.get() != ListMode.Whitelist || blocks.get().contains(block);
    }

    // 获取器：是否移除世界边界碰撞

    public boolean shouldCancelBorderCollision() {
        return borderCollision.get();
    }

    // 枚举：列表模式

    public enum ListMode {
        Whitelist,
        Blacklist
    }

    }
