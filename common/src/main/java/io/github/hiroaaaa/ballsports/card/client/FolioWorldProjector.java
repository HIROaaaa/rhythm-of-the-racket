package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.BoardMotion;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * World-to-screen 3D-&gt;2D projector and 3D tabletop Sanguosha zone picker for Spirit Folios.
 *
 * <p>Shared by {@link FolioHudRenderer} (overhead floating plaques), {@link FolioTableRenderer}
 * (exact 3D personal card zone coordinates), and {@link FolioActionScreen} (mouse hover details,
 * drag targeting, and glowing Bezier arrow magnetic snap onto 3D hero cards &amp; overhead plaques).</p>
 */
final class FolioWorldProjector {
    // Local -Z points out towards the seat. Keep adjacent mats disjoint at the corners.
    static final double SEAT_ZONE_Z = -0.71D;
    static final double SEAT_ZONE_W = 0.94D;
    static final double SEAT_ZONE_D = 0.46D;
    static final double HERO_X = 0;
    static final double HERO_Z = SEAT_ZONE_Z;
    static final double HERO_W = 0.26D;
    static final double HERO_D = 0.39D;
    static final double GEAR_X = 0.30D;
    static final double STATUS_X = -GEAR_X;
    static final double CARD_W = 0.132D;
    static final double CARD_D = 1.5D * CARD_W;

    static double slotX(boolean gear, int index) {
        return (gear ? GEAR_X : STATUS_X) + (index % 2 == 0 ? 0.075D : -0.075D);
    }

    static double slotZ(int index) {
        return SEAT_ZONE_Z + (index < 2 ? 0.105D : -0.105D);
    }

    // CardTableRenderer lifts the board mesh from its local felt plane to BoardMotion.SURFACE.
    static final double BOARD_LIFT = BoardMotion.SURFACE - 0.985D;
    static final double CARD_LOCAL_Y = 0.992D;
    static final double CARD_WORLD_Y = CARD_LOCAL_Y + BOARD_LIFT;

    static final class ScreenPos {
        final float sx;
        final float sy;
        final float depth;
        final boolean visible;

        ScreenPos(float sx, float sy, float depth, boolean visible) {
            this.sx = sx;
            this.sy = sy;
            this.depth = depth;
            this.visible = visible;
        }
    }

    enum PickPart {
        NONE, HERO_CARD, GEAR_CARD, STATUS_CARD, SEAT_ZONE
    }

    static final class TablePick {
        static final TablePick NONE = new TablePick(-1, PickPart.NONE, -1, null);

        final int seat;
        final PickPart part;
        final int slotIndex;
        final FolioSyncSnapshot.CardEntry card;

        TablePick(int seat, PickPart part, int slotIndex, FolioSyncSnapshot.CardEntry card) {
            this.seat = seat;
            this.part = part;
            this.slotIndex = slotIndex;
            this.card = card;
        }
    }

    private FolioWorldProjector() {
    }

    /**
     * Maps a gear card to its Sanguosha visual slot row:
     * 0 = Weapon (Crossbow/Sword/Trident), 1 = Armor (Diamond Chestplate),
     * 2 = Mount (Horse/Camel), 3 = Special Treasure (Totem of Undying).
     */
    static int visualGearSlot(FolioId kind) {
        if (kind == null) return 0;
        if (kind.equals(Card.TOTEM)) return 3;
        if (kind.equals(Card.HORSE) || kind.equals(Card.CAMEL)) return 2;
        if (kind.equals(Card.PLATE)) return 1;
        return 0;
    }

    static FolioSyncSnapshot.CardEntry gearInVisualSlot(FolioSyncSnapshot.PublicSeat seat, int visualSlot) {
        if (seat == null || seat.gear.isEmpty()) return null;
        for (int i = 0; i < seat.gear.size(); i++) {
            FolioSyncSnapshot.CardEntry e = seat.gear.get(i);
            if (visualGearSlot(e.kindId()) == visualSlot) {
                return e;
            }
        }
        return null;
    }

    static double tableFacingYaw(CardTableBlockEntity table) {
        Direction front = table.getCachedState().get(Properties.HORIZONTAL_FACING);
        return -Math.atan2(front.getOffsetX(), -front.getOffsetZ());
    }

    /** Transforms seat-local (sx, sz) into table-local (tx, tz) for seat 0..3. */
    static double seatToTableX(int seat, double sx, double sz) {
        double a = -seat * Math.PI * 0.5D;
        return sx * Math.cos(a) + sz * Math.sin(a);
    }

    static double seatToTableZ(int seat, double sx, double sz) {
        double a = -seat * Math.PI * 0.5D;
        return -sx * Math.sin(a) + sz * Math.cos(a);
    }

