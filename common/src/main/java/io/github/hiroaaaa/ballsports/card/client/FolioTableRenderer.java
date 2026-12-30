package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardDisplay;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.List;
import net.minecraft.util.math.RotationAxis;

/**
 * 3D tabletop renderer for Spirit Folios on {@link CardTableRenderer}.
 *
 * <p>Deck, discard pile, equipped gear, and delayed status cards are scaled to match UNO's
 * 3D tabletop card dimensions ({@link CardDisplay#WIDTH}/{@link CardDisplay#DEPTH}) so every
 * card face is crystal clear in both first-person and {@code U} top-down views. Active card
 * play animations are rendered directly on top via {@link FolioAnimPlayer}.</p>
 */
final class FolioTableRenderer {
    private static final int BRASS = 0xE9B964;
    private static final int RED_TRIM = 0xD94545;
    private static final int BLUE_TRIM = 0x3B82E6;
    private static final int PARCHMENT = 0xEFE2C6;

    // UNO-aligned 3D card dimensions inside the 2.0x2.0 tabletop mat
    private static final double DRAW_W = 0.28D;
    private static final double DRAW_D = 0.42D;
    private static final double DISCARD_W = 0.32D;
    private static final double DISCARD_D = 0.48D;
    private static final double ZONE_W = 0.19D;
    private static final double ZONE_D = 0.285D;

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
        // Enlarged center emblem frame for UNO-scaled decks
        m.top(0, 0.986, 0, 0.96, 0.60, 0x162230);
        m.top(0, 0.9865, 0, 0.92, 0.56, matColor);

        if (!showDetail) return;

        int drawCount = pub == null ? 40 : pub.drawPileSize;
        int discardCount = pub == null ? 0 : pub.discardPileSize;

        // Center-left draw pile with textured Spirit Folios card back (UNO deck scale)
        if (drawCount > 0) {
            double h = 0.014 + Math.min(0.14, drawCount * 0.0016);
            m.texture("grain");
            m.box(-0.22, 0.987, 0.0, DRAW_W + 0.01, h, DRAW_D + 0.01, PARCHMENT);
            m.textureId(FolioCardTextures.back());
            m.top(-0.22, 0.9885 + h, 0.0, DRAW_W, DRAW_D, 0xFFFFFF);
        }

        // Center-right discard pile showing actual face-up last discard card (UNO played-card scale)
        if (discardCount > 0) {
            double h = 0.010 + Math.min(0.10, discardCount * 0.0013);
            m.texture("grain");
            m.box(0.22, 0.987, 0.0, DISCARD_W + 0.01, h, DISCARD_D + 0.01, PARCHMENT);
            m.textureId(pub != null && pub.lastDiscardKind >= 0
                    ? FolioCardTextures.face(pub.lastDiscardKind, pub.lastDiscardOre)
                    : FolioCardTextures.back());
            m.top(0.22, 0.9885 + h, 0.0, DISCARD_W, DISCARD_D, 0xFFFFFF);
        }

        // Four seat stations (0..3 -> Red, Blue, Blue, Red)
        double worldTime = table.getWorld() == null ? 0.0D : table.getWorld().getTime() + delta;
        double pulse = 0.5D + 0.5D * Math.sin(worldTime * 0.22D);
        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI * 0.5D;
            int teamColor = (i == 0 || i == 3) ? RED_TRIM : BLUE_TRIM;
            boolean activeActor = pub != null && pub.active && !pub.selecting && pub.actorSeat == i;
            boolean alive = pub == null || pub.seats[i].alive;

            m.matrices.push();
            m.matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) -angle));
            m.texture("grain");
            int edgeColor = activeActor ? blend(BRASS, 0xFFF4B8, pulse) : alive ? teamColor : 0x3D4652;
            m.top(0, 0.9865, -0.74, 1.18, 0.34, edgeColor);
            m.top(0, 0.9875, -0.74, 1.14, 0.30, 0x162230);

            // Enlarged face-up equipped gear & delayed status cards (UNO hand-card scale)
            if (showOverlay && pub != null && !pub.selecting && alive) {
                List<FolioSyncSnapshot.CardEntry> gear = pub.seats[i].gear;
                for (int g = 0; g < Math.min(3, gear.size()); g++) {
                    FolioSyncSnapshot.CardEntry card = gear.get(g);
                    double gx = -0.44 + g * 0.205;
                    FolioId kid = card.kindId();
                    if (kid != null && kid.equals(Card.TOTEM)) {
                        // Totem of Undying floats subtly above a golden pedestal halo
                        double hoverY = 1.055 + 0.022 * Math.sin(worldTime * 0.14 + i);
                        m.texture("grain");
                        m.top(gx, 0.989, -0.74, ZONE_W * 1.04, ZONE_D * 1.04, BRASS);
                        m.matrices.push();
                        m.matrices.translate(gx, hoverY, -0.74);
                        m.matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) (0.14 * Math.sin(worldTime * 0.09))));
                        m.textureIdNoCull(FolioCardTextures.face(card.kindIndex, card.oreIndex));
                        m.top(0, 0.001, 0, ZONE_W, ZONE_D, 0xFFFFFF);
                        m.matrices.pop();
                    } else {
                        m.textureId(FolioCardTextures.face(card.kindIndex, card.oreIndex));
                        m.top(gx, 0.9895, -0.74, ZONE_W, ZONE_D, 0xFFFFFF);
                    }
                }
                List<FolioSyncSnapshot.CardEntry> status = pub.seats[i].status;
                for (int s = 0; s < Math.min(3, status.size()); s++) {
                    FolioSyncSnapshot.CardEntry card = status.get(s);
                    double sx = 0.22 + s * 0.205;
                    m.texture("grain");
                    m.top(sx, 0.989, -0.74, ZONE_W * 1.05, ZONE_D * 1.04, 0xBA72FF);
                    m.textureId(FolioCardTextures.face(card.kindIndex, card.oreIndex));
                    m.top(sx, 0.9905, -0.74, ZONE_W, ZONE_D, 0xFFFFFF);
                }
            }
            m.matrices.pop();
        }

        // Active 3D card presentation animations (showcase / attack lunge / shatter / arc / tether)
        if (showOverlay) {
            FolioAnimPlayer.render(table, m, delta);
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
