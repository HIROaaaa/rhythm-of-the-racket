package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 3x3 自动麻将桌统一空间几何常量与纯 Java 射线-AABB 拾取算法：
 * MahjongTableRenderer、MahjongCrosshairController 与 JUnit 测试共用同一份物理坐标。
 */
public final class MahjongTableLayout {

    public static final float TABLE_RIM_TOP_Y = 0.975F;
    public static final float TABLE_FELT_Y = 0.945F;
    public static final float FELT_TOP_Y = TABLE_FELT_Y;
    public static final float FRAME_TOP_Y = TABLE_RIM_TOP_Y;
    public static final float FRAME_BOTTOM_Y = 0.840F;
    public static final float BELLY_BOTTOM_Y = 0.695F;

    public static final float FELT_HALF = 0.900F;
    public static final float INNER_WOOD_EDGE = FELT_HALF - 0.015F - 0.001F; // 0.884F，内圈木压条内沿
    public static final float TABLE_HALF = 0.980F;
    public static final float CONSOLE_HALF = 0.160F;

    public static final float SEAT_RADIUS = 1.305F;
    public static final float CHAIR_SEAT_Y = 0.665F;
    // 骑乘臀部接触基准贴合坐垫表面 -0.020F（0.645F）；Player 自身 VEHICLE_ATTACHMENT_POS=+0.60 -> y=+0.045F, eye=+1.665F
    public static final float SEAT_ENTITY_OFFSET_Y = CHAIR_SEAT_Y - 0.020F;
    public static final float SEATED_EYE_OFFSET_Y = 1.665F;

    // 四面升牌槽口精确区间（与绿绒布分块严密对齐，四角零重叠、零共面）
    public static final float WALL_SLOT_HALF_W = 0.538F;
    public static final float WALL_SLOT_INNER_Z = 0.545F;
    public static final float WALL_SLOT_OUTER_Z = 0.648F;

    // 黄金紧凑清晰牌张尺寸（14 张总宽 ~1.06F，视角张角 <= 72°）与面向视线仰倾角
    public static final float TILE_W = 0.073F;
    public static final float TILE_H = 0.104F;
    public static final float TILE_D = 0.046F;
    public static final float HAND_TILT_DEG = -20.0F;

    public static final float HAND_Z = 0.735F;
    public static final float HAND_GAP = 0.003F;
    public static final float DRAWN_GAP = 0.022F;
    public static final float WALL_Z = 0.596F;
    public static final float RIVER_Z0 = 0.265F;

    // 吃/碰/杠副露贴边几何参数（紧贴木质内边框，留 0.010F 自然微隙，前右角超宽自动折排右框）
    public static final float MELD_RIM_GAP = 0.010F;
    public static final float MELD_TILE_W = TILE_W * 0.92F;
    public static final float MELD_TILE_L = TILE_H * 0.90F;
    public static final float MELD_TILE_T = TILE_D * 0.85F;
    private static final float MELD_TILE_GAP = 0.002F;
    public static final float MELD_GROUP_GAP = 0.016F;
    public static final float MELD_FRONT_Z = INNER_WOOD_EDGE - MELD_RIM_GAP - MELD_TILE_L * 0.5F;
    public static final float MELD_RIGHT_X = INNER_WOOD_EDGE - MELD_RIM_GAP - MELD_TILE_L * 0.5F;
    public static final float MELD_FRONT_SAFE_MIN_X = 0.240F;
    public static final float HAND_MELD_SAFETY_GAP = 0.065F;

    // 东家标记、听牌提示条与四家状态标签的安全无牌区坐标（距 24 张弃牌河与牌墙均保留清晰留白，零重合）
    public static final float SEAT_LABEL_LOCAL_X = -0.395F;
    public static final float SEAT_LABEL_LOCAL_Z = 0.395F;
    public static final float SEAT_LABEL_BOUND_RADIUS = 0.110F;
    public static final float DEALER_BADGE_LOCAL_X = -0.292F;
    public static final float DEALER_BADGE_LOCAL_Z = 0.506F;
    public static final float DEALER_BADGE_SIZE = 0.050F;
    public static final float TENPAI_BAR_LOCAL_X = -0.155F;
    public static final float TENPAI_BAR_LOCAL_Z = 0.191F;
    public static final float TENPAI_BAR_W = 0.064F;
    public static final float TENPAI_BAR_D = 0.012F;

    public static final double MAX_PICK_DISTANCE = 4.5D;

