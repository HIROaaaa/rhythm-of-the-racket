package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

/**
 * Phase 3B Sanguosha-style 3D tabletop renderer for Spirit Folios on {@link CardTableRenderer}.
 *
 * <p>Each of the 4 seat stations features a clear, structured 3-part layout:
 * <ol>
 *   <li><b>Core Hero / Creature Card ({@code 0.26 x 0.39})</b>: 3B double-layer gilded frame +
 *       high-res creature portrait, face-down before draft lock &amp; face-up once revealed, with
 *       red/blue team trim, turn shimmer, legal-target aiming beacon, exclusive marker pips, and
 *       darkened slightly-tilted defeated state;</li>
 *   <li><b>Sanguosha Equipment Bar Stack (4 horizontal strips on the left)</b>: dedicated neat rows
 *       for Weapon, Armor (Diamond Chestplate), Mount (Horse/Camel), and Special Treasure (Totem of
 *       Undying with levitating golden glow halo), each with ore color bar, miniature art icon, ore
 *       gem badge, and crisp readable short name;</li>
 *   <li><b>Independent Judge / Delayed Status Zone (right column)</b>: separate obsidian-violet
 *       recessed mat displaying Web, Hunger Potion, and Storm cards, plus a hovering miniature
 *       storm cloud above any seat afflicted with Storm.</li>
 * </ol>
 */
final class FolioTableRenderer {
    private static final int BRASS = 0xE9B964;
    private static final int RED_TRIM = 0xD94545;
    private static final int BLUE_TRIM = 0x3B82E6;
    private static final int PARCHMENT = 0xEFE2C6;

    // UNO-aligned central deck & discard pile dimensions
    private static final double DRAW_W = 0.28D;
    private static final double DRAW_D = 0.42D;
    private static final double DISCARD_W = 0.32D;
    private static final double DISCARD_D = 0.48D;

    private FolioTableRenderer() {
    }

