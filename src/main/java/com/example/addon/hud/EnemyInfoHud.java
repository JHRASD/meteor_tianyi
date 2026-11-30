package com.example.addon.hud;

import com.example.addon.TianyiAddon;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import java.util.List;

import static meteordevelopment.meteorclient.MeteorClient.mc;

public class EnemyInfoHud extends HudElement {
    public static final HudElementInfo<EnemyInfoHud> INFO = new HudElementInfo<>(
        TianyiAddon.HUD_GROUP,
        "enemy-info",
        "显示最近的敌方玩家详细信息，Aero毛玻璃风格。",
        EnemyInfoHud::new
    );

    private static final int WIDTH = 190;
    private static final int PADDING = 8;
    private static final int LINE_HEIGHT = 12;
    private static final Color BG_COLOR = new Color(18, 22, 28, 190);
    private static final Color BORDER_COLOR = new Color(100, 180, 255, 80);
    private static final Color ACCENT_COLOR = new Color(100, 180, 255, 200);
    private static final Color TEXT_COLOR = new Color(220, 225, 235, 255);
    private static final Color SUB_COLOR = new Color(160, 170, 185, 255);

    private PlayerEntity lastTarget;
    private float opacity = 0f;
    private double smoothHealth = 0;
    private double smoothArmor = 0;

    public EnemyInfoHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        PlayerEntity target = findBestTarget();
        if (target == null) {
            opacity = Math.max(0, opacity - 0.05f);
            lastTarget = null;
            return;
        }

        // 目标切换淡入
        if (lastTarget != target) {
            lastTarget = target;
            opacity = 0.3f;
        }
        opacity = Math.min(1f, opacity + 0.06f);

        // 平滑数据
        smoothHealth = MathHelper.lerp(0.12, smoothHealth, target.getHealth() + target.getAbsorptionAmount());
        float armor = target.getArmor();
        smoothArmor = MathHelper.lerp(0.12, smoothArmor, armor);

        double rx = x;
        double ry = y;

        // === 绘制背景（毛玻璃效果） ===
        renderer.quad(rx - 2, ry - 2, WIDTH + 4, getDynamicHeight(target) + 4,
            new Color(0, 0, 0, (int)(60 * opacity))); // 外阴影
        renderer.quad(rx, ry, WIDTH, getDynamicHeight(target),
            BG_COLOR.a((int)(BG_COLOR.a * opacity))); // 主背景
        renderer.quad(rx, ry, WIDTH, 1,
            ACCENT_COLOR.a((int)(255 * opacity))); // 顶部强调线
        renderer.quad(rx, ry + getDynamicHeight(target) - 1, WIDTH, 1,
            BORDER_COLOR.a((int)(120 * opacity))); // 底部边框

        double textX = rx + PADDING;
        double textY = ry + PADDING + 2;
        int line = 0;

        // === 玩家名称 ===
        String name = target.getName().getString();
        renderer.text(name, textX, textY + line * LINE_HEIGHT,
            TEXT_COLOR.a((int)(255 * opacity)), false);
        double nameWidth = renderer.textWidth(name, false);
        line++;

        // === 生命值 ===
        String healthStr = String.format("生命 %.0f", smoothHealth);
        renderer.text(healthStr, textX, textY + line * LINE_HEIGHT,
            new Color(255, 120, 120, (int)(255 * opacity)), false);
        line++;

        // === 护甲值 ===
        String armorStr = String.format("护甲 %.0f", smoothArmor);
        renderer.text(armorStr, textX, textY + line * LINE_HEIGHT,
            new Color(140, 200, 255, (int)(255 * opacity)), false);
        line++;

        // === Ping & 游戏模式 ===
        PlayerListEntry entry = mc.getNetworkHandler().getPlayerListEntry(target.getUuid());
        int ping = entry != null ? entry.getLatency() : 0;
        GameMode gm = entry != null ? entry.getGameMode() : null;
        String modeStr = gm != null ? formatGameMode(gm) : "生存";
        String pingStr = ping + "ms | " + modeStr;
        renderer.text(pingStr, textX, textY + line * LINE_HEIGHT,
            ping < 80 ? new Color(100, 255, 130, (int)(255 * opacity)) :
                ping < 150 ? new Color(255, 220, 80, (int)(255 * opacity)) :
                    new Color(255, 100, 100, (int)(255 * opacity)), false);
        line++;

        // === 血量条 ===
        float maxHealth = target.getMaxHealth();
        float hpPercent = MathHelper.clamp((float)smoothHealth / maxHealth, 0f, 1f);
        double barY = textY + line * LINE_HEIGHT + 3;
        double barWidth = WIDTH - PADDING * 2;
        renderer.quad(textX, barY, barWidth, 4,
            new Color(40, 40, 50, (int)(220 * opacity)));
        Color hpColor = hpPercent > 0.6f ? new Color(100, 255, 130, (int)(255 * opacity)) :
            hpPercent > 0.3f ? new Color(255, 220, 80, (int)(255 * opacity)) :
                new Color(255, 100, 100, (int)(255 * opacity));
        renderer.quad(textX, barY, barWidth * hpPercent, 4, hpColor);
        line++;

