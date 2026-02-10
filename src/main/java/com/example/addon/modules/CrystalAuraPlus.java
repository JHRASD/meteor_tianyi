/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import com.google.common.util.concurrent.AtomicDouble;
import it.unimi.dsi.fastutil.ints.*;
import meteordevelopment.meteorclient.events.entity.EntityAddedEvent;
import meteordevelopment.meteorclient.events.entity.EntityRemovedEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.mixininterface.IBox;
import meteordevelopment.meteorclient.mixininterface.IRaycastContext;
import meteordevelopment.meteorclient.mixininterface.IVec3d;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.combat.BedAura;
import meteordevelopment.meteorclient.utils.entity.DamageUtils;
import meteordevelopment.meteorclient.utils.entity.EntityUtils;
import meteordevelopment.meteorclient.utils.entity.Target;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.meteorclient.utils.render.NametagUtils;
import meteordevelopment.meteorclient.utils.render.RenderUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.BlockIterator;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.network.packet.c2s.play.*;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;
import org.joml.Vector3d;


import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class CrystalAuraPlus extends Module {
    // 设置分
    private final SettingGroup sgGeneral = settings.getDefaultGroup();       // 通用设置
    private final SettingGroup sgSwitch = settings.createGroup("切换");
    private final SettingGroup sgPlace = settings.createGroup("放置");
    private final SettingGroup sgFacePlace = settings.createGroup("压脸");
    private final SettingGroup sgBreak = settings.createGroup("引爆");
    private final SettingGroup sgPause = settings.createGroup("暂停");
    private final SettingGroup sgRender = settings.createGroup("渲染");

// ---------------------- 通用设置 General ----------------------

    // 可锁定目标的最大距离
    private final Setting<Double> targetRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("目标范围")
        .description("可锁定目标玩家的最大距离。")
        .defaultValue(10)
        .min(0)
        .sliderMax(16)
        .build()
    );

    // 是否预测目标移动
    private final Setting<Boolean> predictMovement = sgGeneral.add(new BoolSetting.Builder()
        .name("预测移动")
        .description("是否预测目标玩家的移动位置以优化水晶放置。")
        .defaultValue(false)
        .build()
    );

    // 最小伤害阈值：低于此数值不考虑引爆
    private final Setting<Double> minDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("最小伤害")
        .description("至少能对目标造成的伤害，低于该数值的晶体将被忽略。")
        .defaultValue(6)
        .min(0)
        .build()
    );

    // 最大自伤：避免自爆
    private final Setting<Double> maxDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("最大自伤")
        .description("晶体造成的自伤不得高于此阈值。")
        .defaultValue(6)
        .range(0, 36)
        .sliderMax(36)
        .build()
    );

    // 防止自杀：启用后若晶体可能造成致死伤害将不执行引爆
    private final Setting<Boolean> antiSuicide = sgGeneral.add(new BoolSetting.Builder()
        .name("防止自杀")
        .description("若晶体可能杀死你，则不放置或引爆。")
        .defaultValue(true)
        .build()
    );

    // 忽略裸装玩家
    private final Setting<Boolean> ignoreNakeds = sgGeneral.add(new BoolSetting.Builder()
        .name("忽略裸装")
        .description("是否忽略未装备任何物品的玩家。")
        .defaultValue(false)
        .build()
    );

    // 是否在放置/引爆水晶时旋转朝向目标位置（服务端侧）
    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("自动旋转")
        .description("是否在放置和引爆时旋转朝向目标水晶位置（发送服务端视角）。")
        .defaultValue(true)
        .build()
    );

    // Yaw 步进模式：用于控制每 Tick 最多旋转角度
    private final Setting<YawStepMode> yawStepMode = sgGeneral.add(new EnumSetting.Builder<YawStepMode>()
        .name("视角步进模式")
        .description("指定何时启用 Yaw 步进旋转控制（限制一次性旋转角度）。")
        .defaultValue(YawStepMode.Break)
        .visible(rotate::get)
        .build()
    );

    // 单 Tick 内最大旋转角度限制
    private final Setting<Double> yawSteps = sgGeneral.add(new DoubleSetting.Builder()
        .name("最大旋转角度")
        .description("每 Tick 内最多允许旋转的角度数（度）。")
        .defaultValue(180)
        .range(1, 180)
        .visible(rotate::get)
        .build()
    );

    // 可被识别为目标的实体类型（默认：玩家、Warden、Wither）
    private final Setting<Set<EntityType<?>>> entities = sgGeneral.add(new EntityTypeListSetting.Builder()
        .name("攻击实体类型")
        .description("选择哪些类型的实体可以成为目标。")
        .onlyAttackable()
        .defaultValue(EntityType.PLAYER, EntityType.WARDEN, EntityType.WITHER)
        .build()
    );


    // Switch
// 自动切换水晶：在锁定目标后是否自动切换至快捷栏中的末影水晶
    private final Setting<AutoSwitchMode> autoSwitch = sgSwitch.add(new EnumSetting.Builder<AutoSwitchMode>()
        .name("自动切换")
        .description("锁定目标后是否自动切换至快捷栏中的水晶。")
        .defaultValue(AutoSwitchMode.Normal)
        .build()
    );

    // 切换到水晶后延迟多少 Tick 才可进行引爆
    private final Setting<Integer> switchDelay = sgSwitch.add(new IntSetting.Builder()
        .name("切换延迟")
        .description("切换物品后，等待多少 Tick 才能引爆水晶。")
        .defaultValue(0)
        .min(0)
        .build()
    );

    // 如果你正手持金苹果则不执行自动切换
    private final Setting<Boolean> noGapSwitch = sgSwitch.add(new BoolSetting.Builder()
        .name("金苹果时不切换")
        .description("当你正在持有金苹果时不会自动切换物品。")
        .defaultValue(true)
        .visible(() -> autoSwitch.get() == AutoSwitchMode.Normal)
        .build()
    );

    // 如果你正手持弓则不执行自动切换
    private final Setting<Boolean> noBowSwitch = sgSwitch.add(new BoolSetting.Builder()
        .name("弓箭时不切换")
        .description("当你正在持有弓时不会自动切换物品。")
        .defaultValue(true)
        .build()
    );

    // 处于虚弱效果时自动切换至工具进行引爆
    private final Setting<Boolean> antiWeakness = sgSwitch.add(new BoolSetting.Builder()
        .name("虚弱时自动切工具")
        .description("处于虚弱效果时自动切换至可引爆水晶的工具。")
        .defaultValue(true)
        .build()
    );

    // Place
// 是否启用放置水晶功能
    private final Setting<Boolean> doPlace = sgPlace.add(new BoolSetting.Builder()
        .name("启用放置")
        .description("是否主动放置水晶进行攻击。")
        .defaultValue(true)
        .build()
    );

    // 放置延迟：每次晶体被引爆后等待多少 Tick 再放置下一个
    public final Setting<Integer> placeDelay = sgPlace.add(new IntSetting.Builder()
        .name("放置延迟")
        .description("晶体被引爆后等待多少 Tick 再放置下一个。")
        .defaultValue(0)
        .min(0)
        .sliderMax(20)
        .build()
    );

    // 正常放置范围（无遮挡时）
    private final Setting<Double> placeRange = sgPlace.add(new DoubleSetting.Builder()
        .name("放置范围")
        .description("正常视线内的水晶放置范围。")
        .defaultValue(4.5)
        .min(0)
        .sliderMax(6)
        .build()
    );

    // 墙后放置范围（有方块阻挡时）
    private final Setting<Double> placeWallsRange = sgPlace.add(new DoubleSetting.Builder()
        .name("墙后放置范围")
        .description("当视线被墙阻挡时的最大放置距离。")
        .defaultValue(4.5)
        .min(0)
        .sliderMax(6)
        .build()
    );

    // 使用 1.12 放置逻辑（位置判断方式不同）
    private final Setting<Boolean> placement112 = sgPlace.add(new BoolSetting.Builder()
        .name("1.12放置方式")
        .description("使用 1.12 版本的水晶放置逻辑（可能影响兼容性）。")
        .defaultValue(false)
        .build()
    );

    // 如果没有找到方块位置，是否放置支撑方块
    private final Setting<SupportMode> support = sgPlace.add(new EnumSetting.Builder<SupportMode>()
        .name("支撑方块")
        .description("如果找不到可以放置的位置，将在空中放置支撑方块。")
        .defaultValue(SupportMode.Disabled)
        .build()
    );

    // 放置支撑方块后的等待时间
    private final Setting<Integer> supportDelay = sgPlace.add(new IntSetting.Builder()
        .name("支撑延迟")
        .description("放置支撑方块后的 Tick 延迟。")
        .defaultValue(1)
        .min(0)
        .visible(() -> support.get() != SupportMode.Disabled)
        .build()
    );

    // Face place
