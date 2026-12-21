package io.github.hiroaaaa.ballsports.core.util;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Two-step anti-misclick selection state and 3D bounding-box calculation for one-click builders.
 * - Normal right-click selects/updates an anchor and shows the 3D X-ray wireframe preview.
 * - Shift + right-click builds at the stored anchor (requiring selection first if absent/expired)
 *   and clears the preview afterward.
 */
public final class BuilderPreviewState {
    public static final Identifier CHANNEL = BallSportsMod.id("builder_preview");
    public static final int ACTION_CLEAR = 0;
    public static final int ACTION_SHOW = 1;
    public static final int PREVIEW_DURATION_TICKS = 600; // 30 seconds

    public enum InteractionAction {
        SELECT_PREVIEW,
        BUILD_SELECTED,
        REQUIRE_SELECT
    }

    public static final class Bounds {
        public final int minX;
        public final int minY;
        public final int minZ;
        public final int maxX;
        public final int maxY;
        public final int maxZ;

        public Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
        }

        public int sizeX() {
            return maxX - minX + 1;
        }

        public int sizeY() {
            return maxY - minY + 1;
        }

        public int sizeZ() {
            return maxZ - minZ + 1;
        }
    }

    public static final class Selection {
        public final Identifier itemId;
        public final BlockPos base;
        public final Direction forward;
        public final Bounds bounds;
        public final int width;
        public final int depth;
        public final int height;
        public final long expireTick;

        public Selection(Identifier itemId, BlockPos base, Direction forward, Bounds bounds,
                         int width, int depth, int height, long expireTick) {
            this.itemId = itemId;
            this.base = base.toImmutable();
            this.forward = forward;
            this.bounds = bounds;
            this.width = width;
            this.depth = depth;
            this.height = height;
            this.expireTick = expireTick;
        }

        public boolean isExpired(long nowTick) {
            return nowTick >= expireTick;
        }
    }

    private static final Map<UUID, Selection> SELECTIONS = new HashMap<UUID, Selection>();

    private BuilderPreviewState() {
    }

    public static InteractionAction decideAction(boolean sneaking, boolean hasSelection,
                                                 boolean sameItem, boolean expired) {
        if (!sneaking) {
            return InteractionAction.SELECT_PREVIEW;
        }
        if (hasSelection && sameItem && !expired) {
            return InteractionAction.BUILD_SELECTED;
        }
        return InteractionAction.REQUIRE_SELECT;
    }

    public static Bounds computeBounds(BlockPos base, Direction forward, Direction right,
                                       StructureBuilderHelper.Spec spec) {
        BlockPos c1 = StructureBuilderHelper.offset(base, forward, right, spec.minDepth, -spec.halfWidth, spec.minY);
        BlockPos c2 = StructureBuilderHelper.offset(base, forward, right, spec.maxDepth, spec.halfWidth, spec.maxY);
        return new Bounds(
                Math.min(c1.getX(), c2.getX()),
                Math.min(c1.getY(), c2.getY()),
                Math.min(c1.getZ(), c2.getZ()),
                Math.max(c1.getX(), c2.getX()),
                Math.max(c1.getY(), c2.getY()),
                Math.max(c1.getZ(), c2.getZ()));
    }

    public static synchronized Selection get(UUID playerId) {
        return playerId == null ? null : SELECTIONS.get(playerId);
    }

    public static synchronized Selection select(ServerPlayerEntity player, Identifier itemId,
                                              BlockPos base, Direction forward,
                                              StructureBuilderHelper.Spec spec, long nowTick) {
        Direction right = forward.rotateYClockwise();
        Bounds bounds = computeBounds(base, forward, right, spec);
        Selection sel = new Selection(itemId, base, forward, bounds,
                spec.width(), spec.depth(), spec.height(), nowTick + PREVIEW_DURATION_TICKS);
        if (player != null) {
            SELECTIONS.put(player.getUuid(), sel);
            sendShow(player, sel);
        }
        return sel;
    }

    public static synchronized void clearPlayer(UUID playerId) {
        if (playerId != null) {
            SELECTIONS.remove(playerId);
        }
    }

    public static void clearAndNotify(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        clearPlayer(player.getUuid());
        sendClear(player);
    }

    public static void sendShow(ServerPlayerEntity player, Selection sel) {
        if (player == null || player.isDisconnected() || sel == null || sel.itemId == null) {
            return;
        }
        BallSportsServices.PLATFORM.sendToPlayer(player, CHANNEL, buf -> {
            buf.writeByte(ACTION_SHOW);
            buf.writeIdentifier(sel.itemId);
            buf.writeInt(sel.bounds.minX);
            buf.writeInt(sel.bounds.minY);
            buf.writeInt(sel.bounds.minZ);
            buf.writeInt(sel.bounds.maxX);
            buf.writeInt(sel.bounds.maxY);
            buf.writeInt(sel.bounds.maxZ);
            buf.writeInt(PREVIEW_DURATION_TICKS);
        });
    }

    public static void sendClear(ServerPlayerEntity player) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        BallSportsServices.PLATFORM.sendToPlayer(player, CHANNEL, buf -> buf.writeByte(ACTION_CLEAR));
    }
}