        // === 主手物品 ===
        ItemStack mainHand = target.getMainHandStack();
        if (!mainHand.isEmpty()) {
            String itemName = mainHand.getName().getString();
            if (itemName.length() > 22) itemName = itemName.substring(0, 21) + "…";
            renderer.text(itemName, textX, textY + line * LINE_HEIGHT,
                new Color(255, 255, 180, (int)(255 * opacity)), false);
            line++;
        }

        // === 副手物品 ===
        ItemStack offHand = target.getOffHandStack();
        if (!offHand.isEmpty()) {
            String offName = "副手 " + offHand.getName().getString();
            if (offName.length() > 22) offName = offName.substring(0, 21) + "…";
            renderer.text(offName, textX, textY + line * LINE_HEIGHT,
                new Color(255, 210, 140, (int)(255 * opacity)), false);
            line++;
        }

        // === 药水效果 ===
        List<StatusEffectInstance> effects = target.getStatusEffects().stream().toList();
        if (!effects.isEmpty()) {
            int shown = 0;
            for (StatusEffectInstance inst : effects) {
                if (shown >= 3) break;
                String effName = inst.getEffectType().value().getName().getString();
                int lvl = inst.getAmplifier() + 1;
                String lvlStr = lvl > 1 ? " " + toRoman(lvl) : "";
                String text = effName + lvlStr;
                if (text.length() > 18) text = text.substring(0, 17) + "…";
                Color effColor = inst.getEffectType().value().isBeneficial() ?
                    new Color(120, 255, 160, (int)(255 * opacity)) :
                    new Color(255, 140, 120, (int)(255 * opacity));
                renderer.text(text, textX, textY + line * LINE_HEIGHT, effColor, false);
                line++;
                shown++;
            }
        }

        // === 攻击目标 ===
        PlayerEntity attackTarget = findAttackTarget(target);
        if (attackTarget != null) {
            String atkText = "→ " + attackTarget.getName().getString();
            renderer.text(atkText, textX, textY + line * LINE_HEIGHT,
                new Color(255, 190, 90, (int)(255 * opacity)), false);
        }

        setSize(WIDTH, getDynamicHeight(target));
    }

    private int getDynamicHeight(PlayerEntity target) {
        int lines = 6; // 名称、生命、护甲、ping、血条、分隔
        if (!target.getMainHandStack().isEmpty()) lines++;
        if (!target.getOffHandStack().isEmpty()) lines++;
        int effects = Math.min(3, target.getStatusEffects().size());
        lines += effects;
        if (findAttackTarget(target) != null) lines++;
        return lines * LINE_HEIGHT + PADDING * 2 + 4;
    }

    private PlayerEntity findBestTarget() {
        if (mc.world == null || mc.player == null) return null;
        Vec3d eyes = mc.player.getEyePos();
        Vec3d look = mc.player.getRotationVec(1f);
        PlayerEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (PlayerEntity player : mc.world.getPlayers()) {
            if (player == mc.player || !player.isAlive()) continue;
            Vec3d to = player.getPos().add(0, player.getHeight() / 2, 0).subtract(eyes);
            double dist = to.length();
            if (dist > 30) continue;
            double dot = look.dotProduct(to.normalize());
            double angle = Math.acos(MathHelper.clamp(dot, -1, 1));
            double score = dist * (1 + angle * 2);
            if (score < bestScore) {
                bestScore = score;
                best = player;
            }
        }
        return best;
    }

    private PlayerEntity findAttackTarget(PlayerEntity source) {
        if (mc.world == null) return null;
        Vec3d eyes = source.getEyePos();
        Vec3d look = source.getRotationVec(1f);
        PlayerEntity closest = null;
        double closestDist = 12;
        for (PlayerEntity player : mc.world.getPlayers()) {
            if (player == source || !player.isAlive()) continue;
            Vec3d to = player.getPos().add(0, player.getHeight() / 2, 0).subtract(eyes);
            double dist = to.length();
            if (dist > closestDist) continue;
            double dot = look.dotProduct(to.normalize());
            if (dot > 0.7) {
                closestDist = dist;
                closest = player;
            }
        }
        return closest;
    }

    private String formatGameMode(GameMode gm) {
        return switch (gm) {
            case SURVIVAL -> "生存";
            case CREATIVE -> "创造";
            case ADVENTURE -> "冒险";
            case SPECTATOR -> "观察";
        };
    }

    private String toRoman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(n);
        };
    }
}
