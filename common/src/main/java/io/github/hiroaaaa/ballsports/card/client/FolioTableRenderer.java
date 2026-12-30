package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import java.util.List;
import net.minecraft.util.math.RotationAxis;

/**
 * 3D tabletop renderer for Spirit Folios on {@link CardTableRenderer}.
 * Draws dimension-tinted felt, textured draw & discard decks, team-colored seat zones,
 * active-turn glow, and face-up equipped gear / delayed status cards per seat.
 * (Opposite players' and maids' 3D curved hand card fans are rendered in {@link CardTableRenderer}
 * using the shared UNO handheld fan geometry.)
 */
final class FolioTableRenderer {
    private static final int BRASS = 0xE9B964;
    private static final int RED_TRIM = 0xD94545;
    private static final int BLUE_TRIM = 0x3B82E6;
    private static final int PARCHMENT = 0xEFE2C6;

    private FolioTableRenderer() {
    }

    static void render(CardTableBlockEntity table, CardTableRenderer.Mesh m, float delta,
                       FolioSyncSnapshot.PublicView pub, boolean showDetail, boolean showOverlay) {
        int matColor = matColor(pub);
        m.texture("damask");
        m.top(0, 0.985, 0, 2.0, 2.0, matColor);
        m.texture("grain");
        // Outer brass mat frame
        m.top(0, 0.986, -0.96, 1.94, 0.04, BRASS);
        m.top(0, 0.986, 0.96, 1.94, 0.04, BRASS);
        m.top(-0.96, 0.986, 0, 0.04, 1.94, BRASS);
        m.top(0.96, 0.986, 0, 0.04, 1.94, BRASS);
        // Center emblem frame
        m.top(0, 0.986, 0, 0.72, 0.44, 0x162230);
        m.top(0, 0.9865, 0, 0.68, 0.40, matColor);

        if (!showDetail) return;

        int drawCount = pub == null ? 40 : pub.drawPileSize;
        int discardCount = pub == null ? 0 : pub.discardPileSize;

        // Center-left draw pile with textured Spirit Folios card back
        if (drawCount > 0) {
            double h = 0.012 + Math.min(0.11, drawCount * 0.0014);
            m.texture("grain");
            m.box(-0.16, 0.987, 0.0, 0.20, h, 0.28, PARCHMENT);
            m.textureId(FolioCardTextures.back());
            m.top(-0.16, 0.9885 + h, 0.0, 0.19, 0.27, 0xFFFFFF);
        }

        // Center-right discard pile showing actual face-up last discard card
        if (discardCount > 0) {
            double h = 0.008 + Math.min(0.08, discardCount * 0.0012);
            m.texture("grain");
            m.box(0.16, 0.987, 0.0, 0.20, h, 0.28, PARCHMENT);
            m.textureId(pub != null && pub.lastDiscardKind >= 0
                    ? FolioCardTextures.face(pub.lastDiscardKind, pub.lastDiscardOre)
                    : FolioCardTextures.back());
            m.top(0.16, 0.9885 + h, 0.0, 0.19, 0.27, 0xFFFFFF);
        }

        // Four seat stations (0..3 -> Red, Blue, Blue, Red)
        double pulse = table.getWorld() == null ? 0.5 : 0.5 + 0.5 * Math.sin((table.getWorld().getTime() + delta) * 0.22);
        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI * 0.5;
            int teamColor = (i == 0 || i == 3) ? RED_TRIM : BLUE_TRIM;
            boolean activeActor = pub != null && pub.active && !pub.selecting && pub.actorSeat == i;
            boolean alive = pub == null || pub.seats[i].alive;

            m.matrices.push();
            m.matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) -angle));
            m.texture("grain");
            int edgeColor = activeActor ? blend(BRASS, 0xFFF4B8, pulse) : alive ? teamColor : 0x3D4652;
            m.top(0, 0.9865, -0.76, 0.74, 0.24, edgeColor);
            m.top(0, 0.9875, -0.76, 0.70, 0.20, 0x162230);

            // Face-up equipped gear & delayed status cards laid cleanly in front of each seat
            if (showOverlay && pub != null && !pub.selecting && alive) {
                List<FolioSyncSnapshot.CardEntry> gear = pub.seats[i].gear;
                for (int g = 0; g < Math.min(3, gear.size()); g++) {
                    FolioSyncSnapshot.CardEntry card = gear.get(g);
                    m.textureId(FolioCardTextures.face(card.kindIndex, card.oreIndex));
                    m.top(-0.24 + g * 0.125, 0.989, -0.74, 0.105, 0.155, 0xFFFFFF);
                }
                List<FolioSyncSnapshot.CardEntry> status = pub.seats[i].status;
                for (int s = 0; s < Math.min(3, status.size()); s++) {
                    FolioSyncSnapshot.CardEntry card = status.get(s);
                    m.textureId(FolioCardTextures.face(card.kindIndex, card.oreIndex));
                    m.top(0.14 + s * 0.125, 0.989, -0.74, 0.105, 0.155, 0xFFFFFF);
                }
            }
            m.matrices.pop();
        }
    }

    private static int matColor(FolioSyncSnapshot.PublicView pub) {
        if (pub == null) return 0x1D4A40;
        FolioContent.Dimension dim = pub.dimension();
        if (dim == FolioContent.Dimension.NETHER) return 0x4A2224;
        if (dim == FolioContent.Dimension.END) return 0x2D2246;
        return 0x1D4A40;
    }

    private static int blend(int a, int b, double t) {
        int c = 0;
        for (int shift = 0; shift < 24; shift += 8) {
            int ca = (a >> shift) & 255;
            int cb = (b >> shift) & 255;
            c |= ((int) (ca + (cb - ca) * t)) << shift;
        }
        return c;
    }
}