    static void render(CardTableBlockEntity table, CardTableRenderer.Mesh m, float delta,
                       FolioSyncSnapshot.PublicView pub, boolean showDetail, boolean showOverlay) {
        double worldTime = table.getWorld() == null ? 0.0D : table.getWorld().getTime() + delta;
        double pulse = 0.5D + 0.5D * Math.sin(worldTime * 0.22D);

        int matColor = matColor(pub, worldTime);
        int outerTrim = outerTrimColor(pub, worldTime);

        m.texture("damask");
        m.top(0, 0.985, 0, 2.0, 2.0, matColor);
        m.texture("grain");
        // Outer brass / dimension-tinted mat frame
        m.top(0, 0.986, -0.96, 1.94, 0.04, outerTrim);
        m.top(0, 0.986, 0.96, 1.94, 0.04, outerTrim);
        m.top(-0.96, 0.986, 0, 0.04, 1.94, outerTrim);
        m.top(0.96, 0.986, 0, 0.04, 1.94, outerTrim);

        // Center emblem frame for UNO-scaled draw & discard piles
        m.top(0, 0.986, 0, 0.92, 0.56, 0x141F2C);
        m.top(0, 0.9865, 0, 0.88, 0.52, matColor);

        if (!showDetail) return;

        int drawCount = pub == null ? 40 : pub.drawPileSize;
        int discardCount = pub == null ? 0 : pub.discardPileSize;

        // Center-left draw pile (3B ornate grimoire card back)
        if (drawCount > 0) {
            double h = 0.014 + Math.min(0.14, drawCount * 0.0016);
            m.texture("grain");
            m.box(-0.21, 0.987, 0.0, DRAW_W + 0.01, h, DRAW_D + 0.01, PARCHMENT);
            m.textureId(FolioCardTextures.back());
            m.top(-0.21, 0.9885 + h, 0.0, DRAW_W, DRAW_D, 0xFFFFFF);
        }

        // Center-right discard pile (face-up 3B layered card art)
        if (discardCount > 0) {
            double h = 0.010 + Math.min(0.10, discardCount * 0.0013);
            m.texture("grain");
            m.box(0.21, 0.987, 0.0, DISCARD_W + 0.01, h, DISCARD_D + 0.01, PARCHMENT);
            m.textureId(pub != null && pub.lastDiscardKind >= 0
                    ? FolioCardTextures.face(pub.lastDiscardKind, pub.lastDiscardOre)
                    : FolioCardTextures.back());
            m.top(0.21, 0.9885 + h, 0.0, DISCARD_W, DISCARD_D, 0xFFFFFF);
        }

        // Active aiming highlights from FolioActionScreen (if player is targeting on this table)
        int aimMask = FolioClient.aimTargetMaskFor(table.getPos());
        boolean aimOff = FolioClient.aimOffensiveFor(table.getPos());
        int snappedSeat = FolioClient.aimSnappedSeatFor(table.getPos());
        int hoveredSeat = FolioClient.hoveredSeatFor(table.getPos());
        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer tr = mc == null ? null : mc.textRenderer;

        // 4 Sanguosha-style personal seat zones (seats 0..3 -> Red, Blue, Blue, Red)
        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI * 0.5D;
            int team = (i == 0 || i == 3) ? 0 : 1;
            int teamColor = team == 0 ? RED_TRIM : BLUE_TRIM;
            boolean activeActor = pub != null && pub.active && !pub.selecting && pub.actorSeat == i;
            boolean alive = pub == null || pub.seats[i].alive;
            boolean targetable = (aimMask & (1 << i)) != 0;
            boolean snapped = snappedSeat == i;
            boolean hovered = hoveredSeat == i;

            m.matrices.push();
            m.matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) -angle));

            // Base Sanguosha personal board frame
            m.texture("grain");
            int edgeColor;
            if (snapped || (hovered && targetable)) {
                edgeColor = aimOff ? 0xFF7B4A : 0x6EFFB8;
            } else if (targetable) {
                edgeColor = aimOff ? blend(0xB82E2E, 0xFF6A52, pulse) : blend(0x28A070, 0x72FFBC, pulse);
            } else if (activeActor) {
                edgeColor = blend(BRASS, 0xFFF4B8, pulse);
            } else {
                edgeColor = alive ? teamColor : 0x3A424E;
            }
            m.top(0.0D, 0.9865D, FolioWorldProjector.SEAT_ZONE_Z,
                    FolioWorldProjector.SEAT_ZONE_W, FolioWorldProjector.SEAT_ZONE_D, edgeColor);
            m.top(0.0D, 0.9874D, FolioWorldProjector.SEAT_ZONE_Z,
                    FolioWorldProjector.SEAT_ZONE_W - 0.032D, FolioWorldProjector.SEAT_ZONE_D - 0.032D,
                    alive ? 0x131D2A : 0x171B20);

            if (pub != null) {
                FolioSyncSnapshot.PublicSeat ps = pub.seats[i];
                renderHeroCard(m, tr, pub, ps, i, team, teamColor, activeActor, alive,
                        targetable, snapped, hovered, aimOff, worldTime, pulse, showOverlay);
                if (showOverlay && !pub.selecting) {
                    renderEquipmentColumn(m, tr, ps, i, alive, worldTime);
                    renderStatusColumn(m, tr, ps, i, alive, worldTime, pulse);
                }
            } else {
                // Idle table preview: face-down hero slot + empty Sanguosha slots
                m.textureId(FolioCardTextures.back());
                m.top(FolioWorldProjector.HERO_X, 0.989D, FolioWorldProjector.HERO_Z,
                        FolioWorldProjector.HERO_W, FolioWorldProjector.HERO_D, 0xCCD8E0);
            }

            m.matrices.pop();
        }

        // Active 3D card presentation & signature VFX animations
        if (showOverlay) {
            FolioAnimPlayer.render(table, m, delta);
        }
    }

    private static void renderHeroCard(CardTableRenderer.Mesh m, TextRenderer tr,
                                       FolioSyncSnapshot.PublicView pub, FolioSyncSnapshot.PublicSeat ps,
                                       int seat, int team, int teamColor,
                                       boolean activeActor, boolean alive,
                                       boolean targetable, boolean snapped, boolean hovered,
                                       boolean aimOff, double worldTime, double pulse, boolean showOverlay) {
        double hx = FolioWorldProjector.HERO_X;
        double hz = FolioWorldProjector.HERO_Z;
        double hw = FolioWorldProjector.HERO_W;
        double hd = FolioWorldProjector.HERO_D;

        boolean locked = !pub.selecting || (pub.draftLockedMask & (1 << seat)) != 0;
        boolean revealed = !pub.selecting && ps.trait() != MatchConfig.Trait.NONE;

        m.matrices.push();
        m.matrices.translate(hx, 0.989D, hz);

        // Defeated state: darkened slightly-tilted card
        if (!alive) {
            m.matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(10.0F));
            m.matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(2.2F));
        } else if (pub.selecting && locked) {
            // Draft locked subtle golden lift
            m.matrices.translate(0.0D, 0.007D + 0.003D * Math.sin(worldTime * 0.18D + seat), 0.0D);
        } else if (snapped) {
            m.matrices.translate(0.0D, 0.010D, 0.0D);
        }

        // Outer glowing halo rim for turn / target / team / Protect shield
        m.texture("grain");
        int haloColor;
        if (snapped || (hovered && targetable)) {
            haloColor = aimOff ? 0xFF7B4A : 0x6EFFB8;
        } else if (targetable) {
            haloColor = aimOff ? blend(0xC83232, 0xFF765E, pulse) : blend(0x2EA878, 0x7EFFC4, pulse);
        } else if (activeActor) {
            haloColor = blend(BRASS, 0xFFF6C2, pulse);
        } else if (pub.selecting && locked) {
            haloColor = blend(0x52D69A, 0xFFE588, pulse);
        } else if (alive && ps.enchantShield > 0) {
            haloColor = blend(0x64C8FF, 0xD2F4FF, pulse);
        } else {
            haloColor = alive ? teamColor : 0x3C444E;
        }
        double pad = (targetable || activeActor || snapped) ? 0.022D : 0.012D;
        m.top(0.0D, 0.0D, 0.0D, hw + pad, hd + pad, haloColor);

        // Hero card face (3B double-gold-frame portrait) or card back before draft reveal
        Identifier cardTex = revealed
                ? FolioCardTextures.creature(ps.trait(), team)
                : FolioCardTextures.back();
        int tint = !alive ? 0x5A626E : (pub.selecting && !locked ? 0xB8C4CE : 0xFFFFFF);
        m.textureId(cardTex);
        m.top(0.0D, 0.0022D, 0.0D, hw, hd, tint);

        // Crisp creature name on the hero card's lower gilded banner
        if (showOverlay && tr != null && revealed) {
            String mobName = FolioClient.traitName(ps.trait());
            drawFlatLabel(m, tr, mobName, 0.0D, 0.0042D, hd * 0.28D, hw * 0.84D,
                    alive ? 0xFFF8F0D8 : 0xFF8C949E);
        }

        // Exclusive creature marker pips along top edge of Hero Card
        if (showOverlay && revealed && alive) {
            renderHeroMarkerPips(m, pub, ps, hw, hd);
        }

        m.matrices.pop();
    }

    private static void renderHeroMarkerPips(CardTableRenderer.Mesh m, FolioSyncSnapshot.PublicView pub,
                                             FolioSyncSnapshot.PublicSeat ps, double hw, double hd) {
        int[] colors = new int[12];
        int count = 0;
        for (int k = 0; k < ps.charge && count < 12; k++) colors[count++] = 0x6EEBFF;
        for (int k = 0; k < ps.vibration && count < 12; k++) colors[count++] = 0x3EF0D8;
        for (int k = 0; k < ps.rage && count < 12; k++) colors[count++] = 0xFF8C3B;
        for (int k = 0; k < ps.coins && count < 12; k++) colors[count++] = 0x4BE38A;
        if (pub.xpEnchantEnabled) {
            for (int k = 0; k < Math.min(4, ps.xp) && count < 12; k++) colors[count++] = 0xA8FF5A;
        }
        if (ps.enchantShield > 0 && count < 12) colors[count++] = 0x74D4FF;
        if (count == 0) return;

        m.texture("grain");
        double pipSize = 0.024D;
        double step = Math.min(0.032D, (hw - 0.04D) / Math.max(1, count));
        double startX = -((count - 1) * step) * 0.5D;
        double py = 0.0045D;
        double pz = -hd * 0.44D;
        for (int i = 0; i < count; i++) {
            double px = startX + i * step;
            m.top(px, py - 0.0005D, pz, pipSize + 0.006D, pipSize + 0.006D, 0x101824);
            m.top(px, py, pz, pipSize, pipSize, colors[i]);
        }
    }

    /** Renders the 4 classic Sanguosha horizontal equipment bar slots on the left of the hero card. */
    private static void renderEquipmentColumn(CardTableRenderer.Mesh m, TextRenderer tr,
                                              FolioSyncSnapshot.PublicSeat ps, int seat,
                                              boolean alive, double worldTime) {
        double gx = FolioWorldProjector.GEAR_X;
        double gw = FolioWorldProjector.GEAR_W;
        double gd = FolioWorldProjector.GEAR_D;

        for (int slot = 0; slot < FolioWorldProjector.GEAR_Z.length; slot++) {
            double gz = FolioWorldProjector.GEAR_Z[slot];
            FolioSyncSnapshot.CardEntry card = alive ? FolioWorldProjector.gearInVisualSlot(ps, slot) : null;

            m.texture("grain");
            if (card == null) {
                // Clean recessed empty Sanguosha equipment strip slot
                m.top(gx, 0.9882D, gz, gw, gd, 0x35424F);
                m.top(gx, 0.9887D, gz, gw - 0.012D, gd - 0.012D, 0x111A24);
                continue;
            }

            int oreRgb = FolioClient.oreColor(card.ore());
            FolioId kind = card.kindId();
            boolean isTotem = kind != null && kind.equals(Card.TOTEM);

            if (isTotem) {
                // Golden glowing pedestal halo in Slot 3 + levitating Totem bar above!
                m.top(gx, 0.9885D, gz, gw + 0.008D, gd + 0.008D, BRASS);
                m.top(gx, 0.9890D, gz, gw - 0.008D, gd - 0.008D, 0x263B2C);

                double hoverY = 1.042D + 0.018D * Math.sin(worldTime * 0.14D + seat);
                m.matrices.push();
                m.matrices.translate(gx, hoverY, gz);
                m.matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) (0.09D * Math.sin(worldTime * 0.09D + seat))));
                drawGearBarContent(m, tr, card, 0.0D, 0.0D, 0.0D, gw, gd, 0xFFE47A, 0x2C3F2C, oreRgb, true);
                m.matrices.pop();
            } else {
                int rim = slot == 1 ? 0x62E2E2 : slot == 2 ? 0xD8B468 : 0xE2C070;
                drawGearBarContent(m, tr, card, gx, 0.9892D, gz, gw, gd, rim, 0x1A2B36, oreRgb, false);
            }
        }
    }

    private static void drawGearBarContent(CardTableRenderer.Mesh m, TextRenderer tr,
                                           FolioSyncSnapshot.CardEntry card,
                                           double cx, double y, double cz,
                                           double w, double d,
                                           int rimRgb, int bodyRgb, int oreRgb, boolean noCull) {
        m.texture("grain");
        // Metallic beveled frame + dark slate card bar body
        m.top(cx, y, cz, w, d, rimRgb);
        m.top(cx, y + 0.0008D, cz, w - 0.014D, d - 0.012D, bodyRgb);
        // Left vertical ore accent stripe
        double stripW = 0.030D;
        m.top(cx - w * 0.5D + 0.007D + stripW * 0.5D, y + 0.0014D, cz, stripW, d - 0.014D, oreRgb);

        // Square miniature 3B card art thumbnail
        double iconSize = d - 0.014D;
        double iconX = cx - w * 0.5D + 0.044D + iconSize * 0.5D;
        Identifier artTex = FolioCardTextures.rawCardArt(card.kindId());
        if (noCull) m.textureIdNoCull(artTex);
        else m.textureId(artTex);
        m.top(iconX, y + 0.0018D, cz, iconSize, iconSize, 0xFFFFFF);

        // Right-side miniature ore crystal badge
        double badgeSize = 0.044D;
        double badgeX = cx + w * 0.5D - 0.012D - badgeSize * 0.5D;
        Identifier oreTex = FolioCardTextures.oreBadge(card.ore());
        if (noCull) m.textureIdNoCull(oreTex);
        else m.textureId(oreTex);
        m.top(badgeX, y + 0.0018D, cz, badgeSize, badgeSize, 0xFFFFFF);

        // Crisp readable short name right on the horizontal gear strip
        if (tr != null) {
            String shortName = FolioClient.cardName(card.kindIndex);
            double textLeft = iconX + iconSize * 0.5D + 0.012D;
            double textRight = badgeX - badgeSize * 0.5D - 0.010D;
            double textCenterX = (textLeft + textRight) * 0.5D;
            double maxW = Math.max(0.08D, textRight - textLeft);
            drawFlatLabel(m, tr, shortName, textCenterX, y + 0.0032D, cz, maxW, 0xFFF5FAFF);
        }
    }

    /** Renders the independent Judge / Delayed Status Zone strictly separate from Equipment. */
    private static void renderStatusColumn(CardTableRenderer.Mesh m, TextRenderer tr,
                                           FolioSyncSnapshot.PublicSeat ps, int seat,
                                           boolean alive, double worldTime, double pulse) {
        double sx = FolioWorldProjector.STATUS_X;
        double zoneW = FolioWorldProjector.STATUS_W + 0.022D;
        double zoneD = 0.40D;

        // Distinct obsidian-violet judge zone frame
        m.texture("grain");
        boolean hasAny = alive && !ps.status.isEmpty();
        int borderCol = hasAny ? blend(0x7C44B8, 0xC884FF, pulse) : 0x3D2E54;
        m.top(sx, 0.9882D, FolioWorldProjector.SEAT_ZONE_Z, zoneW, zoneD, borderCol);
        m.top(sx, 0.9888D, FolioWorldProjector.SEAT_ZONE_Z, zoneW - 0.014D, zoneD - 0.014D, 0x181126);

        if (!alive) return;
        List<FolioSyncSnapshot.CardEntry> status = ps.status;
        boolean hasStorm = false;

        for (int idx = 0; idx < Math.min(FolioWorldProjector.STATUS_Z.length, status.size()); idx++) {
            FolioSyncSnapshot.CardEntry card = status.get(idx);
            double cz = FolioWorldProjector.STATUS_Z[idx];
            FolioId kind = card.kindId();
            boolean isStorm = kind != null && kind.equals(Card.STORM);
            boolean isWeb = kind != null && kind.equals(Card.WEB);
            if (isStorm) hasStorm = true;

            int cardRim = isStorm ? blend(0xD8A828, 0xFFF098, pulse)
                    : isWeb ? 0xD2E0EC : 0x8AC448;

            m.texture("grain");
            m.top(sx, 0.9895D, cz, FolioWorldProjector.STATUS_W, FolioWorldProjector.STATUS_D, cardRim);
            m.textureId(FolioCardTextures.rawCardArt(kind));
            m.top(sx, 0.9904D, cz, FolioWorldProjector.STATUS_W - 0.014D, FolioWorldProjector.STATUS_D - 0.014D, 0xFFFFFF);

            if (tr != null) {
                // Tiny crisp badge over lower strip of status slot
                m.texture("grain");
                m.top(sx, 0.9910D, cz + 0.026D, FolioWorldProjector.STATUS_W - 0.016D, 0.036D, 0x140E20);
                String shortLabel = FolioClient.cardShortName(card.kindIndex);
                drawFlatLabel(m, tr, shortLabel, sx, 0.9922D, cz + 0.026D,
                        FolioWorldProjector.STATUS_W - 0.024D, isStorm ? 0xFFFFE67A : 0xFFF2E2FF);
            }
        }

        // Hovering miniature dark storm cloud above any seat carrying STORM
        if (hasStorm) {
            renderMiniStormCloud(m, sx, 1.24D + 0.022D * Math.sin(worldTime * 0.14D + seat),
                    FolioWorldProjector.SEAT_ZONE_Z, worldTime, seat);
        }
    }

    private static void renderMiniStormCloud(CardTableRenderer.Mesh m, double x, double y, double z,
                                             double worldTime, int seat) {
        m.texture("grain");
        m.matrices.push();
        m.matrices.translate(x, y, z);
        m.matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) (worldTime * 0.03D + seat)));
        // Layered blocky Minecraft cloud puffs
        m.box(0.0D, 0.0D, 0.0D, 0.17D, 0.055D, 0.13D, 0x3A4154);
        m.box(-0.06D, 0.012D, 0.02D, 0.10D, 0.048D, 0.095D, 0x4C546B);
        m.box(0.06D, 0.016D, -0.02D, 0.10D, 0.050D, 0.095D, 0x2F3547);
        // Periodic warm golden lightning glint underneath cloud
        double flash = Math.pow(Math.max(0.0D, Math.sin(worldTime * 0.36D + seat * 1.7D)), 12.0D);
        if (flash > 0.25D) {
            int sparkCol = blend(0x6CE6FF, 0xFFF08A, flash);
            m.box(0.0D, -0.024D, 0.0D, 0.026D, 0.028D, 0.026D, sparkCol);
            m.box(0.014D, -0.048D, 0.010D, 0.018D, 0.028D, 0.018D, sparkCol);
        }
        m.matrices.pop();
    }

    /** Draws crisp flat text flush with the tabletop surface, oriented with card artwork UVs. */
    private static void drawFlatLabel(CardTableRenderer.Mesh m, TextRenderer tr, String text,
                                      double x, double y, double z, double maxWorldW, int argb) {
        if (tr == null || text == null || text.isEmpty()) return;
        int rawW = Math.max(1, tr.getWidth(text));
        float scale = (float) Math.min(0.0044D, maxWorldW / rawW);
        m.matrices.push();
        m.matrices.translate(x, y, z);
        m.matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90.0F));
        m.matrices.scale(scale, scale, scale);
        tr.draw(text, -rawW * 0.5F, -tr.fontHeight * 0.5F, argb, false,
                m.matrices.peek().getPositionMatrix(), m.buffers,
                TextRenderer.TextLayerType.NORMAL, 0x00000000, m.light);
        m.matrices.pop();
    }

    private static int matColor(FolioSyncSnapshot.PublicView pub, double worldTime) {
        int base;
        if (pub == null) {
            base = 0x1D4A40;
        } else {
            FolioContent.Dimension dim = pub.dimension();
            if (dim == FolioContent.Dimension.NETHER) base = 0x4C2224;
            else if (dim == FolioContent.Dimension.END) base = 0x2E2248;
            else base = 0x1D4A40;
        }
        if (pub != null && pub.weatherEnabled) {
            FolioContent.Weather w = pub.weather();
            if (w == FolioContent.Weather.NIGHT) {
                base = blend(base, 0x141F36, 0.34D);
            } else if (w == FolioContent.Weather.THUNDER) {
                base = blend(base, 0x1A2B46, 0.40D);
                double flash = Math.pow(Math.max(0.0D, Math.sin(worldTime * 0.25D)), 24.0D);
                if (flash > 0.1D) base = blend(base, 0x6280A8, flash * 0.35D);
            }
        }
        return base;
    }

    private static int outerTrimColor(FolioSyncSnapshot.PublicView pub, double worldTime) {
        if (pub == null) return BRASS;
        FolioContent.Dimension dim = pub.dimension();
        double wave = 0.5D + 0.5D * Math.sin(worldTime * 0.12D);
        int trim = dim == FolioContent.Dimension.NETHER ? blend(0xD4683A, 0xFFB066, wave)
                : dim == FolioContent.Dimension.END ? blend(0x985AE8, 0xD2A0FF, wave)
                : BRASS;
        if (pub.weatherEnabled && pub.weather() == FolioContent.Weather.THUNDER) {
            double glint = Math.pow(Math.max(0.0D, Math.sin(worldTime * 0.30D)), 16.0D);
            trim = blend(trim, 0x86ECFF, glint * 0.65D);
        }
        return trim;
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
