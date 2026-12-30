package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import net.minecraft.util.math.RotationAxis;

/**
 * Lightweight Phase 3A 3D tabletop renderer for Spirit Folios on {@link CardTableRenderer}.
 * Shows dimension-tinted felt, center draw/discard decks, team-colored seat zones, active-turn
 * glow, and miniature face-down hand card stacks per seat.
 */
final class FolioTableRenderer {
    private static final int BRASS = 0xE9B964;
    private static final int RED_TRIM = 0xD94545;
    private static final int BLUE_TRIM = 0x3B82E6;
    private static final int CARD_BACK = 0x263E52;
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
        // Center emblem ring
        m.top(0, 0.986, 0, 0.72, 0.44, 0x162230);
        m.top(0, 0.9865, 0, 0.68, 0.40, matColor);

        if (!showDetail) return;

        int drawCount = pub == null ? 40 : pub.drawPileSize;
        int discardCount = pub == null ? 0 : pub.discardPileSize;

        // Center-left draw pile
        if (drawCount > 0) {
            double h = 0.012 + Math.min(0.11, drawCount * 0.0014);
            m.box(-0.16, 0.987, 0.0, 0.20, h, 0.28, PARCHMENT);
            m.top(-0.16, 0.988 + h, 0.0, 0.18, 0.26, CARD_BACK);
            m.top(-0.16, 0.989 + h, 0.0, 0.12, 0.18, BRASS);
        }

        // Center-right discard pile
        if (discardCount > 0) {
            double h = 0.008 + Math.min(0.08, discardCount * 0.0012);
            m.box(0.16, 0.987, 0.0, 0.20, h, 0.28, PARCHMENT);
            int topColor = pub != null && pub.lastDiscardOre >= 0 && pub.lastDiscardOre < 4
                    ? FolioClient.oreColor(io.github.hiroaaaa.ballsports.folios.Card.Ore.values()[pub.lastDiscardOre])
                    : 0x99AACC;
            m.top(0.16, 0.988 + h, 0.0, 0.18, 0.26, 0x1D2D40);
            m.top(0.16, 0.989 + h, 0.0, 0.13, 0.19, topColor);
        }

        // Four seat stations (0..3 -> Red, Blue, Blue, Red)
        double pulse = table.getWorld() == null ? 0.5 : 0.5 + 0.5 * Math.sin((table.getWorld().getTime() + delta) * 0.22);
        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI * 0.5;
            int teamColor = (i == 0 || i == 3) ? RED_TRIM : BLUE_TRIM;
            boolean activeActor = pub != null && pub.active && pub.actorSeat == i;
            boolean alive = pub == null || pub.seats[i].alive;
            int handCount = pub == null ? 0 : pub.seats[i].handCount;
            int gearCount = pub == null ? 0 : pub.seats[i].gear.size();
            int statusCount = pub == null ? 0 : pub.seats[i].status.size();

            m.matrices.push();
            m.matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) -angle));
            // Seat mat stripe
            int edgeColor = activeActor ? blend(BRASS, 0xFFF4B8, pulse) : alive ? teamColor : 0x3D4652;
            m.top(0, 0.9865, -0.76, 0.72, 0.24, edgeColor);
            m.top(0, 0.9875, -0.76, 0.68, 0.20, 0x162230);

            // Miniature face-down hand card stack along seat edge
            if (alive && handCount > 0) {
                int shown = Math.min(8, handCount);
                for (int j = 0; j < shown; j++) {
                    double offset = (j - (shown - 1) * 0.5) * 0.068;
                    m.box(offset, 0.988, -0.82, 0.056, 0.075, 0.012, CARD_BACK);
                    m.top(offset, 1.064, -0.82, 0.044, 0.008, teamColor);
                }
            }
            // Gear & status markers in front of seat
            if (showOverlay && alive) {
                for (int g = 0; g < Math.min(3, gearCount); g++) {
                    m.box(-0.24 + g * 0.09, 0.988, -0.68, 0.07, 0.008, 0.09, 0x2F7A70);
                }
                for (int s = 0; s < Math.min(3, statusCount); s++) {
                    m.box(0.12 + s * 0.09, 0.988, -0.68, 0.07, 0.008, 0.09, 0x8F49B8);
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