    public static final class MeldGroup {
        private final int count;
        private final int sideways;
        private final int calledIndex;
        private final boolean stacked;

        public MeldGroup(MeldType type, int owner, int source, int calledIndex) {
            stacked = type == MeldType.JIA_GANG;
            count = stacked ? 3 : type.getTileCount();
            int relative = (source - owner) & 3;
            // Seat order advances toward the player on the right.
            sideways = type == MeldType.AN_GANG ? -1 : type == MeldType.CHI ? 0
                : relative == 1 ? count - 1 : relative == 2 ? 1 : 0;
            this.calledIndex = type == MeldType.CHI && calledIndex >= 0 && calledIndex < count ? calledIndex : 0;
        }

        private int tileAt(int slot) {
            if (calledIndex == 0) return slot;
            return slot == 0 ? calledIndex : slot <= calledIndex ? slot - 1 : slot;
        }
    }

    public static final class MeldTilePlacement {
        private final int meldIndex;
        private final int tileIndex;
        private final float centerX;
        private final float centerZ;
        private final float sizeX;
        private final float sizeZ;
        private final float rotYDeg;
        private final boolean cornerWrapped;
        private final float lift;

        public MeldTilePlacement(int meldIndex, int tileIndex, float centerX, float centerZ,
                                 float sizeX, float sizeZ, float rotYDeg, boolean cornerWrapped, float lift) {
            this.meldIndex = meldIndex;
            this.tileIndex = tileIndex;
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.sizeX = sizeX;
            this.sizeZ = sizeZ;
            this.rotYDeg = rotYDeg;
            this.cornerWrapped = cornerWrapped;
            this.lift = lift;
        }

        public float getLift() { return lift; }
        public int getMeldIndex() { return meldIndex; }
        public int getTileIndex() { return tileIndex; }
        public float getCenterX() { return centerX; }
        public float getCenterZ() { return centerZ; }
        public float getSizeX() { return sizeX; }
        public float getSizeZ() { return sizeZ; }
        public float getRotYDeg() { return rotYDeg; }
        public boolean isCornerWrapped() { return cornerWrapped; }
    }

    public static final class MeldLayoutResult {
        private final List<MeldTilePlacement> tiles;
        private final float frontMinX;

        public MeldLayoutResult(List<MeldTilePlacement> tiles, float frontMinX) {
            this.tiles = Collections.unmodifiableList(tiles);
            this.frontMinX = frontMinX;
        }

        public List<MeldTilePlacement> getTiles() { return tiles; }
        public float getFrontMinX() { return frontMinX; }
    }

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

    public static MeldLayoutResult computeMeldLayout(MeldGroup... groups) {
        List<MeldTilePlacement> out = new ArrayList<MeldTilePlacement>();
        float edge = INNER_WOOD_EDGE - MELD_RIM_GAP;
        float frontMinX = edge;
        float rightMaxZ = edge - MELD_TILE_L - 0.018F;
        boolean wrapped = false;
        for (int m = 0; m < groups.length; m++) {
            MeldGroup group = groups[m];
            float width = (group.count - 1) * (MELD_TILE_W + MELD_TILE_GAP)
                + (group.sideways < 0 ? MELD_TILE_W : MELD_TILE_L);
            float left = frontMinX - (m == 0 ? 0 : MELD_GROUP_GAP) - width;
            if (left < MELD_FRONT_SAFE_MIN_X) wrapped = true;
            // Local +X points to the right. After turning the corner it points toward -Z.
            float cursor = wrapped ? rightMaxZ : left;
            MeldTilePlacement base = null;
            for (int i = 0; i < group.count; i++) {
                boolean sideways = i == group.sideways;
                float w = sideways ? MELD_TILE_L : MELD_TILE_W;
                float d = sideways ? MELD_TILE_W : MELD_TILE_L;
                float x = wrapped ? edge - d / 2 : cursor + w / 2;
                float z = wrapped ? cursor - w / 2 : edge - d / 2;
                float yaw = (wrapped ? 90F : 0F) + (sideways ? 90F : 0F);
                MeldTilePlacement tile = new MeldTilePlacement(m, group.tileAt(i), x, z,
                    wrapped ? d : w, wrapped ? w : d, yaw, wrapped, 0F);
                out.add(tile);
                if (sideways) base = tile;
                cursor += (wrapped ? -1 : 1) * (w + MELD_TILE_GAP);
            }
            if (group.stacked) {
                out.add(new MeldTilePlacement(m, 3, base.centerX, base.centerZ, base.sizeX,
                    base.sizeZ, base.rotYDeg, wrapped, MELD_TILE_T));
            }
            if (wrapped) rightMaxZ -= width + MELD_GROUP_GAP;
            else frontMinX = left;
        }
        return new MeldLayoutResult(out, frontMinX);
    }