    /** Transforms table-local (tx, ty, tz) into world coordinates. */
    static Vec3d tableLocalToWorld(CardTableBlockEntity table, double tx, double ty, double tz) {
        double yaw = tableFacingYaw(table);
        double cos = Math.cos(yaw);
        double sin = Math.sin(yaw);
        BlockPos pos = table.getPos();
        double wx = pos.getX() + 0.5D + tx * cos + tz * sin;
        double wy = pos.getY() + ty;
        double wz = pos.getZ() + 0.5D - tx * sin + tz * cos;
        return new Vec3d(wx, wy, wz);
    }

    /** World position of seat's 3D Hero Card center on the tabletop. */
    static Vec3d seatHeroCardWorldPos(CardTableBlockEntity table, int seat) {
        double tx = seatToTableX(seat, HERO_X, HERO_Z);
        double tz = seatToTableZ(seat, HERO_X, HERO_Z);
        return tableLocalToWorld(table, tx, CARD_WORLD_Y, tz);
    }

    /** World position above a seated player/maid's head (or seat edge in top-down view). */
    static Vec3d seatHeadWorldPos(MinecraftClient mc, CardTableBlockEntity table, int seat,
                                  float delta, boolean topDown) {
        if (topDown) {
            double tx = seatToTableX(seat, 0.0D, -1.34D);
            double tz = seatToTableZ(seat, 0.0D, -1.34D);
            return tableLocalToWorld(table, tx, 1.48D, tz);
        }
        LivingEntity rider = findSeatedEntity(mc, table, seat);
        if (rider != null) {
            double ex = MathHelper.lerp(delta, rider.prevX, rider.getX());
            double ey = MathHelper.lerp(delta, rider.prevY, rider.getY());
            double ez = MathHelper.lerp(delta, rider.prevZ, rider.getZ());
            double headTop = ey + Math.max(1.20D, rider.getHeight()) + 0.34D;
            return new Vec3d(ex, headTop, ez);
        }
        // Fallback for virtual AI seat without physical mob entity
        double tx = seatToTableX(seat, 0.0D, -1.60D);
        double tz = seatToTableZ(seat, 0.0D, -1.60D);
        return tableLocalToWorld(table, tx, 1.88D, tz);
    }

    static LivingEntity findSeatedEntity(MinecraftClient mc, CardTableBlockEntity table, int seat) {
        if (mc == null || mc.world == null || table == null) return null;
        UUID occ = table.occupant(seat);
        if (occ == null) return null;
        PlayerEntity player = mc.world.getPlayerByUuid(occ);
        if (player != null) return player;
        BlockPos pos = table.getPos();
        Box search = new Box(pos.getX() - 3.5D, pos.getY() - 1.5D, pos.getZ() - 3.5D,
                pos.getX() + 4.5D, pos.getY() + 4.5D, pos.getZ() + 4.5D);
        List<LivingEntity> list = LoadedArea.entities(mc.world, LivingEntity.class, search,
                e -> e != null && occ.equals(e.getUuid()));
        return list.isEmpty() ? null : list.get(0);
    }

    static double bodyDistance(Box box, Vec3d origin, Vec3d end) {
        if (box.contains(origin)) return Double.POSITIVE_INFINITY;
        Vec3d hit = box.raycast(origin, end).orElse(null);
        return hit == null ? Double.POSITIVE_INFINITY : hit.squaredDistanceTo(origin);
    }

    static int pickBody(MinecraftClient mc, CardTableBlockEntity table, double mx, double my, int mask) {
        Vec3d origin = mc.gameRenderer.getCamera().getPos();
        Vec3d end = origin.add(TableTopDownCamera.cursorRay(mc, mx, my).multiply(14));
        double closest = Double.POSITIVE_INFINITY;
        int picked = -1;
        for (int seat = 0; seat < 4; seat++) {
            if ((mask & (1 << seat)) == 0) continue;
            LivingEntity rider = findSeatedEntity(mc, table, seat);
            if (rider == null) continue;
            double distance = bodyDistance(rider.getBoundingBox(), origin, end);
            if (distance < closest) {
                closest = distance;
                picked = seat;
            }
        }
        return picked;
    }

    /** Projects a world coordinate into scaled Minecraft GUI pixels using live camera &amp; FOV. */
    static ScreenPos project(MinecraftClient mc, Vec3d worldPos, int sw, int sh) {
        if (mc == null || mc.gameRenderer == null || mc.gameRenderer.getCamera() == null || worldPos == null) {
            return new ScreenPos(0, 0, -1, false);
        }
        Camera cam = mc.gameRenderer.getCamera();
        return project(worldPos.x, worldPos.y, worldPos.z, cam.getPos(), cam.getRotation(),
                TableTopDownCamera.currentWorldFovDeg(), sw, sh);
    }