// 启用压脸机制：当目标低血或低耐久时强制放水晶在脸上
    private final Setting<Boolean> facePlace = sgFacePlace.add(new BoolSetting.Builder()
        .name("启用压脸")
        .description("当目标血量或护甲耐久低于阈值时执行 face-place。")
        .defaultValue(true)
        .build()
    );

    // 血量阈值：低于该值开始压脸
    private final Setting<Double> facePlaceHealth = sgFacePlace.add(new DoubleSetting.Builder()
        .name("压脸血量")
        .description("目标血量低于此值时触发压脸。")
        .defaultValue(8)
        .min(1)
        .sliderMin(1)
        .sliderMax(36)
        .visible(facePlace::get)
        .build()
    );

    // 护甲耐久阈值（百分比）：低于该耐久百分比触发压脸
    private final Setting<Double> facePlaceDurability = sgFacePlace.add(new DoubleSetting.Builder()
        .name("压脸耐久")
        .description("目标任一护甲部位的耐久低于该百分比时开始压脸。")
        .defaultValue(2)
        .min(1)
        .sliderMin(1)
        .sliderMax(100)
        .visible(facePlace::get)
        .build()
    );

    // 如果敌人缺失某个护甲部位则自动触发压脸
    private final Setting<Boolean> facePlaceArmor = sgFacePlace.add(new BoolSetting.Builder()
        .name("缺少护甲触发")
        .description("当目标缺失任意护甲部件时自动启用压脸。")
        .defaultValue(false)
        .visible(facePlace::get)
        .build()
    );

    // 强制压脸快捷键绑定
    private final Setting<Keybind> forceFacePlace = sgFacePlace.add(new KeybindSetting.Builder()
        .name("强制压脸按键")
        .description("按住此按键时始终强制压脸。")
        .defaultValue(Keybind.none())
        .build()
    );

    // Break
// 启用晶体爆破行为
    private final Setting<Boolean> doBreak = sgBreak.add(new BoolSetting.Builder()
        .name("引爆晶体")
        .description("是否执行水晶引爆行为。")
        .defaultValue(true)
        .build()
    );

    // 放置后延迟多少 Tick 引爆
    private final Setting<Integer> breakDelay = sgBreak.add(new IntSetting.Builder()
        .name("爆破延迟")
        .description("放置后等待多少 Tick 再引爆晶体。")
        .defaultValue(0)
        .min(0)
        .sliderMax(20)
        .build()
    );

    // 智能延迟：目标未受伤害则不引爆
    private final Setting<Boolean> smartDelay = sgBreak.add(new BoolSetting.Builder()
        .name("智能延迟")
        .description("仅在目标能受到伤害时才引爆晶体。")
        .defaultValue(false)
        .build()
    );

    // 引爆范围（无遮挡）
    private final Setting<Double> breakRange = sgBreak.add(new DoubleSetting.Builder()
        .name("爆破范围")
        .description("可引爆晶体的最大距离（无遮挡）。")
        .defaultValue(4.5)
        .min(0)
        .sliderMax(6)
        .build()
    );

    // 引爆范围（有墙体遮挡）
    private final Setting<Double> breakWallsRange = sgBreak.add(new DoubleSetting.Builder()
        .name("墙后爆破范围")
        .description("当晶体被墙体遮挡时的最大爆破距离。")
        .defaultValue(4.5)
        .min(0)
        .sliderMax(6)
        .build()
    );

    // 是否仅引爆自己放置的晶体
    private final Setting<Boolean> onlyBreakOwn = sgBreak.add(new BoolSetting.Builder()
        .name("仅引爆自身晶体")
        .description("是否只引爆自己放置的水晶。")
        .defaultValue(false)
        .build()
    );

    // 尝试命中同一颗晶体的最大次数
    private final Setting<Integer> breakAttempts = sgBreak.add(new IntSetting.Builder()
        .name("爆破尝试次数")
        .description("最多攻击晶体多少次，超过后放弃该晶体。")
        .defaultValue(2)
        .sliderMin(1)
        .sliderMax(5)
        .build()
    );

    // 晶体存在的最小 Tick 数才会引爆（用于绕过服务器延迟）
    private final Setting<Integer> ticksExisted = sgBreak.add(new IntSetting.Builder()
        .name("晶体存在时间")
        .description("晶体生成后需存在多少 Tick 才能被攻击。")
        .defaultValue(0)
        .min(0)
        .build()
    );

    // 每秒最多攻击次数（频率）
    private final Setting<Integer> attackFrequency = sgBreak.add(new IntSetting.Builder()
        .name("最大攻击频率")
        .description("每秒最多攻击晶体的次数。")
        .defaultValue(25)
        .min(1)
        .sliderRange(1, 30)
        .build()
    );

    // 快速引爆模式：忽略 breakDelay，晶体生成即引爆
    private final Setting<Boolean> fastBreak = sgBreak.add(new BoolSetting.Builder()
        .name("快速引爆")
        .description("是否在晶体生成时立即尝试引爆，无视爆破延迟。")
        .defaultValue(true)
        .build()
    );

    // Pause

    // 使用物品（例如吃药水、投掷）时暂停哪些操作
    public final Setting<PauseMode> pauseOnUse = sgPause.add(new EnumSetting.Builder<PauseMode>()
        .name("使用物品时暂停")
        .description("在使用物品时暂停哪些流程（放置 / 引爆 / 两者）。")
        .defaultValue(PauseMode.Place)
        .build()
    );

    // 挖掘方块时暂停哪些流程
    public final Setting<PauseMode> pauseOnMine = sgPause.add(new EnumSetting.Builder<PauseMode>()
        .name("挖掘时暂停")
        .description("在挖掘方块时暂停哪些流程。")
        .defaultValue(PauseMode.None)
        .build()
    );

    // 服务器掉帧或延迟卡顿时是否暂停执行
    private final Setting<Boolean> pauseOnLag = sgPause.add(new BoolSetting.Builder()
        .name("掉帧时暂停")
        .description("服务器未响应时是否暂停水晶相关操作。")
        .defaultValue(true)
        .build()
    );

    // 指定模块激活时暂停 CrystalAura（例如 BedAura）
    public final Setting<List<Module>> pauseModules = sgPause.add(new ModuleListSetting.Builder()
        .name("模块冲突暂停")
        .description("当这些模块激活时自动暂停本模块。")
        .defaultValue(BedAura.class)
        .build()
    );

    // 血量低于该值时暂停模块运行
    public final Setting<Double> pauseHealth = sgPause.add(new DoubleSetting.Builder()
        .name("低血暂停")
        .description("当你血量低于该值时，自动暂停水晶操作。")
        .defaultValue(5)
        .range(0, 36)
        .sliderRange(0, 36)
        .build()
    );


    // Render
