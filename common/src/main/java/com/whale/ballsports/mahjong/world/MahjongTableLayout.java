package com.whale.ballsports.mahjong.world;

/**
 * 3x3 自动麻将桌统一空间几何常量与纯 Java 射线-AABB 拾取算法：
 * MahjongTableRenderer、MahjongCrosshairController 与 JUnit 测试共用同一份物理坐标。
 */
public final class MahjongTableLayout {

    public static final float TABLE_RIM_TOP_Y = 1.040F;
    public static final float TABLE_FELT_Y = 1.010F;
    public static final float FELT_TOP_Y = TABLE_FELT_Y;
    public static final float FRAME_TOP_Y = TABLE_RIM_TOP_Y;
    public static final float FRAME_BOTTOM_Y = 0.905F;
    public static final float BELLY_BOTTOM_Y = 0.760F;

    public static final float FELT_HALF = 0.900F;
    public static final float TABLE_HALF = 0.980F;
    public static final float CONSOLE_HALF = 0.160F;

    public static final float SEAT_RADIUS = 1.305F;
    public static final float CHAIR_SEAT_Y = 0.545F;
    public static final float SEAT_ENTITY_OFFSET_Y = 0.465F;
    // MC 1.21.1 PlayerEntity 骑乘眼高：seatEntityY(0.465) + 0.25 - 0.60 + 1.62 = 1.735F（高出绒布 0.725F）
    public static final float SEATED_EYE_OFFSET_Y = 1.735F;

    // 四面升牌槽口精确区间（与绿绒布分块严密对齐，四角零重叠、零共面）
    public static final float WALL_SLOT_HALF_W = 0.538F;
    public static final float WALL_SLOT_INNER_Z = 0.545F;
    public static final float WALL_SLOT_OUTER_Z = 0.648F;

    // 黄金紧凑清晰牌张尺寸（14 张总宽 ~1.06F，视角张角 <= 72°）与面向视线仰倾角
    public static final float TILE_W = 0.073F;
    public static final float TILE_H = 0.104F;
    public static final float TILE_D = 0.046F;
    public static final float HAND_TILT_DEG = -20.0F;

    public static final float HAND_Z = 0.765F;
    public static final float HAND_GAP = 0.003F;
    public static final float DRAWN_GAP = 0.022F;
    public static final float WALL_Z = 0.596F;
    public static final float RIVER_Z0 = 0.265F;

    public static final double MAX_PICK_DISTANCE = 4.5D;

    public enum HitKind {
        NONE,
        CLOSED_TILE,
        DRAWN_TILE,
        CENTER_CONSOLE
    }

    public static final class RaycastHit {
        private final HitKind kind;
        private final int handIndex;
        private final double distance;

        public RaycastHit(HitKind kind, int handIndex, double distance) {
            this.kind = kind;
            this.handIndex = handIndex;
            this.distance = distance;
        }

        public static RaycastHit none() {
            return new RaycastHit(HitKind.NONE, -1, Double.MAX_VALUE);
        }

        public HitKind getKind() {
            return kind;
        }

        public int getHandIndex() {
            return handIndex;
        }

        public double getDistance() {
            return distance;
        }

        public boolean isHit() {
            return kind != HitKind.NONE;
        }
    }

    private MahjongTableLayout() {
    }

    public static float closedTileCenterX(int index, int closedCount, boolean hasDrawn) {
        float step = TILE_W + HAND_GAP;
        float totalW = Math.max(0, closedCount - 1) * step;
        float startX = -totalW * 0.5F - (hasDrawn ? TILE_W * 0.54F : 0.0F);
        return startX + index * step;
    }

    public static float drawnTileCenterX(int closedCount, boolean hasDrawn) {
        float step = TILE_W + HAND_GAP;
        float totalW = Math.max(0, closedCount - 1) * step;
        float startX = -totalW * 0.5F - (hasDrawn ? TILE_W * 0.54F : 0.0F);
        return startX + closedCount * step + DRAWN_GAP;
    }

    public static float riverTileCenterX(int riverIndex) {
        int col = riverIndex % 6;
        return -0.185F + col * 0.074F;
    }

    public static float riverTileCenterZ(int riverIndex) {
        int row = riverIndex / 6;
        return RIVER_Z0 + row * 0.100F;
    }

    /**
     * 将世界坐标向量从牌桌中心坐标系逆旋转到指定座位（0..3）局部坐标系。
     */
    public static void toSeatLocalXZ(int seat, double worldX, double worldZ, double[] outXZ) {
        switch (seat & 3) {
            case 0:
                outXZ[0] = worldX;
                outXZ[1] = worldZ;
                break;
            case 1:
                outXZ[0] = -worldZ;
                outXZ[1] = worldX;
                break;
            case 2:
                outXZ[0] = -worldX;
                outXZ[1] = -worldZ;
                break;
            case 3:
                outXZ[0] = worldZ;
                outXZ[1] = -worldX;
                break;
            default:
                outXZ[0] = worldX;
                outXZ[1] = worldZ;
                break;
        }
    }

