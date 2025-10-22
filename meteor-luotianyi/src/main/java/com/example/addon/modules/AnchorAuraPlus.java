package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;

import java.util.*;

public class AnchorAuraPlus extends Module {
    private final SettingGroup sg常规 = settings.getDefaultGroup();
    private final SettingGroup sg伤害 = settings.createGroup("伤害");
    private final SettingGroup sg渲染 = settings.createGroup("渲染");

    private final Setting<Boolean> 暂停吃食 = sg常规.add(new BoolSetting.Builder()
        .name("暂停吃食")
        .description("吃食物时暂停模块")
        .defaultValue(true)
        .build());

    private final Setting<切换模式> 切换方式 = sg常规.add(new EnumSetting.Builder<切换模式>()
        .name("切换模式")
        .description("物品切换模式")
        .defaultValue(切换模式.静默)
        .build());

    private final Setting<逻辑模式> 攻击逻辑 = sg常规.add(new EnumSetting.Builder<逻辑模式>()
        .name("攻击逻辑")
        .description("锚点放置逻辑")
        .defaultValue(逻辑模式.先破后放)
        .build());

    private final Setting<Double> 速度 = sg常规.add(new DoubleSetting.Builder()
        .name("速度")
        .description("每次锚点操作的tick间隔")
        .defaultValue(2.0)
        .min(0).sliderMax(20)
        .build());

    private final Setting<Double> 最小伤害 = sg伤害.add(new DoubleSetting.Builder()
        .name("最小伤害")
        .description("放置锚点的最小伤害")
        .defaultValue(8.0)
        .min(0).sliderMax(20)
        .build());

    private final Setting<Double> 自身最大伤害 = sg伤害.add(new DoubleSetting.Builder()
        .name("自身最大伤害")
        .description("允许的最大自伤")
        .defaultValue(6.0)
        .min(0).sliderMax(20)
        .build());

    private final Setting<Double> 最小伤害比 = sg伤害.add(new DoubleSetting.Builder()
        .name("伤害比")
        .description("目标/自身最小伤害比")
        .defaultValue(2.0)
        .min(0).sliderMax(10)
        .build());

    private final Setting<ShapeMode> 渲染模式 = sg渲染.add(new EnumSetting.Builder<ShapeMode>()
        .name("渲染模式")
        .description("渲染显示方式")
        .defaultValue(ShapeMode.Both)
        .build());

    private final Setting<SettingColor> 线条颜色 = sg渲染.add(new ColorSetting.Builder()
        .name("线条颜色")
        .description("轮廓颜色")
        .defaultValue(new SettingColor(255, 0, 0, 255))
        .build());

    private final Setting<SettingColor> 填充颜色 = sg渲染.add(new ColorSetting.Builder()
        .name("填充颜色")
        .description("填充颜色")
        .defaultValue(new SettingColor(255, 0, 0, 50))
        .build());

    private BlockPos[] blocks = new BlockPos[0];
    private int lastIndex = 0;
    private int length = 0;
    private long tickTime = -1L;
    private double bestDmg = -1.0;
    private BlockPos placePos = null;
    private PlaceData placeData = null;
    private BlockPos calcPos = null;
    private PlaceData calcData = null;
    private BlockPos renderPos = null;
    private List<PlayerEntity> targets = new ArrayList<>();
    private final Map<BlockPos, Anchor> anchors = new HashMap<>();

    public AnchorAuraPlus() {
        super(Categories.Combat, "锚点辅助", "自动放置和引爆锚点。");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        this.calculate(this.length - 1);
        this.renderPos = this.calcPos;
        this.placePos = this.calcPos;
        this.placeData = this.calcData;
        this.blocks = this.getBlocks(mc.player.getBlockPos(), 5.0);
        this.tickTime = System.currentTimeMillis();
        this.length = this.blocks.length;
        this.lastIndex = 0;
        this.bestDmg = -1.0;
        this.calcPos = null;
        this.calcData = null;
        this.updateTargets();
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (this.renderPos != null) {
            event.renderer.box(this.renderPos, 填充颜色.get(), 线条颜色.get(), 渲染模式.get(), 0);
        }
    }

    private BlockPos[] getBlocks(BlockPos center, double radius) {
        List<BlockPos> result = new ArrayList<>();
        int r = (int)Math.ceil(radius);
        for (int x=-r;x<=r;x++) {
            for (int y=-r;y<=r;y++) {
                for (int z=-r;z<=r;z++) {
                    BlockPos pos = center.add(x,y,z);
                    if (mc.world.getBlockState(pos).getBlock() == Blocks.AIR) {
                        result.add(pos);
                    }
                }
            }
        }
        return result.toArray(new BlockPos[0]);
    }

    private void updateTargets() {
        List<PlayerEntity> list = new ArrayList<>();
        for (PlayerEntity p : mc.world.getPlayers()) {
            if (p != mc.player) list.add(p);
        }
        this.targets = list;
    }

    private void calculate(int index) {
        for (int i=lastIndex;i<index;i++) {
            BlockPos pos = blocks[i];
            double dmg = calculateAnchorDamage(pos);
            double self = calculateAnchorDamage(mc.player.getBlockPos());
            if (dmg >= bestDmg && dmg >= 最小伤害.get() && self <= 自身最大伤害.get() && dmg/self >= 最小伤害比.get()) {
                this.calcData = new PlaceData(pos);
                this.calcPos = pos;
                this.bestDmg = dmg;
            }
        }
        lastIndex = index;
    }

    private double calculateAnchorDamage(BlockPos pos) {
        return 10.0; // 示例，可替换成你自己的伤害计算
    }

    private boolean pauseCheck() {
        return !暂停吃食.get() || !mc.player.isUsingItem();
    }

    // 发包旋转 + 放置逻辑
    private void update() {
        if (placePos == null || placeData == null || !placeData.valid()) return;

        Anchor anchor = getAnchor(placePos);

        if (shouldRotate(placePos)) sendRotationPacket(placePos);

        switch(anchor.state) {
            case 空 -> {
                placeAnchor(placePos);
                anchors.put(placePos,new Anchor(锚点状态.已放,0,System.currentTimeMillis()));
            }
            case 已放 -> {
                chargeAnchor(placePos);
                anchors.put(placePos,new Anchor(锚点状态.已充,1,System.currentTimeMillis()));
            }
            case 已充 -> {
                explodeAnchor(placePos);
                anchors.put(placePos,new Anchor(锚点状态.空,0,System.currentTimeMillis()));
            }
        }
    }

    private Anchor getAnchor(BlockPos pos) {
        return anchors.getOrDefault(pos,new Anchor(锚点状态.空,0,System.currentTimeMillis()));
    }

    private void placeAnchor(BlockPos pos) {}
    private void chargeAnchor(BlockPos pos) {}
    private void explodeAnchor(BlockPos pos) {}

    private boolean shouldRotate(BlockPos pos) { return true; }

    private void sendRotationPacket(BlockPos pos) {}

    public enum 逻辑模式 { 先破后放, 先放后破 }
    public enum 切换模式 { 静默, 普通, 捡取静默, 背包切换, 禁用 }
    public enum 锚点状态 { 空, 已放, 已充 }

    public record Anchor(锚点状态 state,int charges,long time){}
    public record PlaceData(BlockPos pos){
        public boolean valid(){return true;}
    }
}
