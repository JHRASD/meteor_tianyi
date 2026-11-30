package com.example.addon.utils.math;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

public class PredictUtil {
    public static Vec3d getPos(PlayerEntity player, int ticks) {
        if (ticks <= 0) return player.getPos();
        return getPos(player, 0.42, ticks, 3, true, true, false, true);
    }

    public static Vec3d getPos(PlayerEntity e, double maxMotionY, int ticks, int simulation,
                               boolean step, boolean doubleStep, boolean jump, boolean inBlockPause) {
        if (inBlockPause && !e.getWorld().isSpaceEmpty(e, e.getBoundingBox().contract(0.0625))) {
            return e.getPos();
        }

        double vx = e.getVelocity().x;
        double vy = Math.min(e.getVelocity().y, maxMotionY);
        double vz = e.getVelocity().z;

        double mx = vx, my = vy, mz = vz;
        double x = e.getX(), y = e.getY(), z = e.getZ();
        double lastX = x, lastY = y, lastZ = z;

        if (mx == 0.0 && my == 0.0 && mz == 0.0) return new Vec3d(x, y, z);

        for (int tick = 0; tick < ticks; tick++) {
            lastX = x; lastY = y; lastZ = z;
            boolean moved = false;
            boolean fell = false;

            outer:
            for (int yTime = simulation; yTime >= 0; yTime--) {
                double yf = (double) yTime / simulation;
                for (int xTime = simulation; xTime >= 0; xTime--) {
                    double xf = (double) xTime / simulation;

                    double tx = lastX + mx * xf;
                    double ty = lastY + my * yf;
                    double tz = lastZ + mz * xf;

                    if (canMove(e, tx, ty, tz)) {
                        if (Math.abs(mx * xf) + Math.abs(mz * xf) + Math.abs(my * yf) <= 0.05) {
                            // 检测一步上坡
                            if (step && !canMove(e, lastX + vx, lastY, lastZ + vz)
                                && canMove(e, lastX + vx, lastY + 1.1, lastZ + vz)) {
                                y += 1.05;
                                my = 0.03;
                                for (int yt = simulation; yt >= 0; yt--) {
                                    double yf2 = (double) yt / simulation;
                                    for (int xt = simulation; xt >= 0; xt--) {
                                        double xf2 = (double) xt / simulation;
                                        double ttx = lastX + mx * xf2;
                                        double tty = lastY + my * yf2;
                                        double ttz = lastZ + mz * xf2;
                                        if (canMove(e, ttx, tty, ttz)) {
                                            moved = true;
                                            x = lastX + mx * xf2;
                                            z = lastZ + mz * xf2;
                                            if (yt <= 0) break outer;
                                            y = lastY + my * yf2;
                                            fell = true;
                                            break outer;
                                        }
                                    }
                                }
                            }
                            // 检测两步上坡
                            else if (doubleStep && !canMove(e, lastX + vx, lastY, lastZ + vz)
                                && canMove(e, lastX + vx, lastY + 2.1, lastZ + vz)) {
                                y += 2.05;
                                my = 0.03;
                                for (int yt = simulation; yt >= 0; yt--) {
                                    double yf2 = (double) yt / simulation;
                                    for (int xt = simulation; xt >= 0; xt--) {
                                        double xf2 = (double) xt / simulation;
                                        double ttx = lastX + mx * xf2;
                                        double tty = lastY + my * yf2;
                                        double ttz = lastZ + mz * xf2;
                                        if (canMove(e, ttx, tty, ttz)) {
                                            moved = true;
                                            x = lastX + mx * xf2;
                                            z = lastZ + mz * xf2;
                                            if (yt <= 0) break outer;
                                            y = lastY + my * yf2;
                                            fell = true;
                                            break outer;
                                        }
                                    }
                                }
                            }
                            return new Vec3d(lastX, lastY, lastZ);
                        }
                        // 正常移动
                        moved = true;
                        x = lastX + mx * xf;
                        z = lastZ + mz * xf;
                        if (yTime <= 0) break outer;
                        y = lastY + my * yf;
                        fell = true;
                        break outer;
                    }
                }
            }

            if (!moved) return new Vec3d(lastX, lastY, lastZ);

            if (!e.isFallFlying()) {
                mx *= 0.99;
                my *= 0.99;
                mz *= 0.99;
                my -= 0.05;
            }
            if (!fell) {
                if (e.isOnGround()) {
                    mx = vx; mz = vz; my = 0;
                } else if (jump) {
                    mx = vx; mz = vz; my = 0.333;
                } else {
                    my = 0;
                }
            }
        }
        return new Vec3d(x, y, z);
    }

    private static boolean canMove(PlayerEntity player, double x, double y, double z) {
        Box box = player.getDimensions(player.getPose()).getBoxAt(x, y, z);
        return !player.getWorld().isSpaceEmpty(player, box);
    }
}