// 挥手方式（仅客户端侧动画）
    public final Setting<SwingMode> swingMode = sgRender.add(new EnumSetting.Builder<SwingMode>()
        .name("挥手方式")
        .description("放置水晶时的客户端挥手动画类型。")
        .defaultValue(SwingMode.Both)
        .build()
    );

    // 渲染模式：控制水晶位置提示的表现方式
    private final Setting<RenderMode> renderMode = sgRender.add(new EnumSetting.Builder<RenderMode>()
        .name("渲染模式")
        .description("渲染提示的表现形式。")
        .defaultValue(RenderMode.Normal)
        .build()
    );

    // 是否渲染放置位置提示框
    private final Setting<Boolean> renderPlace = sgRender.add(new BoolSetting.Builder()
        .name("渲染放置位置")
        .description("是否在放置水晶的位置渲染方块覆盖提示框。")
        .defaultValue(true)
        .visible(() -> renderMode.get() == RenderMode.Normal)
        .build()
    );

    // 放置位置渲染持续时间
    private final Setting<Integer> placeRenderTime = sgRender.add(new IntSetting.Builder()
        .name("放置渲染时长")
        .description("放置位置渲染持续多少 Tick。")
        .defaultValue(10)
        .min(0)
        .sliderMax(20)
        .visible(() -> renderMode.get() == RenderMode.Normal && renderPlace.get())
        .build()
    );

    // 是否渲染引爆位置提示框
    private final Setting<Boolean> renderBreak = sgRender.add(new BoolSetting.Builder()
        .name("渲染引爆位置")
        .description("是否在晶体被引爆的位置渲染提示框。")
        .defaultValue(false)
        .visible(() -> renderMode.get() == RenderMode.Normal)
        .build()
    );

    // 引爆位置渲染持续时间
    private final Setting<Integer> breakRenderTime = sgRender.add(new IntSetting.Builder()
        .name("引爆渲染时长")
        .description("引爆位置渲染持续多少 Tick。")
        .defaultValue(13)
        .min(0)
        .sliderMax(20)
        .visible(() -> renderMode.get() == RenderMode.Normal && renderBreak.get())
        .build()
    );

    // 渲染平滑程度（仅 Smooth 模式）
    private final Setting<Integer> smoothness = sgRender.add(new IntSetting.Builder()
        .name("平滑度")
        .description("渲染位置过渡的平滑程度。")
        .defaultValue(10)
        .min(0)
        .sliderMax(20)
        .visible(() -> renderMode.get() == RenderMode.Smooth)
        .build()
    );

    // 渐变高度（仅 Gradient 模式）
    private final Setting<Double> height = sgRender.add(new DoubleSetting.Builder()
        .name("渐变高度")
        .description("渐变渲染所使用的高度。")
        .defaultValue(0.7)
        .min(0)
        .sliderMax(1)
        .visible(() -> renderMode.get() == RenderMode.Gradient)
        .build()
    );

    // 通用渲染持续时间（Smooth / Fading 模式）
    private final Setting<Integer> renderTime = sgRender.add(new IntSetting.Builder()
        .name("通用渲染时间")
        .description("在 Smooth 或 Fading 模式下渲染持续的 Tick 数。")
        .defaultValue(10)
        .min(0)
        .sliderMax(20)
        .visible(() -> renderMode.get() == RenderMode.Smooth || renderMode.get() == RenderMode.Fading)
        .build()
    );

    // 渲染形状（仅线框 / 填充 / 两者）
    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("渲染形状")
        .description("控制渲染框的样式。")
        .defaultValue(ShapeMode.Both)
        .visible(() -> renderMode.get() != RenderMode.None)
        .build()
    );

    // 覆盖框侧面颜色（填充）
    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("填充颜色")
        .description("覆盖方块的侧面填充颜色。")
        .defaultValue(new SettingColor(255, 255, 255, 45))
        .visible(() -> shapeMode.get().sides() && renderMode.get() != RenderMode.None)
        .build()
    );

    // 线框颜色
    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("线框颜色")
        .description("覆盖框的线条颜色。")
        .defaultValue(new SettingColor(255, 255, 255))
        .visible(() -> shapeMode.get().lines() && renderMode.get() != RenderMode.None)
        .build()
    );

    // 是否显示伤害数字
    private final Setting<Boolean> renderDamageText = sgRender.add(new BoolSetting.Builder()
        .name("显示伤害值")
        .description("是否在渲染位置显示预计伤害数值文本。")
        .defaultValue(true)
        .visible(() -> renderMode.get() != RenderMode.None)
        .build()
    );

    // 伤害数字颜色
    private final Setting<SettingColor> damageColor = sgRender.add(new ColorSetting.Builder()
        .name("伤害文本颜色")
        .description("伤害数字的文本颜色。")
        .defaultValue(new SettingColor(255, 255, 255))
        .visible(() -> renderMode.get() != RenderMode.None && renderDamageText.get())
        .build()
    );

    // 伤害文本缩放比例
    private final Setting<Double> damageTextScale = sgRender.add(new DoubleSetting.Builder()
        .name("伤害文本大小")
        .description("控制伤害文本的缩放大小。")
        .defaultValue(1.25)
        .min(1)
        .sliderMax(4)
        .visible(() -> renderMode.get() != RenderMode.None && renderDamageText.get())
        .build()
    );

// ==========================
// 字段定义部分（模块运行状态与缓存）
// ==========================

    // 主手、副手持有物品
    private Item mainItem, offItem;

    // 计时器：挖掘延迟、放置延迟、切换延迟、tick 累积计数
    private int breakTimer, placeTimer, switchTimer, ticksPassed;

    // 当前锁定的敌人目标列表
    private final List<LivingEntity> targets = new ArrayList<>();

    // 通用向量与位置缓存，用于减少对象创建
    private final Vec3d vec3d = new Vec3d(0, 0, 0);
    private final Vec3d playerEyePos = new Vec3d(0, 0, 0);
    private final Vector3d vec3 = new Vector3d();
    private final BlockPos.Mutable blockPos = new BlockPos.Mutable();
    private final Box box = new Box(0, 0, 0, 0, 0, 0);

    // 用于射线检测的终点向量与上下文
    private final Vec3d vec3dRayTraceEnd = new Vec3d(0, 0, 0);
    private RaycastContext raycastContext;

    // 已放置的水晶实体 ID，用于防止重复处理
    private final IntSet placedCrystals = new IntOpenHashSet();

    // 放置状态控制
    private boolean placing;                     // 是否正在放置中
    private int placingTimer;                    // 放置计时器
    public int kaTimer;                          // 攻击冷却计时器
    private final BlockPos.Mutable placingCrystalBlockPos = new BlockPos.Mutable();  // 记录正在放置水晶的位置

    // 追踪已被移除或等待爆炸的水晶
    private final IntSet removed = new IntOpenHashSet();
    private final Int2IntMap attemptedBreaks = new Int2IntOpenHashMap();   // 已尝试破坏的水晶（防止重复打击）
    private final Int2IntMap waitingToExplode = new Int2IntOpenHashMap();  // 等待服务器触发爆炸的水晶
    private int attacks;   // 当前 tick 内攻击次数计数（防止频率过高被反作弊检测）

    // 服务器方向（Yaw）缓存，用于恢复旋转
    private double serverYaw;

    // 最佳攻击目标与伤害值缓存
    private LivingEntity bestTarget;
    private double bestTargetDamage;
    private int bestTargetTimer;

    // 旋转状态记录，用于多 tick 保持合法朝向
    private boolean didRotateThisTick;    // 当前 tick 是否已进行旋转
    private boolean isLastRotationPos;    // 上次旋转是否基于位置
    private final Vec3d lastRotationPos = new Vec3d(0, 0, 0);
    private double lastYaw, lastPitch;
    private int lastRotationTimer;

    // 渲染部分：放置与破坏的方块位置与显示时间
    private int placeRenderTimer, breakRenderTimer;
    private final BlockPos.Mutable placeRenderPos = new BlockPos.Mutable();
    private final BlockPos.Mutable breakRenderPos = new BlockPos.Mutable();
    private Box renderBoxOne, renderBoxTwo;

    // 当前渲染的伤害数值
    private double renderDamage;


    // ==========================
