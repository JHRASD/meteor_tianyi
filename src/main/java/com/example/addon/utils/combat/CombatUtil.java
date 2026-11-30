package com.example.addon.utils.combat;

import com.example.addon.Manager.RotationManager;
import com.example.addon.utils.math.MathUtil;
import com.example.addon.utils.math.Timer;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

import static meteordevelopment.meteorclient.MeteorClient.mc;

public class CombatUtil {
    public static final Timer breakTimer = new Timer();
    public static final Timer crystalTimer = new Timer();

    public static boolean terrainIgnore = false;
    public static BlockPos modifyPos = null;
    public static BlockState modifyBlockState = null;

    private static boolean pendingSnapBack = false;

    // 缓存，避免每 tick 新建 List
    private static final List<PlayerEntity> enemyCache = new ArrayList<>();
    private static double lastCacheRange = 0;
    private static int lastCacheTick = -1;

    // ============ 敌人获取（带缓存） ============
    public static List<PlayerEntity> getEnemies(double range) {
        MinecraftClient client = mc;
        if (client.world == null || client.player == null) {
            enemyCache.clear();
            return enemyCache;
        }
        // 如果范围不变且同一 tick，直接返回缓存
        if (lastCacheTick == client.player.age && lastCacheRange == range) {
            return enemyCache;
        }
        enemyCache.clear();
        for (PlayerEntity player : client.world.getPlayers()) {
            if (isValid(player, range)) {
                enemyCache.add(player);
            }
        }
        lastCacheRange = range;
        lastCacheTick = client.player.age;
        return enemyCache;
    }

    // ============ 实体验证 ============
    public static boolean isValid(Entity entity, double range) {
        if (entity == null || !entity.isAlive()) return false;
        if (entity == mc.player) return false;
        if (entity instanceof PlayerEntity player && isFriend(player)) return false;
        // 使用平方距离比较，避免开方
        double dx = mc.player.getX() - entity.getX();
        double dz = mc.player.getZ() - entity.getZ();
        return (dx * dx + dz * dz) <= (range * range);
    }

    private static boolean isFriend(PlayerEntity player) {
        // TODO: 接入好友系统
        return false;
    }

    // ============ 后置 tick 处理 ============
    public static void onPostTick() {
        if (pendingSnapBack) {
            RotationManager.INSTANCE.snapBack();
            pendingSnapBack = false;
        }
    }

    // ============ 攻击实体 ============
    public static void attack(Entity entity, boolean rotate, double attackDelay, boolean attackRotate, boolean attackSwing) {
        PlayerEntity player = mc.player;
        if (player == null) return;

        long requiredMs = (long) (attackDelay * 1000.0);
        if (!breakTimer.passed(requiredMs)) return;

        Vec3d attackVec = MathUtil.getClosestPointToBox(player.getEyePos(), entity.getBoundingBox());
        double distSq = player.getEyePos().squaredDistanceTo(attackVec);
        if (distSq > 4.5 * 4.5) return;   // 4.5 格

        if (player.getAttackCooldownProgress(0.5f) < 1.0f) return;

        breakTimer.reset();

        if (rotate && attackRotate) {
            RotationManager.INSTANCE.lookAt(attackVec);
        }

        mc.getNetworkHandler().sendPacket(PlayerInteractEntityC2SPacket.attack(entity, player.isSneaking()));
        if (attackSwing) {
            mc.player.swingHand(Hand.MAIN_HAND);
        }

        player.resetLastAttackedTicks();

        if (rotate && attackRotate) {
            pendingSnapBack = true;
        }
    }

    // ============ 最近敌人 ============
    public static PlayerEntity getClosestEnemy(double range) {
        PlayerEntity closest = null;
        double closestDistSq = Double.MAX_VALUE;
        for (PlayerEntity player : getEnemies(range)) {
            double distSq = mc.player.squaredDistanceTo(player);
            if (distSq < closestDistSq) {
                closestDistSq = distSq;
                closest = player;
            }
        }
        return closest;
    }

    // ============ 攻击水晶（按 BlockPos） ============
    public static void attackCrystal(BlockPos pos, boolean rotate, boolean eatingPause) {
        attackCrystal(new Box(pos), rotate, eatingPause);
    }

    /**
     * 攻击指定 Box 内的所有水晶
     * @param box 搜索区域
     * @param rotate 是否启用旋转
     * @param eatingPause 进食时是否暂停攻击
     */
    public static void attackCrystal(Box box, boolean rotate, boolean eatingPause) {
        for (EndCrystalEntity crystal : getCrystals(box)) {
            attackCrystalEntity(crystal, rotate);
        }
    }

    // ============ 获取 Box 内水晶 ============
    private static List<EndCrystalEntity> getCrystals(Box box) {
        List<EndCrystalEntity> list = new ArrayList<>();
        if (mc.world == null) return list;
        for (Entity entity : mc.world.getEntities()) {
            if (entity instanceof EndCrystalEntity crystal && crystal.getBoundingBox().intersects(box)) {
                list.add(crystal);
            }
        }
        return list;
    }