    public static float computeHandShiftX(int closedCount, boolean hasDrawn, MeldLayoutResult layout) {
        if (layout.getTiles().isEmpty() || (closedCount <= 0 && !hasDrawn)) return 0.0F;
        float rawMaxX = hasDrawn
            ? (drawnTileCenterX(closedCount, true) + TILE_W * 0.5F)
            : (closedTileCenterX(closedCount - 1, closedCount, false) + TILE_W * 0.5F);
        float rawMinX = closedCount > 0
            ? (closedTileCenterX(0, closedCount, hasDrawn) - TILE_W * 0.5F)
            : (rawMaxX - TILE_W);
        float safeMaxHandX = Math.min(
            layout.getFrontMinX() - HAND_MELD_SAFETY_GAP,
            MELD_RIGHT_X - MELD_TILE_L * 0.5F - HAND_MELD_SAFETY_GAP
        );
        if (rawMaxX <= safeMaxHandX) {
            return 0.0F;
        }
        float neededShift = safeMaxHandX - rawMaxX;
        float minLeftAllowed = -(INNER_WOOD_EDGE - 0.025F);
        if (rawMinX + neededShift < minLeftAllowed) {
            neededShift = minLeftAllowed - rawMinX;
        }
        return neededShift;
    }

    public static float closedTileCenterX(int index, int closedCount, boolean hasDrawn) {
        return closedTileCenterX(index, closedCount, hasDrawn, 0.0F);
    }

    public static float closedTileCenterX(int index, int closedCount, boolean hasDrawn, float handShiftX) {
        float step = TILE_W + HAND_GAP;
        float totalW = Math.max(0, closedCount - 1) * step;
        float startX = -totalW * 0.5F - (hasDrawn ? TILE_W * 0.54F : 0.0F) + handShiftX;
        return startX + index * step;
    }

    public static float drawnTileCenterX(int closedCount, boolean hasDrawn) {
        return drawnTileCenterX(closedCount, hasDrawn, 0.0F);
    }

    public static float drawnTileCenterX(int closedCount, boolean hasDrawn, float handShiftX) {
        float step = TILE_W + HAND_GAP;
        float totalW = Math.max(0, closedCount - 1) * step;
        float startX = -totalW * 0.5F - (hasDrawn ? TILE_W * 0.54F : 0.0F) + handShiftX;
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
     * 将指定座位（0..3）局部坐标系 (lx, lz) 旋转回牌桌中心世界平面偏移 (wx, wz)，与 {@link #toSeatLocalXZ} 互为精确逆变换。
     */
    public static void seatLocalToWorldXZ(int seat, float lx, float lz, float[] outXZ) {
        switch (seat & 3) {
            case 0:
                outXZ[0] = lx;
                outXZ[1] = lz;
                break;
            case 1:
                outXZ[0] = lz;
                outXZ[1] = -lx;
                break;
            case 2:
                outXZ[0] = -lx;
                outXZ[1] = -lz;
                break;
            case 3:
                outXZ[0] = -lz;
                outXZ[1] = lx;
                break;
            default:
                outXZ[0] = lx;
                outXZ[1] = lz;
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
        return raycastTableTarget(
            tableCenterX, tableBottomY, tableCenterZ,
            viewerSeat, eyeX, eyeY, eyeZ, dirX, dirY, dirZ,
            closedCount, hasDrawn, 0.0F, allowCenterConsole
        );
    }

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
                                                float handShiftX,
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
                double cx = closedTileCenterX(i, closedCount, hasDrawn, handShiftX);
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
                double cx = drawnTileCenterX(closedCount, true, handShiftX);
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

    /**
     * 将 3×3 麻将多方块外围子格索引 (dx, dz ∈ [0..2]) 映射为沙发座次 (0..3)，非沙发格返回 -1。
     */
    public static int seatForPartOffset(int dx, int dz) {
        if (dx == 1 && dz == 2) {
            return 0;
        }
        if (dx == 2 && dz == 1) {
            return 1;
        }
        if (dx == 1 && dz == 0) {
            return 2;
        }
        if (dx == 0 && dz == 1) {
            return 3;
        }
        return -1;
    }
}