// 构造方法
// ==========================
    public CrystalAuraPlus() {
        super(AddonTemplate.CATEGORY, "水晶光环修改", "自动放置并引爆末影水晶进行战斗。");
    }


    // ==========================
// 模块启用时初始化状态
// ==========================
    @Override
    public void onActivate() {
        // 重置计时器与状态
        breakTimer = 0;
        placeTimer = 0;
        ticksPassed = 0;

        // 初始化射线检测上下文
        raycastContext = new RaycastContext(
            new Vec3d(0, 0, 0),
            new Vec3d(0, 0, 0),
            RaycastContext.ShapeType.COLLIDER,
            RaycastContext.FluidHandling.NONE,
            mc.player
        );

        placing = false;
        placingTimer = 0;
        kaTimer = 0;
        attacks = 0;

        serverYaw = mc.player.getYaw();

        bestTargetDamage = 0;
        bestTargetTimer = 0;

        // 设置旋转停止延迟（防止频繁切角度）
        lastRotationTimer = getLastRotationStopDelay();

        placeRenderTimer = 0;
        breakRenderTimer = 0;
    }


    // ==========================
// 模块关闭时清理缓存
// ==========================
    @Override
    public void onDeactivate() {
        targets.clear();
        placedCrystals.clear();
        attemptedBreaks.clear();
        waitingToExplode.clear();
        removed.clear();
        bestTarget = null;
    }


    // ==========================
// 获取旋转停止延迟时间
// ==========================
    private int getLastRotationStopDelay() {
        // 延迟计算公式：至少10tick，或放置+破坏延迟的一半再加10
        return Math.max(10, placeDelay.get() / 2 + breakDelay.get() / 2 + 10);
    }


    // ==========================
// Tick 主循环（前置阶段）
// ==========================
    @EventHandler(priority = EventPriority.HIGH)
    private void onPreTick(TickEvent.Pre event) {
        // 记录：当前 tick 未旋转
        didRotateThisTick = false;
        lastRotationTimer++;

        // 放置状态倒计时控制
        if (placing) {
            if (placingTimer > 0) placingTimer--;
            else placing = false;
        }

        if (kaTimer > 0) kaTimer--;

        // 每20tick重置攻击计数（防止累积）
        if (ticksPassed < 20) ticksPassed++;
        else {
            ticksPassed = 0;
            attacks = 0;
        }

        // 目标锁定计时衰减
        if (bestTargetTimer > 0) bestTargetTimer--;
        bestTargetDamage = 0;

        // 基本延迟计时器递减
        if (breakTimer > 0) breakTimer--;
        if (placeTimer > 0) placeTimer--;
        if (switchTimer > 0) switchTimer--;

        // 渲染计时递减
        if (placeRenderTimer > 0) placeRenderTimer--;
        if (breakRenderTimer > 0) breakRenderTimer--;

        // 更新主手与副手持物
        mainItem = mc.player.getMainHandStack().getItem();
        offItem = mc.player.getOffHandStack().getItem();

        // 检查等待爆炸的水晶计数（超过3tick视为实际存在）
        for (IntIterator it = waitingToExplode.keySet().iterator(); it.hasNext(); ) {
            int id = it.nextInt();
            int ticks = waitingToExplode.get(id);

            if (ticks > 3) {
                it.remove();
                removed.remove(id);
            } else {
                waitingToExplode.put(id, ticks + 1);
            }
        }

        // 更新玩家视线位置（眼睛坐标）
        ((IVec3d) playerEyePos).set(
            mc.player.getPos().x,
            mc.player.getPos().y + mc.player.getEyeHeight(mc.player.getPose()),
            mc.player.getPos().z
        );

        // 查找目标、执行破坏与放置逻辑
        findTargets();

        if (!targets.isEmpty()) {
            // 如果当前 tick 未旋转，则尝试破坏与放置
            if (!didRotateThisTick) doBreak();
            if (!didRotateThisTick) doPlace();
        }
    }


    // ==========================
// Tick 后置阶段（维持旋转）
// ==========================
    @EventHandler(priority = EventPriority.LOWEST - 666)
    private void onPreTickLast(TickEvent.Pre event) {
        // 若开启旋转功能并在旋转冷却时间内，则保持上一次旋转朝向
        if (rotate.get() && lastRotationTimer < getLastRotationStopDelay() && !didRotateThisTick) {
            Rotations.rotate(
                isLastRotationPos ? Rotations.getYaw(lastRotationPos) : lastYaw,
                isLastRotationPos ? Rotations.getPitch(lastRotationPos) : lastPitch,
                -100,
                null
            );
        }
    }


    // ==========================
// 实体加入世界时触发（检测水晶生成）
// ==========================
    @EventHandler
    private void onEntityAdded(EntityAddedEvent event) {
        if (!(event.entity instanceof EndCrystalEntity)) return;

        // 若该水晶与最近放置的位置匹配，则标记为成功放置
        if (placing && event.entity.getBlockPos().equals(placingCrystalBlockPos)) {
            placing = false;
            placingTimer = 0;
            placedCrystals.add(event.entity.getId());
        }

        // 如果开启快速破坏模式，则在生成时直接检测并攻击
        if (fastBreak.get() && !didRotateThisTick && attacks < attackFrequency.get()) {
            float damage = getBreakDamage(event.entity, true);
            if (damage > minDamage.get()) doBreak(event.entity);
        }
    }


    // ==========================
// 实体被移除时触发（同步水晶状态）
// ==========================
    @EventHandler
    private void onEntityRemoved(EntityRemovedEvent event) {
        if (event.entity instanceof EndCrystalEntity) {
            placedCrystals.remove(event.entity.getId());
            removed.remove(event.entity.getId());
            waitingToExplode.remove(event.entity.getId());
        }
    }


    // ==========================
// 设置旋转状态（用于合法转头）
// ==========================
    private void setRotation(boolean isPos, Vec3d pos, double yaw, double pitch) {
        didRotateThisTick = true;
        isLastRotationPos = isPos;

        // 若旋转基于位置，则保存坐标；否则保存角度
        if (isPos) ((IVec3d) lastRotationPos).set(pos.x, pos.y, pos.z);
        else {
            lastYaw = yaw;
            lastPitch = pitch;
        }

        // 重置旋转计时器
        lastRotationTimer = 0;
    }

    // ==========================