    // ============ 攻击单个水晶实体 ============
    public static void attackCrystalEntity(EndCrystalEntity crystal, boolean rotate) {
        if (crystal == null) return;
        PlayerEntity player = mc.player;
        if (player == null) return;

        // 冷却检查（独立 crystalTimer）
        if (!crystalTimer.passed(100)) return;

        Vec3d attackVec = MathUtil.getClosestPointToBox(player.getEyePos(), crystal.getBoundingBox());
        double distSq = player.getEyePos().squaredDistanceTo(attackVec);
        if (distSq > 4.5 * 4.5) return;   // 4.5 格

        crystalTimer.reset();

        if (rotate) {
            RotationManager.INSTANCE.lookAt(attackVec);
            pendingSnapBack = true;
        }

        mc.getNetworkHandler().sendPacket(PlayerInteractEntityC2SPacket.attack(crystal, player.isSneaking()));
        mc.player.swingHand(Hand.MAIN_HAND);
    }
}
/**
 * CombatUtil 使用文档
 * 一、概述
 * CombatUtil 是战斗模块的核心工具类，封装了所有与攻击相关的底层操作：
 *
 * 获取有效敌人列表
 *
 * 实体攻击（玩家、生物）
 *
 * 水晶攻击（End Crystal）
 *
 * 攻击冷却控制
 *
 * 视角还原调度
 *
 * 它已经集成了你的 RotationManager 平滑旋转系统，所有攻击动作都会自动处理瞄准与视角回弹。
 *
 * 二、公共方法与使用
 * 2.1 获取敌人列表
 * getEnemies(double range)
 *
 * 返回指定距离内的所有有效敌人（已排除自己、好友、无效实体）。
 *
 * 参数：range — 搜索距离（格）
 *
 * 返回：List<PlayerEntity> — 敌人列表
 *
 * 性能：内部缓存，同一 tick 内多次调用不重复遍历世界实体
 *
 * 典型用法：
 *
 * KillAura：getEnemies(reach) 作为目标池
 *
 * Surround：检查附近是否有敌人决定是否激活
 *
 * AutoTrap：获取需要困住的玩家
 *
 * 2.2 实体有效性检查
 * isValid(Entity entity, double range)
 *
 * 判断一个实体是否为合法攻击目标。
 *
 * 检查项：
 *
 * 非空、存活
 *
 * 不是自己
 *
 * 不是好友（当前预留，待接入好友系统）
 *
 * 距离在范围内
 *
 * 性能：使用平方距离比较，避免开方运算
 *
 * 典型用法：
 *
 * 自定义目标筛选逻辑
 *
 * 多模块共用同一套有效性标准
 *
 * 2.3 攻击实体
 * attack(Entity entity, boolean rotate, double attackDelay, boolean attackRotate, boolean attackSwing)
 *
 * 执行一次实体攻击。
 *
 * 参数：
 *
 * entity — 目标实体
 *
 * rotate — 是否启用旋转（总开关）
 *
 * attackDelay — 攻击间隔（秒），例如 0.5 表示每秒 2 次
 *
 * attackRotate — 是否在攻击时转头（子开关，需 rotate=true 才生效）
 *
 * attackSwing — 是否发送挥臂 Swing 包
 *
 * 行为流程：
 *
 * 检查冷却（breakTimer 是否超过 attackDelay）
 * 计算目标碰撞盒最近点
 * 检查距离（上限 4.5 格）
 * 检查原版攻击冷却（cooldownProgress >= 1.0）
 * 如启用旋转：调用 RotationManager.lookAt() 平滑转向目标
 * 发送 PlayerInteractEntityC2SPacket.attack 攻击包
 * 如启用挥臂：发送 HandSwingC2SPacket
 * 重置玩家攻击计时
 * 标记 pendingSnapBack = true，下次 onPostTick 时还原视角
 * 典型用法：
 *
 * KillAura 主攻击逻辑
 *
 * AntiBot 中测试目标合法性
 *
 * AutoCrystal 先打人干扰
 *
 * 2.4 攻击后处理
 * onPostTick()
 *
 * 在 TickEvent.Post 中调用，执行视角还原。
 *
 * 用途：配合 pendingSnapBack 标记，在攻击后的下一 tick 自动调用 RotationManager.snapBack() 还原视角
 *
 * 典型调用位置：
 *
 * 模块的 @EventHandler TickEvent.Post 末尾
 *
 * 或者全局统一调用（建议在 RotationManager 管理的 TickEvent 监听中调用）
 *
 * 2.5 获取最近敌人
 * getClosestEnemy(double range)
 *
 * 在范围内找距离最近的敌人。
 *
 * 参数：range — 最大搜索距离
 *
 * 返回：最近的 PlayerEntity，无敌人则 null
 *
 * 典型用法：
 *
 * KillAura 单一目标模式
 *
 * AutoAnchor / AutoCrystal 先确定最近威胁
 *
 * 瞄准辅助类功能
 *
 * 2.6 攻击水晶（按方块位置）
 * attackCrystal(BlockPos pos, boolean rotate, boolean eatingPause)
 *
 * 攻击指定方块位置上的所有水晶。
 *
 * 参数：
 *
 * pos — 水晶所在的方块坐标
 *
 * rotate — 是否启用旋转
 *
 * eatingPause — 进食时是否暂停攻击（在方法内部未使用，建议模块侧自己检查）
 *
 * 内部行为：将 BlockPos 转为 Box 后调用 attackCrystal(Box, boolean, boolean)
 *
 * 典型用法：
 *
 * 已知水晶位置的快速攻击
 *
 * 2.7 攻击水晶（按包围盒）
 * attackCrystal(Box box, boolean rotate, boolean eatingPause)
 *
 * 攻击指定包围盒内所有的 End Crystal。
 *
 * 参数：
 *
 * box — 搜索区域包围盒
 *
 * rotate — 总旋转开关
 *
 * eatingPause — 进食暂停（同上，模块侧控制更佳）
 *
 * 行为流程：
 *
 * 遍历 box 内所有 EndCrystalEntity
 * 每个水晶调用 attackCrystalEntity(crystal, rotate)
 * 性能：使用独立 crystalTimer，两次水晶攻击间隔 100ms（约 2 tick）
 *
 * 典型用法：
 *
 * AutoCrystal 主攻击循环
 *
 * PistonCrystal 爆炸后清理
 *
 * 2.8 攻击单个水晶实体
 * attackCrystalEntity(EndCrystalEntity crystal, boolean rotate)
 *
 * 直接攻击一个水晶实体实例。
 *
 * 行为流程：
 *
 * 检查 crystalTimer 冷却（独立于实体攻击，100ms 间隔）
 * 计算眼睛到水晶碰撞盒最近点
 * 距离检查（上限 4.5 格）
 * 如启用旋转：RotationManager.lookAt() 平滑转向水晶，并标记 pendingSnapBack
 * 发送 PlayerInteractEntityC2SPacket.attack 攻击水晶
 * 挥臂 swingHand(MAIN_HAND)
 * 与实体攻击的差异：
 *
 * 冷却独立（不影响同时打人和打水晶的节奏）
 *
 * 攻击后不调用 resetLastAttackedTicks（水晶不算实体的攻击冷却）
 *
 * 典型用法：
 *
 * 大范围 attackCrystal(box) 内部自动调用
 *
 * 手动遍历水晶时单独调用
 *
 * 三、性能说明
 * 敌人缓存：getEnemies() 在同一 tick + 相同 range 下返回缓存结果，避免重复遍历世界实体
 *
 * 重置条件：tick 变化（player.age 改变）或 range 参数变化
 *
 * 平方距离比较：所有距离判断使用 squaredDistanceTo 或直接计算 dx*dx + dz*dz，避免 Math.sqrt 运算
 *
 * 局部变量缓存：减少重复 MinecraftClient 实例字段访问
 *
 * 独立水晶冷却：crystalTimer 与 breakTimer 分离，水晶攻击不会因实体攻击而延迟
 *
 * 四、典型模块调用示例
 * KillAura
 * text
 * 1. TickEvent.Post: 获取 target = getClosestEnemy(reach)
 * 2. 如果 target 有效: attack(target, rotate, delay, attackRotate, attackSwing)
 * 3. postTick: 调用 onPostTick() 还原视角
 * AutoCrystal
 * text
 * 1. TickEvent.Post: 获取 placePos（用 BlockUtil 计算放置位置）
 * 2. 放置水晶（用 InteractUtil.placeBlock）
 * 3. 延迟 2 tick 后: attackCrystal(new Box(placePos), rotate, eatingPause)
 * 4. postTick: 调用 onPostTick() 还原视角
 * Surround
 * text
 * 1. TickEvent.Post: 获取 enemies = getEnemies(range)
 * 2. 如果 enemies 非空: 用 BlockUtil 找 surround 位置
 * 3. 用 InteractUtil.placeBlock 放置方块（不调用 attack）
 * 五、注意事项
 * 必须调用 onPostTick()：否则 pendingSnapBack 始终不会被消费，视角可能卡在目标上
 *
 * attackRotate 需 rotate=true 才有效：rotate 是总开关，attackRotate 是子开关，两者都开启才会转头攻击
 *
 * 水晶冷却独立：crystalTimer=100ms 固定，不要在模块里额外加延迟
 *
 * 攻击距离设为 4.5：工具层支持 4.5，但 Grim 服务器建议模块层限制为 ≤3.0
 *
 * 好友系统待接入：isFriend() 目前返回 false，如果你有好友管理器，请在这里添加判断
 *
 * eatingPause 目前未在工具内部生效：如需进食暂停，在模块调用 attackCrystal 前自行判断 player.isUsingItem()
 */