    /**
     * 执行玩家准心射线对立起手牌、摸入牌与桌面中央骰子控制台的精确拾取。
     */
    public static RaycastHit raycastTableTarget(double tableCenterX,
                                                double tableBottomY,
                                                double tableCenterZ,
                                                int viewerSeat,
                                                double eyeX,
                                                double eyeY,
                                                double eyeZ,
                                                double dirX,
                                                double dirY,
                                                double dirZ,
                                                int closedCount,
                                                boolean hasDrawn,
                                                boolean allowCenterConsole) {
        double dirLen = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
        if (dirLen < 1.0E-6) {
            return RaycastHit.none();
        }
        double ndx = dirX / dirLen;
        double ndy = dirY / dirLen;
        double ndz = dirZ / dirLen;

        double relOx = eyeX - tableCenterX;
        double relOy = eyeY - tableBottomY;
        double relOz = eyeZ - tableCenterZ;

        double bestT = Double.MAX_VALUE;
        HitKind bestKind = HitKind.NONE;
        int bestIndex = -1;

        if (viewerSeat >= 0 && viewerSeat < 4) {
            double[] localO = new double[2];
            double[] localD = new double[2];
            toSeatLocalXZ(viewerSeat, relOx, relOz, localO);
            toSeatLocalXZ(viewerSeat, ndx, ndz, localD);

            // 精确匹配实体立牌绕底边 (FELT_TOP_Y + 0.004, HAND_Z) 旋转 HAND_TILT_DEG 的 OBB 逆变换
            double pivotY = FELT_TOP_Y + 0.004;
            double pivotZ = HAND_Z;
            double alpha = Math.toRadians(HAND_TILT_DEG);
            double cosA = Math.cos(alpha);
            double sinA = Math.sin(alpha);
            double oyp = relOy - pivotY;
            double ozp = localO[1] - pivotZ;
            double rotOy = oyp * cosA + ozp * sinA;
            double rotOz = -oyp * sinA + ozp * cosA;
            double rotDy = ndy * cosA + localD[1] * sinA;
            double rotDz = -ndy * sinA + localD[1] * cosA;

            double minY = -0.004;
            double maxY = TILE_H + 0.060;
            double minZ = -TILE_D * 0.50;
            double maxZ = TILE_D * 0.50;
            double halfW = TILE_W * 0.5 + 0.0005;

            for (int i = 0; i < closedCount; i++) {
                double cx = closedTileCenterX(i, closedCount, hasDrawn);
                double t = intersectRayBox(
                    localO[0], rotOy, rotOz,
                    localD[0], rotDy, rotDz,
                    cx - halfW, minY, minZ,
                    cx + halfW, maxY, maxZ,
                    MAX_PICK_DISTANCE
                );
                if (t >= 0.0 && t < bestT) {
                    bestT = t;
                    bestKind = HitKind.CLOSED_TILE;
                    bestIndex = i;
                }
            }

            if (hasDrawn) {
                double cx = drawnTileCenterX(closedCount, true);
                double t = intersectRayBox(
                    localO[0], rotOy, rotOz,
                    localD[0], rotDy, rotDz,
                    cx - halfW, minY, minZ,
                    cx + halfW, maxY, maxZ,
                    MAX_PICK_DISTANCE
                );
                if (t >= 0.0 && t < bestT) {
                    bestT = t;
                    bestKind = HitKind.DRAWN_TILE;
                    bestIndex = closedCount;
                }
            }
        }

        if (allowCenterConsole) {
            double t = intersectRayBox(
                relOx, relOy, relOz,
                ndx, ndy, ndz,
                -CONSOLE_HALF, FELT_TOP_Y - 0.02, -CONSOLE_HALF,
                CONSOLE_HALF, FELT_TOP_Y + 0.08, CONSOLE_HALF,
                MAX_PICK_DISTANCE
            );
            if (t >= 0.0 && t < bestT) {
                bestT = t;
                bestKind = HitKind.CENTER_CONSOLE;
                bestIndex = -1;
            }
        }

        return bestKind == HitKind.NONE ? RaycastHit.none() : new RaycastHit(bestKind, bestIndex, bestT);
    }

    /**
     * 标准 Slab 射线-AABB 相交测试，返回命中距离 t >= 0，未命中返回 -1。
     */
    public static double intersectRayBox(double ox, double oy, double oz,
                                         double dx, double dy, double dz,
                                         double minX, double minY, double minZ,
                                         double maxX, double maxY, double maxZ,
                                         double maxDist) {
        double tmin = 0.0;
        double tmax = maxDist;

        if (Math.abs(dx) < 1.0E-9) {
            if (ox < minX || ox > maxX) {
                return -1.0;
            }
        } else {
            double inv = 1.0 / dx;
            double t1 = (minX - ox) * inv;
            double t2 = (maxX - ox) * inv;
            if (t1 > t2) {
                double tmp = t1;
                t1 = t2;
                t2 = tmp;
            }
            tmin = Math.max(tmin, t1);
            tmax = Math.min(tmax, t2);
            if (tmin > tmax) {
                return -1.0;
            }
        }

        if (Math.abs(dy) < 1.0E-9) {
            if (oy < minY || oy > maxY) {
                return -1.0;
            }
        } else {
            double inv = 1.0 / dy;
            double t1 = (minY - oy) * inv;
            double t2 = (maxY - oy) * inv;
            if (t1 > t2) {
                double tmp = t1;
                t1 = t2;
                t2 = tmp;
            }
            tmin = Math.max(tmin, t1);
            tmax = Math.min(tmax, t2);
            if (tmin > tmax) {
                return -1.0;
            }
        }

        if (Math.abs(dz) < 1.0E-9) {
            if (oz < minZ || oz > maxZ) {
                return -1.0;
            }
        } else {
            double inv = 1.0 / dz;
            double t1 = (minZ - oz) * inv;
            double t2 = (maxZ - oz) * inv;
            if (t1 > t2) {
                double tmp = t1;
                t1 = t2;
                t2 = tmp;
            }
            tmin = Math.max(tmin, t1);
            tmax = Math.min(tmax, t2);
            if (tmin > tmax) {
                return -1.0;
            }
        }

        return tmax >= tmin && tmin <= maxDist ? tmin : -1.0;
    }
}