// 水晶破坏逻辑（Break）
// ==========================

    /**
     * 执行自动破坏逻辑。
     * 逻辑：
     * - 检查是否启用破坏、水晶攻击延迟、切换延迟与频率限制；
     * - 遍历世界中的所有实体；
     * - 找出对敌人伤害最高的水晶；
     * - 调用 doBreak(Entity) 执行攻击。
     */
    private void doBreak() {
        // 条件过滤：未启用 / 延迟未到 / 超过攻击频率 / 暂停状态则跳过
        if (!doBreak.get() || breakTimer > 0 || switchTimer > 0 || attacks >= attackFrequency.get()) return;
        if (shouldPause(PauseMode.Break)) return;

        float bestDamage = 0;
        Entity crystal = null;

        // 寻找伤害最高的水晶
        for (Entity entity : mc.world.getEntities()) {
            float damage = getBreakDamage(entity, true);

            if (damage > bestDamage) {
                bestDamage = damage;
                crystal = entity;
            }
        }

        // 如果找到合适的水晶则执行破坏
        if (crystal != null) doBreak(crystal);
    }


    /**
     * 计算打破指定水晶对目标造成的伤害值
     *
     * @param entity          实体（可能是水晶）
     * @param checkCrystalAge 是否检查水晶生成时间
     * @return 如果不符合条件则返回 0，否则返回可造成的有效伤害
     */
    private float getBreakDamage(Entity entity, boolean checkCrystalAge) {
        if (!(entity instanceof EndCrystalEntity)) return 0;

        // 仅打自己放置的水晶（若启用）
        if (onlyBreakOwn.get() && !placedCrystals.contains(entity.getId())) return 0;

        // 已经标记为删除的水晶跳过
        if (removed.contains(entity.getId())) return 0;

        // 超过最大破坏尝试次数跳过
        if (attemptedBreaks.get(entity.getId()) > breakAttempts.get()) return 0;

        // 检查水晶存在 tick 数，太新则跳过（防止误判服务器延迟）
        if (checkCrystalAge && entity.age < ticksExisted.get()) return 0;

        // 距离超出可攻击范围跳过
        if (isOutOfRange(entity.getPos(), entity.getBlockPos(), false)) return 0;

        // 检查自伤伤害值与防自杀选项
        blockPos.set(entity.getBlockPos()).move(0, -1, 0);
        float selfDamage = DamageUtils.crystalDamage(mc.player, entity.getPos(), predictMovement.get(), blockPos);
        if (selfDamage > maxDamage.get() || (antiSuicide.get() && selfDamage >= EntityUtils.getTotalHealth(mc.player)))
            return 0;

        // 计算对敌人的有效伤害
        float damage = getDamageToTargets(entity.getPos(), blockPos, true, false);

        // 是否应触发“面爆”（即无视低血量门槛强制爆）
        boolean shouldFacePlace = shouldFacePlace();
        double minimumDamage = shouldFacePlace ? Math.min(minDamage.get(), 1.5d) : minDamage.get();

        // 伤害低于阈值则忽略
        if (damage < minimumDamage) return 0f;

        return damage;
    }


    /**
     * 实际执行破坏行为（旋转 + 攻击 + 状态更新）
     */
    private void doBreak(Entity crystal) {
        // =======================
        // 弱化药水检测与切换武器
        // =======================
        if (antiWeakness.get()) {
            StatusEffectInstance weakness = mc.player.getStatusEffect(StatusEffects.WEAKNESS);
            StatusEffectInstance strength = mc.player.getStatusEffect(StatusEffects.STRENGTH);

            // 若存在虚弱且力量未覆盖，则需检查手上武器是否能攻击
            if (weakness != null && (strength == null || strength.getAmplifier() <= weakness.getAmplifier())) {
                // 若当前手中物品无效，则尝试从热键栏切换至可用武器（如剑）
                if (!isValidWeaknessItem(mc.player.getMainHandStack())) {
                    // InvUtils.swap(slot, true/false) 返回是否切换成功
                    if (!InvUtils.swap(InvUtils.findInHotbar(this::isValidWeaknessItem).slot(), false)) return;

                    // 设置物品切换延迟
                    switchTimer = 1;
                    return;
                }
            }
        }

        // =======================
        // 旋转与攻击执行
        // =======================
        boolean attacked = true;

        if (rotate.get()) {
            // 计算朝向角度
            double yaw = Rotations.getYaw(crystal);
            double pitch = Rotations.getPitch(crystal, Target.Feet);

            // 如果启用了分步旋转，则在角度变化过大时分步执行
            if (doYawSteps(yaw, pitch)) {
                // 保存旋转状态（用于保持视角）
                setRotation(true, crystal.getPos(), 0, 0);

                // 执行旋转并在旋转完成后攻击
                Rotations.rotate(yaw, pitch, 50, () -> attackCrystal(crystal));

                // 设置破坏延迟
                breakTimer = breakDelay.get();
            } else {
                attacked = false;
            }
        } else {
            // 未开启旋转则直接攻击
            attackCrystal(crystal);
            breakTimer = breakDelay.get();
        }

        // =======================
        // 攻击后状态同步与渲染
        // =======================
        if (attacked) {
            // 记录已攻击水晶（防止重复打）
            removed.add(crystal.getId());
            attemptedBreaks.put(crystal.getId(), attemptedBreaks.get(crystal.getId()) + 1);
            waitingToExplode.put(crystal.getId(), 0);

            // 渲染：破坏方块显示（通常显示在水晶下方）
            breakRenderPos.set(crystal.getBlockPos().down());
            breakRenderTimer = breakRenderTime.get();
        }
    }

    // 判断手里的工具是否是可以打“虚弱方块”的有效工具
    private boolean isValidWeaknessItem(ItemStack itemStack) {
        // 如果不是工具，或者是锄头，都不算有效
        if (!(itemStack.getItem() instanceof ToolItem) || itemStack.getItem() instanceof HoeItem) return false;

        // 获取工具的材质（钻石或下界合金）
        ToolMaterial material = ((ToolItem) itemStack.getItem()).getMaterial();
        // 只有钻石或下界合金的工具才有效
        return material == ToolMaterials.DIAMOND || material == ToolMaterials.NETHERITE;
    }

    // 攻击水晶的逻辑
    private void attackCrystal(Entity entity) {
        // 发送攻击水晶的动作给服务器，判断是否蹲下
        mc.player.networkHandler.sendPacket(PlayerInteractEntityC2SPacket.attack(entity, mc.player.isSneaking()));

        // 找到手上或快捷栏中的末影水晶
        Hand hand = InvUtils.findInHotbar(Items.END_CRYSTAL).getHand();
        if (hand == null) hand = Hand.MAIN_HAND; // 没找到就用主手

        // 根据设置选择客户端或发包方式做手臂挥动动画
        if (swingMode.get().client()) mc.player.swingHand(hand);
        if (swingMode.get().packet()) mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(hand));

        // 攻击次数增加
        attacks++;
    }

    // 当客户端发送数据包时触发
    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        // 如果发送的是切换物品栏的包，则重置切换计时器
        if (event.packet instanceof UpdateSelectedSlotC2SPacket) {
            switchTimer = switchDelay.get();
        }
    }

    // 放置水晶的主逻辑
    private void doPlace() {
        // 如果放置功能没开或计时器还没到，直接返回
        if (!doPlace.get() || placeTimer > 0) return;
        // 如果需要暂停放置（某些条件下），也直接返回
        if (shouldPause(PauseMode.Place)) return;

        // 如果手上和快捷栏都没有水晶，直接返回
        if (!InvUtils.testInHotbar(Items.END_CRYSTAL)) return;

        // 判断是否允许自动切换手持物品
        if (autoSwitch.get() != AutoSwitchMode.None) {
            // 一些条件下禁止切换到金苹果或弓
            if (noGapSwitch.get() && autoSwitch.get() == AutoSwitchMode.Normal && offItem != Items.END_CRYSTAL) {
                if (mainItem == Items.ENCHANTED_GOLDEN_APPLE
                    || offItem == Items.ENCHANTED_GOLDEN_APPLE
                    || mainItem == Items.GOLDEN_APPLE
                    || offItem == Items.GOLDEN_APPLE) return;
            }
            if (noBowSwitch.get() && (mainItem == Items.BOW || offItem == Items.BOW)) return;
        } else if (mainItem != Items.END_CRYSTAL && offItem != Items.END_CRYSTAL) return; // 如果不允许切换，但手上没有水晶，也返回

        // 检查是否有其他实体可破坏水晶，如果有，则暂时不放
        for (Entity entity : mc.world.getEntities()) {
            if (getBreakDamage(entity, false) > 0) return;
        }

        // 设置寻找最佳放置位置的变量
        AtomicDouble bestDamage = new AtomicDouble(0); // 记录最佳伤害
        AtomicReference<BlockPos.Mutable> bestBlockPos = new AtomicReference<>(new BlockPos.Mutable()); // 记录最佳位置
        AtomicBoolean isSupport = new AtomicBoolean(support.get() != SupportMode.Disabled); // 是否需要支撑方块

        // 遍历范围内的方块，寻找放水晶的最佳位置
        BlockIterator.register((int) Math.ceil(placeRange.get()), (int) Math.ceil(placeRange.get()), (bp, blockState) -> {
            // 检查方块是否是基岩或黑曜石，如果不支持支撑，则跳过
            boolean hasBlock = blockState.isOf(Blocks.BEDROCK) || blockState.isOf(Blocks.OBSIDIAN);
            if (!hasBlock && (!isSupport.get() || !blockState.isReplaceable())) return;

            // 检查上方是否为空气方块
            blockPos.set(bp.getX(), bp.getY() + 1, bp.getZ());
            if (!mc.world.getBlockState(blockPos).isAir()) return;

            // 兼容 1.12 放置方式，再检查一格
            if (placement112.get()) {
                blockPos.move(0, 1, 0);
                if (!mc.world.getBlockState(blockPos).isAir()) return;
            }

            // 检查放置范围
            ((IVec3d) vec3d).set(bp.getX() + 0.5, bp.getY() + 1, bp.getZ() + 0.5);
            blockPos.set(bp).move(0, 1, 0);
            if (isOutOfRange(vec3d, blockPos, true)) return;

            // 检查放置水晶对自己的伤害，防止自杀
            float selfDamage = DamageUtils.crystalDamage(mc.player, vec3d, predictMovement.get(), bp);
            if (selfDamage > maxDamage.get() || (antiSuicide.get() && selfDamage >= EntityUtils.getTotalHealth(mc.player)))
                return;

            // 计算放置水晶对目标的伤害
            float damage = getDamageToTargets(vec3d, bp, false, !hasBlock && support.get() == SupportMode.Fast);

            // 判断是否需要面放（对敌人正面放置）
            boolean shouldFacePlace = shouldFacePlace();
            double minimumDamage = Math.min(minDamage.get(), shouldFacePlace ? 1.5 : minDamage.get());

            // 如果伤害不够，跳过
            if (damage < minimumDamage) return;

            // 检查该位置能否放置（是否有实体阻挡）
            double x = bp.getX();
            double y = bp.getY() + 1;
            double z = bp.getZ();
            ((IBox) box).set(x, y, z, x + 1, y + (placement112.get() ? 1 : 2), z + 1);

            if (intersectsWithEntities(box)) return;

            // 记录伤害最大的放置点
            if (damage > bestDamage.get() || (isSupport.get() && hasBlock)) {
                bestDamage.set(damage);
                bestBlockPos.get().set(bp);
            }

            // 如果支撑方块已经找到，之后就不用再支撑
            if (hasBlock) isSupport.set(false);
        });

        // 执行放置动作
        BlockIterator.after(() -> {
            // 如果没有找到可放置的位置，返回
            if (bestDamage.get() == 0) return;

            // 获取放置水晶的具体信息（哪个方块面点击）
            BlockHitResult result = getPlaceInfo(bestBlockPos.get());

            // 设置放置目标点的坐标
            ((IVec3d) vec3d).set(
                result.getBlockPos().getX() + 0.5 + result.getSide().getVector().getX() * 1.0 / 2.0,
                result.getBlockPos().getY() + 0.5 + result.getSide().getVector().getY() * 1.0 / 2.0,
                result.getBlockPos().getZ() + 0.5 + result.getSide().getVector().getZ() * 1.0 / 2.0
            );

            // 如果需要旋转面向水晶
            if (rotate.get()) {
                double yaw = Rotations.getYaw(vec3d);   // 获取水平旋转角度
                double pitch = Rotations.getPitch(vec3d); // 获取垂直旋转角度

                // 如果开启旋转分步，先设置旋转，再放置
                if (yawStepMode.get() == YawStepMode.Break || doYawSteps(yaw, pitch)) {
                    setRotation(true, vec3d, 0, 0);
                    Rotations.rotate(yaw, pitch, 50, () -> placeCrystal(result, bestDamage.get(), isSupport.get() ? bestBlockPos.get() : null));

                    // 放置间隔计时器增加
                    placeTimer += placeDelay.get();
                }
            } else {
                // 不旋转，直接放置水晶
                placeCrystal(result, bestDamage.get(), isSupport.get() ? bestBlockPos.get() : null);
                placeTimer += placeDelay.get();
            }
        });
    }

    // 获取放置水晶时需要点击的方块面和位置
    private BlockHitResult getPlaceInfo(BlockPos blockPos) {
        // 玩家眼睛位置作为射线起点
        ((IVec3d) vec3d).set(mc.player.getX(), mc.player.getY() + mc.player.getEyeHeight(mc.player.getPose()), mc.player.getZ());

        // 遍历六个方向，找到可以放置的方块面
        for (Direction side : Direction.values()) {
            ((IVec3d) vec3dRayTraceEnd).set(
                blockPos.getX() + 0.5 + side.getVector().getX() * 0.5,
                blockPos.getY() + 0.5 + side.getVector().getY() * 0.5,
                blockPos.getZ() + 0.5 + side.getVector().getZ() * 0.5
            );

            ((IRaycastContext) raycastContext).set(vec3d, vec3dRayTraceEnd, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player);
            BlockHitResult result = mc.world.raycast(raycastContext);

            // 如果射线击中的是目标方块，返回该结果
            if (result != null && result.getType() == HitResult.Type.BLOCK && result.getBlockPos().equals(blockPos)) {
                return result;
            }
        }

        // 如果找不到合适的面，默认选择上下方向
        Direction side = blockPos.getY() > vec3d.y ? Direction.DOWN : Direction.UP;
        return new BlockHitResult(vec3d, side, blockPos, false);
    }

    // 真正执行放置水晶动作的方法
    private void placeCrystal(BlockHitResult result, double damage, BlockPos supportBlock) {
        // 这里的方法内部逻辑省略，但作用是把水晶放到 result 指定的位置上

        // 切换手持物品准备放置
        Item targetItem = supportBlock == null ? Items.END_CRYSTAL : Items.OBSIDIAN; // 如果没有支撑方块，目标是水晶，否则是黑曜石

// 在快捷栏中寻找目标物品
        FindItemResult item = InvUtils.findInHotbar(targetItem);
        if (!item.found()) return; // 找不到就返回

// 记录当前手持槽位
        int prevSlot = mc.player.getInventory().selectedSlot;

// 如果开启自动切换，并且目标不在副手，切换到目标物品
        if (autoSwitch.get() != AutoSwitchMode.None && !item.isOffhand()) InvUtils.swap(item.slot(), false);

// 获取手持位置（主手或副手）
        Hand hand = item.getHand();
        if (hand == null) return; // 没找到手持位置就返回

// 放置逻辑
        if (supportBlock == null) {
            // 放置水晶
            mc.player.networkHandler.sendPacket(new PlayerInteractBlockC2SPacket(hand, result, 0)); // 发送放置水晶包

            // 根据设置显示手臂挥动动画
            if (swingMode.get().client()) mc.player.swingHand(hand);
            if (swingMode.get().packet()) mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(hand));

            // 更新放置状态和计时器
            placing = true;
            placingTimer = 4;
            kaTimer = 8;
            placingCrystalBlockPos.set(result.getBlockPos()).move(0, 1, 0); // 水晶的放置坐标

            // 设置渲染位置和伤害
            placeRenderPos.set(result.getBlockPos());
            renderDamage = damage;

            // 根据渲染模式设置计时器
            if (renderMode.get() == RenderMode.Normal) {
                placeRenderTimer = placeRenderTime.get();
            } else {
                placeRenderTimer = renderTime.get();
                if (renderMode.get() == RenderMode.Fading) {
                    // 渲染渐隐水晶方块效果
                    RenderUtils.renderTickingBlock(
                        placeRenderPos, sideColor.get(),
                        lineColor.get(), shapeMode.get(),
                        0, renderTime.get(), true,
                        false
                    );
                }
            }
        } else {
            // 放置支撑方块（黑曜石或其他）
            BlockUtils.place(supportBlock, item, false, 0, swingMode.get().client(), true, false);
            placeTimer += supportDelay.get(); // 支撑方块延迟累加

            // 如果支撑延迟为0，立即放置水晶
            if (supportDelay.get() == 0) placeCrystal(result, damage, null);
        }

        // 放置完后，如果使用静默切换模式，切回之前的手持槽
        if (autoSwitch.get() == AutoSwitchMode.Silent) InvUtils.swap(prevSlot, false);

    }

    // Yaw steps（分步旋转处理）

    @EventHandler
    private void onPacketSent(PacketEvent.Sent event) {
        // 如果发送的是玩家移动包
        if (event.packet instanceof PlayerMoveC2SPacket) {
            // 记录服务器端的 yaw（水平旋转角度）
            serverYaw = ((PlayerMoveC2SPacket) event.packet).getYaw((float) serverYaw);
        }
    }

    // 判断是否需要分步旋转到目标角度
    public boolean doYawSteps(double targetYaw, double targetPitch) {
        targetYaw = MathHelper.wrapDegrees(targetYaw) + 180; // 目标角度规范化到 0~360
        double serverYaw = MathHelper.wrapDegrees(this.serverYaw) + 180; // 当前服务器角度规范化

        // 如果和服务器角度差距小于每步允许的旋转，直接返回 true（无需旋转）
        if (distanceBetweenAngles(serverYaw, targetYaw) <= yawSteps.get()) return true;

        double delta = Math.abs(targetYaw - serverYaw);
        double yaw = this.serverYaw;

        // 根据角度差选择旋转方向
        if (serverYaw < targetYaw) {
            if (delta < 180) yaw += yawSteps.get();
            else yaw -= yawSteps.get();
        } else {
            if (delta < 180) yaw -= yawSteps.get();
            else yaw += yawSteps.get();
        }

        // 设置玩家旋转（客户端本地）并发送给服务器
        setRotation(false, null, yaw, targetPitch);
        Rotations.rotate(yaw, targetPitch, -100, null); // 优先级 -100，保证包最后发（可忽略）
        return false;
    }

    // 计算两个角度的最小差值
    private static double distanceBetweenAngles(double alpha, double beta) {
        double phi = Math.abs(beta - alpha) % 360; // 先取模 360
        return phi > 180 ? 360 - phi : phi; // 如果大于 180°，取补角
    }

