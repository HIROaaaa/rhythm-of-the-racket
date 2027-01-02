package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

/** Cards and labels share a seat-local frame, with the lower edge toward the owner. */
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
                edgeColor = aimOff ? 0xFF3529 : 0x38FF97;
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
                if (!pub.selecting) {
                    for (int slot = 0; slot < 4; slot++) {
                        renderSlot(m, tr, FolioWorldProjector.gearInVisualSlot(ps, slot), true, slot, alive);
                    }
                    for (int slot = 0; slot < Math.min(3, ps.status.size()); slot++) {
                        renderSlot(m, tr, ps.status.get(slot), false, slot, alive);
                    }
                }
            } else {
                // Idle table preview: face-down hero slot + empty mat
                m.textureId(FolioCardTextures.back());
                faceOwner(m, FolioWorldProjector.HERO_X, 0.989D, FolioWorldProjector.HERO_Z);
                m.top(0, 0, 0, FolioWorldProjector.HERO_W, FolioWorldProjector.HERO_D, 0xCCD8E0);
            }

            m.matrices.pop();
        }

        // YSM-safe world-space 3D character rings for all legal targets (intensified on hovered/snapped seat).
        // Entity models and bones never participate in the highlight.
        int ringMask = aimMask | (snappedSeat >= 0 && snappedSeat < 4 ? (1 << snappedSeat) : 0);
        if (ringMask != 0 && mc != null) {
            boolean firstPerson = mc.options.getPerspective().isFirstPerson()
                    && !io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera.isTopDownOrBlending();
            float tableYaw = (float) -FolioWorldProjector.tableFacingYaw(table);
            float camYaw = -mc.gameRenderer.getCamera().getYaw();
            for (int seat = 0; seat < 4; seat++) {
                if ((ringMask & (1 << seat)) == 0) continue;
                net.minecraft.entity.LivingEntity rider = FolioWorldProjector.findSeatedEntity(mc, table, seat);
                if (rider == null) continue;
                // Avoid clipping a floating world ring directly in front of the local first-person camera;
                // self targeting in first-person is highlighted via the bottom-left self capsule and 3D hero card.
                if (firstPerson && rider == mc.player) continue;
                boolean locked = seat == snappedSeat || seat == hoveredSeat;
                m.matrices.push();
                m.matrices.multiply(RotationAxis.POSITIVE_Y.rotation(tableYaw));
                m.matrices.translate(rider.prevX + (rider.getX() - rider.prevX) * delta - table.getPos().getX() - 0.5D,
                        rider.prevY + (rider.getY() - rider.prevY) * delta - table.getPos().getY() - FolioWorldProjector.BOARD_LIFT,
                        rider.prevZ + (rider.getZ() - rider.prevZ) * delta - table.getPos().getZ() - 0.5D);
                // Only the aim rings emit light. Keep the cards at the sampled table light.
                CardTableRenderer.Mesh glow = new CardTableRenderer.Mesh(m.matrices, m.buffers, 0xF000F0);
                glow.texture("grain");
                int color = locked
                        ? (aimOff ? 0xFF2922 : 0x24FF91)
                        : (aimOff ? blend(0xB82E2E, 0xFF6A52, pulse) : blend(0x28A070, 0x72FFBC, pulse));
                double radius = rider.getWidth() * 0.72D + (locked ? 0.08D : 0.05D);
                // A short seated rider's feet and waist can both be hidden behind the table.
                double halo = Math.max(1.20D, rider.getHeight()) + 0.48D + pulse * (locked ? 0.08D : 0.04D);
                double footBand = locked ? 0.14D : 0.09D;
                double headBand = locked ? 0.11D : 0.075D;
                double headThick = locked ? 0.038D : 0.024D;
                for (int k = 0; k < 32; k++) {
                    double a = k * Math.PI / 16;
                    double b = (k + 1) * Math.PI / 16;
                    glow.band(a, b, radius, radius, 0, footBand, 0.06D, 0.10D, color);
                    glow.band(a, b, radius, radius, 0, headBand, halo, halo + headThick, color);
                }
                // Intensified camera-facing lock-on brackets when hovering / snapping onto a valid target.
                if (locked) {
                    m.matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(camYaw));
                    for (int side = -1; side <= 1; side += 2) {
                        double edge = side * (radius + 0.08D);
                        double y = halo - 0.86D;
                        glow.box(edge, y, 0, 0.025D, 0.50D, 0.025D, color);
                        glow.box(edge - side * 0.04D, y + 0.50D, 0, 0.105D, 0.025D, 0.025D, color);
                        glow.box(edge - side * 0.04D, y, 0, 0.105D, 0.025D, 0.025D, color);
                    }
                }
                m.matrices.pop();
                m.current = null;
            }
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
        faceOwner(m, hx, 0.989D, hz);
        if (pub.selecting && locked) {
            // Draft locked subtle golden lift
            m.matrices.translate(0.0D, 0.007D + 0.003D * Math.sin(worldTime * 0.18D + seat), 0.0D);
        } else if (snapped) {
            m.matrices.translate(0.0D, 0.010D, 0.0D);
        }

        // Outer glowing halo rim for turn / target / team / Protect shield
        m.texture("grain");
        int haloColor;
        if (snapped || (hovered && targetable)) {
            haloColor = aimOff ? 0xFF3529 : 0x38FF97;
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

        // Hero card face (vanilla portrait) or card back before draft reveal
        Identifier cardTex = revealed
                ? FolioCardTextures.creature(ps.trait(), team)
                : FolioCardTextures.back();
        int tint = !alive ? 0x5A626E : (pub.selecting && !locked ? 0xB8C4CE : 0xFFFFFF);
        m.textureId(cardTex);
        m.top(0.0D, 0.0022D, 0.0D, hw, hd, tint);

        // Crisp creature name on the hero card's lower gilded banner
        if (showOverlay && tr != null && revealed) {
            String mobName = FolioClient.traitName(ps.trait());
            drawFlatLabel(m, tr, mobName, 0.0D, 0.0042D, hd * 0.36D, hw * 0.84D,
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

    private static void faceOwner(CardTableRenderer.Mesh m, double x, double y, double z) {
        m.matrices.translate(x, y, z);
        // Mesh.top puts v=1 at +Z. Turn the texture and its label together toward local -Z.
        m.matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0F));
    }

    private static void renderSlot(CardTableRenderer.Mesh m, TextRenderer tr, FolioSyncSnapshot.CardEntry card,
                                   boolean gear, int index, boolean alive) {
        if (card == null) return;
        double w = FolioWorldProjector.CARD_W;
        double d = FolioWorldProjector.CARD_D;
        m.matrices.push();
        faceOwner(m, FolioWorldProjector.slotX(gear, index), FolioWorldProjector.CARD_LOCAL_Y,
                FolioWorldProjector.slotZ(index));
        m.textureId(FolioCardTextures.face(card.kindIndex, card.oreIndex));
        m.top(0, 0, 0, w, d, alive ? 0xFFFFFF : 0x8C949E);
        drawFlatLabel(m, tr, FolioClient.cardShortName(card.kindIndex), 0, 0.001D, d * 0.36D, w * 0.8D, 0xFFFFEBCD);
        m.matrices.pop();
    }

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
