package com.example.addon.modules;

import com.example.addon.TianyiAddon;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.NametagUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.s2c.play.BlockBreakingProgressS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3d;

import java.util.*;

public class Render extends Module {
    private final SettingGroup sgParticles = settings.createGroup("粒子效果");
    private final SettingGroup sgBlocks = settings.createGroup("方块渲染");

    private final Setting<Boolean> explosionParticles = sgParticles.add(new BoolSetting.Builder().name("爆炸粒子").defaultValue(true).build());
    private final Setting<Boolean> totemParticles = sgParticles.add(new BoolSetting.Builder().name("图腾粒子").defaultValue(true).build());
    private final Setting<Boolean> damageParticles = sgParticles.add(new BoolSetting.Builder().name("受伤粒子").defaultValue(true).build());
    private final Setting<Integer> particleCount = sgParticles.add(new IntSetting.Builder().name("粒子数量").defaultValue(40).min(15).max(150).build());
    private final Setting<Double> particleSpread = sgParticles.add(new DoubleSetting.Builder().name("粒子扩散").defaultValue(1.2).min(0.3).max(4.0).build());

    private final Setting<Boolean> showPlacedBlocks = sgBlocks.add(new BoolSetting.Builder().name("显示放置方块").defaultValue(true).build());
    private final Setting<SettingColor> placedColor = sgBlocks.add(new ColorSetting.Builder().name("放置颜色").defaultValue(new SettingColor(255, 255, 255, 80)).build());
    private final Setting<Boolean> showBurrowBlocks = sgBlocks.add(new BoolSetting.Builder().name("显示卡墙方块").defaultValue(true).build());
    private final Setting<SettingColor> burrowColor = sgBlocks.add(new ColorSetting.Builder().name("卡墙颜色").defaultValue(new SettingColor(255, 80, 80, 120)).build());
    private final Setting<Boolean> showMiningBlocks = sgBlocks.add(new BoolSetting.Builder().name("显示挖掘方块").defaultValue(true).build());
    private final Setting<SettingColor> miningColor = sgBlocks.add(new ColorSetting.Builder().name("挖掘颜色").defaultValue(new SettingColor(255, 255, 0, 100)).build());

    private final Random random = new Random();
    private final Map<BlockPos, Long> placedBlocks = new HashMap<>();
    private final Map<BlockPos, String> burrowedPlayers = new HashMap<>();
    private final Map<BlockPos, MineData> miningBlocks = new HashMap<>();

    private static class MineData {
        final int entityId;
        long timestamp;
        int progress;
        MineData(int entityId) {
            this.entityId = entityId;
            this.timestamp = System.currentTimeMillis();
        }
    }