// Face place（面向放置逻辑）

    private boolean shouldFacePlace() {
        // 如果没有开启面向放置功能，直接返回 false
        if (!facePlace.get()) return false;

        // 如果强制面放按钮按下，则返回 true
        if (forceFacePlace.get().isPressed()) return true;

        // 遍历目标玩家，判断是否需要面向放置
        for (LivingEntity target : targets) {
            // 目标血量低于设置值，优先面放
            if (EntityUtils.getTotalHealth(target) <= facePlaceHealth.get()) return true;

            // 遍历目标护甲，判断是否破损或缺失
            for (ItemStack itemStack : target.getArmorItems()) {
                if (itemStack == null || itemStack.isEmpty()) {
                    if (facePlaceArmor.get()) return true; // 没护甲则面放
                } else {
                    // 如果护甲耐久低于设置百分比，则面放
                    if ((double) (itemStack.getMaxDamage() - itemStack.getDamage()) / itemStack.getMaxDamage() * 100 <= facePlaceDurability.get())
                        return true;
                }
            }
        }

        return false;
    }

// 其他辅助判断

    private boolean shouldPause(PauseMode process) {
        // 玩家使用物品时暂停
        if (mc.player.isUsingItem() || mc.options.useKey.isPressed()) {
            if (pauseOnUse.get().equals(process)) return true;
        }

        // 如果延迟过大（服务器卡顿）暂停
        if (pauseOnLag.get() && TickRate.INSTANCE.getTimeSinceLastTick() >= 1.0f) return true;

        // 如果有指定模块正在活动，暂停
        for (Module module : pauseModules.get()) if (module.isActive()) return true;

        // 如果正在挖矿并设置需要暂停，暂停
        if (pauseOnMine.get().equals(process) && mc.interactionManager.isBreakingBlock()) return true;

        // 玩家血量低于设置值，暂停
        return (EntityUtils.getTotalHealth(mc.player) <= pauseHealth.get());
    }

    // 判断放置点是否超出范围
    private boolean isOutOfRange(Vec3d vec3d, BlockPos blockPos, boolean place) {
        // 射线检测玩家眼睛到目标点是否被墙阻挡
        ((IRaycastContext) raycastContext).set(playerEyePos, vec3d, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player);

        BlockHitResult result = mc.world.raycast(raycastContext);

        if (result == null || !result.getBlockPos().equals(blockPos)) // 在墙后面
            return !PlayerUtils.isWithin(vec3d, (place ? placeWallsRange : breakWallsRange).get());

        // 不在墙后面，按放置/破坏范围判断
        return !PlayerUtils.isWithin(vec3d, (place ? placeRange : breakRange).get());
    }

    // 获取最近的目标实体
    private LivingEntity getNearestTarget() {
        LivingEntity nearestTarget = null;
        double nearestDistance = Double.MAX_VALUE;

        // 遍历所有目标，找最近的一个
        for (LivingEntity target : targets) {
            double distance = PlayerUtils.squaredDistanceTo(target);

            if (distance < nearestDistance) {
                nearestTarget = target;
                nearestDistance = distance;
            }
        }

        return nearestTarget;
    }

    // 计算放置/破坏水晶对目标的伤害
    private float getDamageToTargets(Vec3d vec3d, BlockPos obsidianPos, boolean breaking, boolean fast) {
        float damage = 0;

        if (fast) {
            // 快速模式，只计算最近目标
            LivingEntity target = getNearestTarget();
            if (!(smartDelay.get() && breaking && target.hurtTime > 0))
                damage = DamageUtils.crystalDamage(target, vec3d, predictMovement.get(), obsidianPos);
        } else {
            // 普通模式，计算所有目标
            for (LivingEntity target : targets) {
                if (smartDelay.get() && breaking && target.hurtTime > 0) continue; // 延迟智能跳过受击目标

                float dmg = DamageUtils.crystalDamage(target, vec3d, predictMovement.get(), obsidianPos);

                // 更新最佳目标
                if (dmg > bestTargetDamage) {
                    bestTarget = target;
                    bestTargetDamage = dmg;
                    bestTargetTimer = 10;
                }

                damage += dmg; // 累加所有目标伤害
            }
        }

        return damage;
    }

    @Override
    public String getInfoString() {
        // 如果存在最佳目标且计时器未到，返回目标名字，否则返回 null
        return bestTarget != null && bestTargetTimer > 0 ? EntityUtils.getName(bestTarget) : null;
    }

    private void findTargets() {
        targets.clear(); // 清空上一次的目标列表

        // 遍历世界里的所有实体
        for (Entity entity : mc.world.getEntities()) {
            // 只考虑存活实体
            if (!(entity instanceof LivingEntity livingEntity)) continue;

            // 玩家实体
            if (livingEntity instanceof PlayerEntity player) {
                // 忽略自己和创造模式玩家
                if (player.getAbilities().creativeMode || livingEntity == mc.player) continue;
                if (!player.isAlive() || !Friends.get().shouldAttack(player)) continue;

                // 是否忽略全裸玩家
                if (ignoreNakeds.get()) {
                    if (player.getOffHandStack().isEmpty()
                        && player.getMainHandStack().isEmpty()
                        && player.getInventory().armor.get(0).isEmpty()
                        && player.getInventory().armor.get(1).isEmpty()
                        && player.getInventory().armor.get(2).isEmpty()
                        && player.getInventory().armor.get(3).isEmpty()
                    ) continue; // 全裸则忽略
                }
            }

            // 忽略非目标类型（动物、怪物等）
            if (!(entities.get().contains(livingEntity.getType()))) continue;

            // 距离太远的忽略
            if (livingEntity.squaredDistanceTo(mc.player) > targetRange.get() * targetRange.get()) continue;

            // 添加到目标列表
            targets.add(livingEntity);
        }
    }

    // 判断方块是否和实体碰撞
    private boolean intersectsWithEntities(Box box) {
        return EntityUtils.intersectsWithEntity(box, entity -> !entity.isSpectator() && !removed.contains(entity.getId()));
    }

    // 渲染逻辑（3D）
    @EventHandler
    private void onRender(Render3DEvent event) {
        if (renderMode.get() == RenderMode.None) return; // 关闭渲染则跳过

        switch (renderMode.get()) {
            case Normal -> {
                // 普通模式渲染放置/破坏方块
                if (renderPlace.get() && placeRenderTimer > 0) {
                    event.renderer.box(placeRenderPos, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
                }
                if (renderBreak.get() && breakRenderTimer > 0) {
                    event.renderer.box(breakRenderPos, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
                }
            }

            case Smooth -> {
                if (placeRenderTimer <= 0) return;

                // 初始化渲染方块
                if (renderBoxOne == null) renderBoxOne = new Box(placeRenderPos);
                if (renderBoxTwo == null) renderBoxTwo = new Box(placeRenderPos);
                else ((IBox) renderBoxTwo).set(placeRenderPos);

                // 计算平滑偏移量
                double offsetX = (renderBoxTwo.minX - renderBoxOne.minX) / smoothness.get();
                double offsetY = (renderBoxTwo.minY - renderBoxOne.minY) / smoothness.get();
                double offsetZ = (renderBoxTwo.minZ - renderBoxOne.minZ) / smoothness.get();

                // 更新渲染方块位置，实现平滑移动
                ((IBox) renderBoxOne).set(
                    renderBoxOne.minX + offsetX,
                    renderBoxOne.minY + offsetY,
                    renderBoxOne.minZ + offsetZ,
                    renderBoxOne.maxX + offsetX,
                    renderBoxOne.maxY + offsetY,
                    renderBoxOne.maxZ + offsetZ
                );

                event.renderer.box(renderBoxOne, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
            }

            case Gradient -> {
                if (placeRenderTimer <= 0) return;

                Color bottom = new Color(0, 0, 0, 0); // 渐变底色透明

                int x = placeRenderPos.getX();
                int y = placeRenderPos.getY() + 1;
                int z = placeRenderPos.getZ();

                // 渲染立方体各面渐变
                if (shapeMode.get().sides()) {
                    event.renderer.quadHorizontal(x, y, z, x + 1, z + 1, sideColor.get());
                    event.renderer.gradientQuadVertical(x, y, z, x + 1, y - height.get(), z, bottom, sideColor.get());
                    event.renderer.gradientQuadVertical(x, y, z, x, y - height.get(), z + 1, bottom, sideColor.get());
                    event.renderer.gradientQuadVertical(x + 1, y, z, x + 1, y - height.get(), z + 1, bottom, sideColor.get());
                    event.renderer.gradientQuadVertical(x, y, z + 1, x + 1, y - height.get(), z + 1, bottom, sideColor.get());
                }

                // 渲染边框线条
                if (shapeMode.get().lines()) {
                    event.renderer.line(x, y, z, x + 1, y, z, lineColor.get());
                    event.renderer.line(x, y, z, x, y, z + 1, lineColor.get());
                    event.renderer.line(x + 1, y, z, x + 1, y, z + 1, lineColor.get());
                    event.renderer.line(x, y, z + 1, x + 1, y, z + 1, lineColor.get());

                    event.renderer.line(x, y, z, x, y - height.get(), z, lineColor.get(), bottom);
                    event.renderer.line(x + 1, y, z, x + 1, y - height.get(), z, lineColor.get(), bottom);
                    event.renderer.line(x, y, z + 1, x, y - height.get(), z + 1, lineColor.get(), bottom);
                    event.renderer.line(x + 1, y, z + 1, x + 1, y - height.get(), z + 1, lineColor.get(), bottom);
                }
            }
        }
    }

    // 渲染逻辑（2D）
    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (renderMode.get() == RenderMode.None || !renderDamageText.get()) return; // 关闭渲染或不显示伤害文本
        if (placeRenderTimer <= 0 && breakRenderTimer <= 0) return; // 没方块需要显示

        if (renderMode.get() == RenderMode.Smooth) {
            if (renderBoxOne == null) return;
            vec3.set(renderBoxOne.minX + 0.5, renderBoxOne.minY + 0.5, renderBoxOne.minZ + 0.5);
        } else vec3.set(placeRenderPos.getX() + 0.5, placeRenderPos.getY() + 0.5, placeRenderPos.getZ() + 0.5);

        // 将 3D 坐标转换到屏幕 2D 坐标
        if (NametagUtils.to2D(vec3, damageTextScale.get())) {
            NametagUtils.begin(vec3);
            TextRenderer.get().begin(1, false, true);

            // 渲染伤害文本
            String text = String.format("%.1f", renderDamage);
            double w = TextRenderer.get().getWidth(text) / 2;
            TextRenderer.get().render(text, -w, 0, damageColor.get(), true);

            TextRenderer.get().end();
            NametagUtils.end();
        }
    }

// 枚举类型说明

    // 分步旋转模式
    public enum YawStepMode {
        Break, // 只在破坏时分步旋转
        All,   // 所有动作都分步旋转
    }

    // 自动切换物品模式
    public enum AutoSwitchMode {
        Normal, // 普通切换
        Silent, // 静默切换
        None    // 不切换
    }

    // 支撑方块放置模式
    public enum SupportMode {
        Disabled, // 禁用支撑
        Accurate, // 精确模式
        Fast      // 快速模式
    }

    // 暂停模式
    public enum PauseMode {
        Both,  // 放置和破坏都暂停
        Place, // 仅放置暂停
        Break, // 仅破坏暂停
        None;  // 不暂停

        public boolean equals(PauseMode process) {
            return this == process || this == PauseMode.Both;
        }
    }

    // 手臂挥动模式
    public enum SwingMode {
        Both,   // 客户端和包都挥动
        Packet, // 只发包
        Client, // 只客户端动画
        None;   // 不挥动

        public boolean packet() {
            return this == Packet || this == Both;
        }

        public boolean client() {
            return this == Client || this == Both;
        }
    }

    // 渲染模式
    public enum RenderMode {
        Normal,   // 普通渲染
        Smooth,   // 平滑渲染
        Fading,   // 渐隐渲染
        Gradient, // 渐变渲染
        None      // 不渲染
    }
}

