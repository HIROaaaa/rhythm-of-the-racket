package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.CardVoiceSubtitle;
import io.github.hiroaaaa.ballsports.card.TabletopBubbleLayout;
import io.github.hiroaaaa.ballsports.core.client.MaidDialogueDisplayMode;
import io.github.hiroaaaa.ballsports.core.client.MaidVoiceSubtitleOverlay;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Unified top-layer 2D maid speech bubble renderer for all tabletop interaction and spectator
 * screens ({@link FolioActionScreen}, {@link RoundScreen}, {@link CardSpectatorScreen}).
 *
 * <p>Renders at {@link TabletopBubbleLayout#BUBBLE_TOP_Z} ({@code 480.0F}) strictly AFTER all
 * hand cards, hovered/dragged cards, Bezier aiming arrows, workbench craft popups, overhead
 * heart plaques, buttons, and hover detail cards, while suppressing TLM's lower-layer 3D world
 * chat bubble and {@code BallSportsHud}'s lower-layer subtitle bar for seated maids of the active
 * table so there is zero double-rendering ghosting.</p>
 */
final class TabletopBubbleRenderer {
    private static final int BG_RGB = 0x0E1B26;
    private static final int BORDER_RGB = 0xDFB25C;
    private static final int ACCENT_RGB = 0xFFDF7A;
    private static final int TEXT_RGB = 0xFFF7EB;

    private TabletopBubbleRenderer() {
    }

    static void register() {
        MaidVoiceSubtitleOverlay.registerTabletopOverlayActiveCheck(TabletopBubbleRenderer::isTabletopScreen);
        MaidDialogueDisplayMode.registerTabletopBubbleSuppressor(TabletopBubbleRenderer::shouldSuppress3DBubble);
    }

    static boolean isTabletopScreen(MinecraftClient mc) {
        return mc != null && (mc.currentScreen instanceof FolioActionScreen
                || mc.currentScreen instanceof RoundScreen
                || mc.currentScreen instanceof CardSpectatorScreen);
    }

    private static BlockPos activeTablePos(MinecraftClient mc) {
        if (mc == null || mc.currentScreen == null) return null;
        if (mc.currentScreen instanceof FolioActionScreen) {
            return ((FolioActionScreen) mc.currentScreen).tablePos();
        }
        if (mc.currentScreen instanceof RoundScreen) {
            return ((RoundScreen) mc.currentScreen).tablePos();
        }
        if (mc.currentScreen instanceof CardSpectatorScreen) {
            return ((CardSpectatorScreen) mc.currentScreen).tablePos();
        }
        return null;
    }

    /**
     * Suppresses TLM's 3D world chat bubble ONLY for maids seated at the currently viewed tabletop
     * screen, so non-table maids remain unaffected and normal 3D bubbles resume the instant the
     * player leaves the tabletop screen (or opens the Codex).
     */
    static boolean shouldSuppress3DBubble(int maidEntityId) {
        MinecraftClient mc = MinecraftClient.getInstance();
        BlockPos tablePos = activeTablePos(mc);
        if (tablePos == null || mc.world == null || maidEntityId < 0) {
            return false;
        }
        Entity entity = mc.world.getEntityById(maidEntityId);
        if (entity == null) {
            return false;
        }
        if (entity.getVehicle() instanceof CardSeatEntity) {
            BlockPos seatCenter = ((CardSeatEntity) entity.getVehicle()).center();
            if (tablePos.equals(seatCenter)) {
                return true;
            }
        }
        if (mc.world.isChunkLoaded(tablePos)) {
            Object be = LoadedBlocks.entity(mc.world, tablePos);
            if (be instanceof CardTableBlockEntity) {
                CardTableBlockEntity table = (CardTableBlockEntity) be;
                if (table.seatOf(entity.getUuid()) >= 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Renders the active {@code MaidNewVoice} speech bubble (Spirit Folios &amp; board games)
     * at the topmost screen layer above all cards, plaques, and popups.
     */
    static void renderMaidNewVoice(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                   FolioHudRenderer.HudState hud, int sw, int sh,
                                   int topSafeY, int bottomSafeY, float delta) {
        if (mc == null || mc.world == null || table == null || !table.rules.voices()) {
            return;
        }
        float alpha = MaidVoiceSubtitleOverlay.activeAlpha(mc, delta);
        String key = MaidVoiceSubtitleOverlay.activeTranslationKey();
        if (alpha <= 0.03F || key.isEmpty()) {
            return;
        }
        int entityId = MaidVoiceSubtitleOverlay.activeSpeakerEntityId();
        Entity speakerEntity = entityId >= 0 ? mc.world.getEntityById(entityId) : null;
        int seat = speakerEntity != null ? table.seatOf(speakerEntity.getUuid()) : -1;
        // Only elevate speech bubbles belonging to a maid at this table (or fallback if entity unloaded)
        if (speakerEntity != null && seat < 0) {
            if (!(speakerEntity.getVehicle() instanceof CardSeatEntity)
                    || !table.getPos().equals(((CardSeatEntity) speakerEntity.getVehicle()).center())) {
                return;
            }
        }

        FolioHudRenderer.PlaqueHit plaque = (hud != null && seat >= 0) ? hud.plaqueForSeat(seat) : null;
        FolioWorldProjector.ScreenPos headPos = projectSpeakerHead(mc, table, speakerEntity, seat, sw, sh, delta);
        Text speakerText = speakerEntity != null
                ? MaidVoiceSubtitleRouter.maidDisplayNameText(speakerEntity)
                : MaidVoiceSubtitleRouter.speakerText(MaidVoiceSubtitleOverlay.activeSpeakerName());
        drawTopBubble(mc, c, sw, sh, topSafeY, bottomSafeY, speakerText, Text.translatable(key),
                alpha, plaque, headPos);
    }

    /**
     * Renders the active {@code CardVoice} speech bubble (all 6 poker/card games) at the topmost
     * screen layer above all hand cards, lifted cards, buttons, and popups.
     */
    static void renderCardVoice(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                int sw, int sh, int topSafeY, int bottomSafeY, float delta) {
        if (mc == null || mc.world == null || table == null || !table.rules.voices()) {
            return;
        }
        CardVoiceSubtitle sub = table.voiceSubtitle();
        float alpha = sub.alpha(mc.world.getTime(), delta);
        if (alpha <= 0.03F || sub.voice() == null) {
            return;
        }
        Entity speakerEntity = sub.speakerEntityId() >= 0 ? mc.world.getEntityById(sub.speakerEntityId()) : null;
        if (speakerEntity == null && sub.seat() >= 0) {
            speakerEntity = FolioWorldProjector.findSeatedEntity(mc, table, sub.seat());
        }
        FolioWorldProjector.ScreenPos headPos = projectSpeakerHead(mc, table, speakerEntity, sub.seat(), sw, sh, delta);
        Text speakerText = speakerEntity != null
                ? MaidVoiceSubtitleRouter.maidDisplayNameText(speakerEntity)
                : MaidVoiceSubtitleRouter.speakerText(sub.speaker());
        drawTopBubble(mc, c, sw, sh, topSafeY, bottomSafeY, speakerText,
                Text.translatable(sub.voice().translationKey()), alpha, null, headPos);
    }

    private static FolioWorldProjector.ScreenPos projectSpeakerHead(MinecraftClient mc,
                                                                    CardTableBlockEntity table,
                                                                    Entity speakerEntity,
                                                                    int seat, int sw, int sh,
                                                                    float delta) {
        if (speakerEntity != null && !speakerEntity.isRemoved()) {
            double ex = MathHelper.lerp(delta, speakerEntity.prevX, speakerEntity.getX());
            double ey = MathHelper.lerp(delta, speakerEntity.prevY, speakerEntity.getY());
            double ez = MathHelper.lerp(delta, speakerEntity.prevZ, speakerEntity.getZ());
            double headTop = ey + Math.max(1.20D, speakerEntity.getHeight()) + 0.36D;
            return FolioWorldProjector.project(mc, new Vec3d(ex, headTop, ez), sw, sh);
        }
        if (seat >= 0 && seat < 4) {
            boolean topDown = TableTopDownCamera.isTopDownOrBlending() || TableTopDownCamera.isBoardOverhead(mc);
            Vec3d anchor = FolioWorldProjector.seatHeadWorldPos(mc, table, seat, delta, topDown);
            return FolioWorldProjector.project(mc, anchor, sw, sh);
        }
        return null;
    }

    private static void drawTopBubble(MinecraftClient mc, DrawContext c, int sw, int sh,
                                      int topSafeY, int bottomSafeY,
                                      Text speakerText, Text lineText, float alpha,
                                      FolioHudRenderer.PlaqueHit plaque,
                                      FolioWorldProjector.ScreenPos headPos) {
        int a = Math.min(255, Math.max(0, Math.round(alpha * 255.0F)));
        if (a < 8) return;

        TextRenderer tr = mc.textRenderer;
        Text formatted = Text.translatable("voice.ballsports.subtitle_format",
                speakerText.copy().formatted(Formatting.GOLD),
                lineText.copy().formatted(Formatting.WHITE)).formatted(Formatting.GOLD);

        int maxW = Math.min(228, Math.max(116, sw - TabletopBubbleLayout.EDGE_PAD * 2 - 12));
        List<OrderedText> wrapped = tr.wrapLines(formatted, maxW - 16);
        if (wrapped.isEmpty()) return;

        int lineCount = Math.min(3, wrapped.size());
        int longest = 0;
        for (int i = 0; i < lineCount; i++) {
            longest = Math.max(longest, tr.getWidth(wrapped.get(i)));
        }
        int boxW = Math.min(maxW, Math.max(88, longest + 16));
        int boxH = 8 + lineCount * 10;

        boolean hasPlaque = plaque != null;
        boolean headVisible = headPos != null && headPos.visible;
        TabletopBubbleLayout.Placement p = TabletopBubbleLayout.place(
                sw, sh, boxW, boxH, topSafeY, bottomSafeY,
                hasPlaque,
                hasPlaque ? plaque.x : 0.0F,
                hasPlaque ? plaque.y : 0.0F,
                hasPlaque ? plaque.w : 0.0F,
                hasPlaque ? plaque.h : 0.0F,
                hasPlaque && plaque.selfCapsule,
                headVisible,
                headVisible ? headPos.sx : 0.0F,
                headVisible ? headPos.sy : 0.0F);

        int bg = (Math.min(255, Math.round(a * 0.90F)) << 24) | BG_RGB;
        int border = (Math.min(255, Math.round(a * 0.96F)) << 24) | BORDER_RGB;
        int accent = (a << 24) | ACCENT_RGB;
        int shadow = (Math.min(255, Math.round(a * 0.36F)) << 24);
        int sheen = (Math.min(255, Math.round(a * 0.18F)) << 24) | 0xFFFFFF;
        int textColor = (a << 24) | TEXT_RGB;

        // Flush lower batches and draw strictly at BUBBLE_TOP_Z (480.0F) above all cards & modals.
        c.draw();
        c.getMatrices().push();
        c.getMatrices().translate(0.0F, 0.0F, p.z);

        // Soft drop shadow
        c.fill(p.x + 2, p.y + 2, p.x + p.width + 2, p.y + p.height + 2, shadow);
        // Crisp 1px gold frame + translucent dark obsidian body + subtle sheen + gold left stripe
        c.fill(p.x - 1, p.y - 1, p.x + p.width + 1, p.y + p.height + 1, border);
        c.fill(p.x, p.y, p.x + p.width, p.y + p.height, bg);
        c.fill(p.x, p.y, p.x + p.width, p.y + 1, sheen);
        c.fill(p.x, p.y, p.x + 2, p.y + p.height, accent);

        // Optional compact downward speech tail pointing toward the speaking maid / plaque
        if (p.drawTail && p.y + p.height + 5 < sh) {
            int tx = p.tailX;
            int ty = p.y + p.height;
            c.fill(tx - 4, ty, tx + 5, ty + 1, bg);
            c.fill(tx - 4, ty + 1, tx + 5, ty + 2, border);
            c.fill(tx - 3, ty + 1, tx + 4, ty + 2, bg);
            c.fill(tx - 3, ty + 2, tx + 4, ty + 3, border);
            c.fill(tx - 2, ty + 2, tx + 3, ty + 3, bg);
            c.fill(tx - 2, ty + 3, tx + 3, ty + 4, border);
            c.fill(tx - 1, ty + 3, tx + 2, ty + 4, bg);
            c.fill(tx - 1, ty + 4, tx + 2, ty + 5, border);
        }

        for (int i = 0; i < lineCount; i++) {
            c.drawTextWithShadow(tr, wrapped.get(i), p.x + 7, p.y + 4 + i * 10, textColor);
        }

        c.getMatrices().pop();
    }
}