    public Render() { super(TianyiAddon.CATEGORY, "视觉反馈", "Aero粒子特效与方块渲染"); }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.world == null || mc.player == null) return;
        placedBlocks.entrySet().removeIf(e -> mc.world.getTime() - e.getValue() > 200);
        miningBlocks.entrySet().removeIf(e -> System.currentTimeMillis() - e.getValue().timestamp > 3000);

        if (showBurrowBlocks.get()) {
            burrowedPlayers.clear();
            for (PlayerEntity player : mc.world.getPlayers()) {
                if (player == mc.player || !player.isAlive()) continue;
                BlockPos pos = player.getBlockPos();
                if (!mc.world.isSpaceEmpty(player, player.getBoundingBox().contract(0.1))) {
                    String blockName = mc.world.getBlockState(pos).getBlock().getName().getString();
                    burrowedPlayers.put(pos, blockName);
                }
            }
        }
    }

    @EventHandler
    private void onEntityStatus(PacketEvent.Receive event) {
        if (mc.world == null || mc.player == null) return;
        if (!(event.packet instanceof EntityStatusS2CPacket packet)) return;
        Entity entity = packet.getEntity(mc.world);
        if (entity == null || !(entity instanceof PlayerEntity)) return;
        int status = packet.getStatus();
        Vec3d pos = entity.getPos().add(0, entity.getHeight() / 2, 0);
        if (status == 3 && entity != mc.player && damageParticles.get()) spawnDamageParticles(pos);
        else if (status == 35 && totemParticles.get()) spawnTotemParticles(pos);
    }

    @EventHandler
    private void onEntityRemoved(Entity entity) {
        if (mc.world == null || mc.player == null) return;
        if (entity instanceof EndCrystalEntity && explosionParticles.get()) spawnExplosionParticles(entity.getPos().add(0, 1, 0));
    }

    @EventHandler
    private void onBlockBreak(PacketEvent.Receive event) {
        if (mc.world == null) return;
        if (event.packet instanceof BlockBreakingProgressS2CPacket packet) {
            if (showMiningBlocks.get()) {
                MineData data = miningBlocks.computeIfAbsent(packet.getPos(), k -> new MineData(packet.getEntityId()));
                data.progress = packet.getProgress();
                data.timestamp = System.currentTimeMillis();
            }
        }
    }

    private void spawnExplosionParticles(Vec3d center) {
        int count = particleCount.get() * 2;
        double spread = particleSpread.get() * 1.5;
        for (int i = 0; i < count / 2; i++) {
            double angle = random.nextDouble() * Math.PI * 2, speed = 0.2 + random.nextDouble() * 0.6;
            mc.world.addParticle(ParticleTypes.FIREWORK, center.x + Math.cos(angle) * 0.2, center.y + (random.nextDouble() - 0.5) * 0.3, center.z + Math.sin(angle) * 0.2, Math.cos(angle) * speed, 0.05 + random.nextDouble() * 0.3, Math.sin(angle) * speed);
        }
        for (int i = 0; i < count / 2; i++)
            mc.world.addParticle(ParticleTypes.END_ROD, center.x + (random.nextDouble() - 0.5) * spread, center.y + random.nextDouble() * 1.2, center.z + (random.nextDouble() - 0.5) * spread, (random.nextDouble() - 0.5) * 0.4, 0.2 + random.nextDouble() * 0.6, (random.nextDouble() - 0.5) * 0.4);
    }

    private void spawnTotemParticles(Vec3d center) {
        int count = particleCount.get() * 2;
        for (int i = 0; i < count; i++) {
            double p = (double) i / count, a = p * Math.PI * 5, r = p * particleSpread.get();
            mc.world.addParticle(ParticleTypes.END_ROD, center.x + Math.cos(a) * r, center.y - 0.3 + p * 2.2, center.z + Math.sin(a) * r, -Math.sin(a) * 0.08, 0.04 + random.nextDouble() * 0.08, Math.cos(a) * 0.08);
        }
        for (int i = 0; i < 50; i++) {
            double a = i * Math.PI * 2 / 50, r = particleSpread.get();
            mc.world.addParticle(ParticleTypes.END_ROD, center.x + Math.cos(a) * r, center.y - 0.2, center.z + Math.sin(a) * r, 0, 0.06, 0);
        }
        for (int i = 0; i < 25; i++) {
            double a = random.nextDouble() * Math.PI * 2, pitch = (random.nextDouble() - 0.5) * Math.PI * 0.5, d = particleSpread.get() * 0.6;
            mc.world.addParticle(ParticleTypes.FIREWORK, center.x + Math.cos(a) * Math.cos(pitch) * d, center.y + 1.8 + Math.sin(pitch) * d, center.z + Math.sin(a) * Math.cos(pitch) * d, Math.cos(a) * Math.cos(pitch) * 0.15, 0.08 + random.nextDouble() * 0.2, Math.sin(a) * Math.cos(pitch) * 0.15);
        }
    }

    private void spawnDamageParticles(Vec3d center) {
        int count = particleCount.get() / 2;
        for (int i = 0; i < count; i++) {
            double a = random.nextDouble() * Math.PI * 2, d = random.nextDouble() * particleSpread.get() * 0.5;
            mc.world.addParticle(ParticleTypes.DAMAGE_INDICATOR, center.x + Math.cos(a) * d, center.y + (random.nextDouble() - 0.3) * 0.8, center.z + Math.sin(a) * d, (random.nextDouble() - 0.5) * 0.3, random.nextDouble() * 0.3 + 0.1, (random.nextDouble() - 0.5) * 0.3);
        }
        for (int i = 0; i < count / 2; i++)
            mc.world.addParticle(ParticleTypes.CRIT, center.x + (random.nextDouble() - 0.5) * 0.6, center.y + random.nextDouble() * 1.2, center.z + (random.nextDouble() - 0.5) * 0.6, (random.nextDouble() - 0.5) * 0.2, random.nextDouble() * 0.25, (random.nextDouble() - 0.5) * 0.2);
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (mc.world == null) return;
        if (showPlacedBlocks.get()) {
            for (Map.Entry<BlockPos, Long> e : placedBlocks.entrySet()) {
                long age = mc.world.getTime() - e.getValue();
                float alpha = Math.max(0, 1.0f - age / 60.0f);
                SettingColor c = new SettingColor(placedColor.get().r, placedColor.get().g, placedColor.get().b, (int)(placedColor.get().a * alpha));
                event.renderer.box(new Box(e.getKey()), c, new SettingColor(255, 255, 255, 0), ShapeMode.Sides, 0);
            }
        }
        if (showBurrowBlocks.get()) for (BlockPos p : burrowedPlayers.keySet()) event.renderer.box(new Box(p), burrowColor.get(), new SettingColor(255, 0, 0, 150), ShapeMode.Both, 0);
        if (showMiningBlocks.get()) for (BlockPos p : miningBlocks.keySet()) event.renderer.box(new Box(p), miningColor.get(), new SettingColor(255, 255, 0, 150), ShapeMode.Both, 0);
    }

    @EventHandler
    private void onRender2D(Render2DEvent e) {
        if (mc.world == null) return;
        if (showBurrowBlocks.get()) {
            for (Map.Entry<BlockPos, String> en : burrowedPlayers.entrySet()) {
                Vector3d v = new Vector3d(en.getKey().getX() + 0.5, en.getKey().getY() + 0.5, en.getKey().getZ() + 0.5);
                if (NametagUtils.to2D(v, 1.0)) { NametagUtils.begin(v); TextRenderer.get().begin(1, false, true); String t = en.getValue(); double w = TextRenderer.get().getWidth(t) / 2; TextRenderer.get().render(t, -w, 0, SettingColor.WHITE, true); TextRenderer.get().end(); NametagUtils.end(); }
            }
        }
        if (showMiningBlocks.get()) {
            for (Map.Entry<BlockPos, MineData> en : miningBlocks.entrySet()) {
                Vector3d v = new Vector3d(en.getKey().getX() + 0.5, en.getKey().getY() + 0.5, en.getKey().getZ() + 0.5);
                if (NametagUtils.to2D(v, 1.0)) {
                    NametagUtils.begin(v);
                    TextRenderer.get().begin(1, false, true);
                    String name = "挖掘者";
                    Entity ent = mc.world.getEntityById(en.getValue().entityId);
                    if (ent instanceof PlayerEntity) name = ent.getName().getString();
                    String text = name + " " + en.getValue().progress + "%";
                    double w = TextRenderer.get().getWidth(text) / 2;
                    TextRenderer.get().render(text, -w, -6, SettingColor.YELLOW, true);
                    TextRenderer.get().render("███████████████████", -w, 0, new SettingColor(0, 0, 0, 180), true);
                    int barLen = (int)(20 * en.getValue().progress / 100.0);
                    TextRenderer.get().render("█".repeat(Math.max(0, barLen)), -w, 0, SettingColor.GREEN, true);
                    TextRenderer.get().end();
                    NametagUtils.end();
                }
            }
        }
    }
}