    /**
     * Pure-math 3D-&gt;2D perspective projection for MC 1.20.1 {@link Camera#getRotation()}
     * (local +Z forwards, +X left / -X right, +Y up; exact inverse of {@link TableTopDownCamera#cursorRay}).
     */
    static ScreenPos project(double wx, double wy, double wz, Vec3d camPos, Quaternionf camRot,
                             double fovDeg, int sw, int sh) {
        if (camPos == null || camRot == null || sw <= 0 || sh <= 0) {
            return new ScreenPos(0, 0, -1, false);
        }
        Vector3f v = new Vector3f((float) (wx - camPos.x), (float) (wy - camPos.y), (float) (wz - camPos.z));
        Quaternionf inv = new Quaternionf(camRot).conjugate();
        v.rotate(inv);
        float depth = v.z;
        if (depth <= 0.12F) {
            return new ScreenPos(0, 0, depth, false);
        }
        double clampedFov = Math.max(15.0D, Math.min(130.0D, fovDeg));
        double scale = Math.tan(Math.toRadians(clampedFov * 0.5D)) / sh;
        float sx = (float) ((sw + (-v.x / depth) / scale) * 0.5D);
        float sy = (float) ((sh - (v.y / depth) / scale) * 0.5D);
        boolean visible = sx >= -110.0F && sx <= sw + 110.0F && sy >= -80.0F && sy <= sh + 80.0F;
        return new ScreenPos(sx, sy, depth, visible);
    }

    /** Distance-clamped plaque scale so nearby models are never obscured and distant plaques stay sharp. */
    static float plaqueScale(float depth, boolean topDown) {
        if (topDown) {
            return MathHelper.clamp(3.25F / Math.max(1.5F, depth), 0.78F, 0.96F);
        }
        return MathHelper.clamp(2.85F / Math.max(1.2F, depth), 0.78F, 1.06F);
    }

    /**
     * Raycasts mouse coordinates onto the 3D tabletop Sanguosha zones (works identically in first-person
     * and {@code U} top-down view) to pick a seat's Hero Card, Equipment Card, Delayed Status Card, or Seat Zone.
     */
    static TablePick pickTableElement(MinecraftClient mc, CardTableBlockEntity table,
                                      FolioSyncSnapshot.PublicView pub, double mx, double my) {
        if (mc == null || table == null || pub == null || mc.gameRenderer == null
                || mc.gameRenderer.getCamera() == null) {
            return TablePick.NONE;
        }
        Camera cam = mc.gameRenderer.getCamera();
        Vec3d origin = cam.getPos();
        Vec3d dir = TableTopDownCamera.cursorRay(mc, mx, my);
        if (dir.y >= -1.0e-4D) {
            return TablePick.NONE;
        }
        double planeY = table.getPos().getY() + CARD_WORLD_Y;
        double t = (planeY - origin.y) / dir.y;
        if (t <= 0.05D || t > 14.0D) {
            return TablePick.NONE;
        }
        double hitX = origin.x + dir.x * t - (table.getPos().getX() + 0.5D);
        double hitZ = origin.z + dir.z * t - (table.getPos().getZ() + 0.5D);

        // Rotate world offset back into table-local space (inverse of tableFacingYaw)
        double invYaw = -tableFacingYaw(table);
        double cos = Math.cos(invYaw);
        double sin = Math.sin(invYaw);
        double tx = hitX * cos + hitZ * sin;
        double tz = -hitX * sin + hitZ * cos;

        if (Math.abs(tx) > 1.05D || Math.abs(tz) > 1.05D) {
            return TablePick.NONE;
        }

        for (int seat = 0; seat < 4; seat++) {
            double a = seat * Math.PI * 0.5D;
            double ca = Math.cos(a);
            double sa = Math.sin(a);
            double sx = tx * ca + tz * sa;
            double sz = -tx * sa + tz * ca;

            if (Math.abs(sx) > SEAT_ZONE_W * 0.52D || Math.abs(sz - SEAT_ZONE_Z) > SEAT_ZONE_D * 0.54D) {
                continue;
            }
            FolioSyncSnapshot.PublicSeat ps = pub.seats[seat];
            // 1. Check Hero Card (0.26 x 0.39)
            if (Math.abs(sx - HERO_X) <= HERO_W * 0.54D && Math.abs(sz - HERO_Z) <= HERO_D * 0.52D) {
                return new TablePick(seat, PickPart.HERO_CARD, -1, null);
            }
            boolean gear = sx > 0;
            for (int slot = 0; slot < (gear ? 4 : Math.min(3, ps.status.size())); slot++) {
                if (Math.abs(sx - slotX(gear, slot)) > CARD_W / 2 || Math.abs(sz - slotZ(slot)) > CARD_D / 2) continue;
                FolioSyncSnapshot.CardEntry card = gear ? gearInVisualSlot(ps, slot) : ps.status.get(slot);
                if (card != null) return new TablePick(seat, gear ? PickPart.GEAR_CARD : PickPart.STATUS_CARD, slot, card);
            }
            // 4. General seat personal board hit
            return new TablePick(seat, PickPart.SEAT_ZONE, -1, null);
        }
        return TablePick.NONE;
    }
}
