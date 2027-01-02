package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.card.client.AirClient;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleState;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Renders the unified in-game maid voice subtitle bar for active match/table participants.
 * Spectators never receive this S2C packet; they receive spectator chat instead.
 */
public final class MaidVoiceSubtitleOverlay {
    private static final MaidVoiceSubtitleState STATE = new MaidVoiceSubtitleState();
    private static int seq;
    private static volatile java.util.function.Predicate<MinecraftClient> tabletopOverlayActive;

    private static final int SUB_BG = 0x101820;
    private static final int BORDER_GOLD = 0xDAA952;
    private static final int ACCENT_GOLD = 0xFFD86B;

    private MaidVoiceSubtitleOverlay() {
    }

    public static void registerTabletopOverlayActiveCheck(java.util.function.Predicate<MinecraftClient> check) {
        tabletopOverlayActive = check;
    }

    public static boolean isTabletopOverlayActive(MinecraftClient mc) {
        java.util.function.Predicate<MinecraftClient> check = tabletopOverlayActive;
        return check != null && mc != null && check.test(mc);
    }

    public static float activeAlpha(MinecraftClient mc, float tickDelta) {
        if (mc == null || mc.world == null || STATE.translationKey().isEmpty()) {
            return 0.0F;
        }
        return STATE.alpha(mc.world.getTime(), tickDelta);
    }

    public static int activeSpeakerEntityId() {
        return STATE.speakerEntityId();
    }

    public static String activeSpeakerName() {
        return STATE.speaker();
    }

    public static String activeTranslationKey() {
        return STATE.translationKey();
    }

    public static void register() {
        BallSportsServices.client().registerS2C(MaidVoiceSubtitleRouter.CHANNEL, buf -> {
            final String speaker = buf.readString(128);
            final String key = buf.readString(256);
            final int speakerEntityId = buf.isReadable() ? buf.readInt() : -1;
            final byte kind = buf.isReadable() ? buf.readByte() : MaidVoiceSubtitleRouter.KIND_UI_SUBTITLE;
            final String chatPrefixKey = buf.isReadable() ? buf.readString(128) : "";
            final MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null || BallSportsClientSettings.getMaidVoiceFrequency() <= 0) {
                    return;
                }
                // Always mirror UI subtitle packets into STATE so open tabletop Screens can render
                // crisp top-layer overhead bubbles above all cards regardless of 3D bubble mode.
                if (kind == MaidVoiceSubtitleRouter.KIND_UI_SUBTITLE) {
                    STATE.push(++seq, speaker, speakerEntityId, key, mc.world.getTime());
                }
                Runnable fallback = () -> {
                    if (kind == MaidVoiceSubtitleRouter.KIND_UI_SUBTITLE) {
                        return;
                    }
                    if (mc.player == null) {
                        return;
                    }
                    Text speakerText = null;
                    if (speakerEntityId >= 0) {
                        Entity speakerEntity = mc.world.getEntityById(speakerEntityId);
                        if (speakerEntity != null) {
                            speakerText = MaidVoiceSubtitleRouter.maidDisplayNameText(speakerEntity);
                        }
                    }
                    if (speakerText == null) {
                        speakerText = MaidVoiceSubtitleRouter.speakerText(speaker);
                    }
                    Text chat = kind == MaidVoiceSubtitleRouter.KIND_DIRECT_CHAT
                            ? MaidVoiceSubtitleRouter.directChat(speakerText, key)
                            : MaidVoiceSubtitleRouter.spectatorChat(speakerText, key, chatPrefixKey);
                    mc.player.sendMessage(chat, false);
                };
                MaidDialogueDisplayMode.tryDispatchClient(speakerEntityId, key, fallback);
            });
        });
    }

    public static void reset() {
        STATE.clear();
        MaidDialogueDisplayMode.resetBridge();
    }

    public static boolean hasActiveSubtitle(MinecraftClient mc) {
        if (mc == null || mc.world == null || STATE.translationKey().isEmpty()) {
            return false;
        }
        return STATE.alpha(mc.world.getTime(), 0.0F) > 0.01F;
    }

    public static void render(DrawContext ctx, MinecraftClient mc, float tickDelta,
                              boolean billiardsInStance, boolean holdingSportsControl,
                              boolean volleyActive, int volleyPowerTop) {
        if (ctx == null || mc == null || mc.world == null || mc.player == null || mc.options.hudHidden) {
            return;
        }
        // Tabletop screens (FolioActionScreen / RoundScreen / CardSpectatorScreen) take exclusive
        // top-layer ownership above cards; outside those screens, MAID_BUBBLE defers to 3D bubbles.
        if (isTabletopOverlayActive(mc)) {
            return;
        }
        if (BallSportsClientSettings.getMaidDialogueDisplayMode() == MaidDialogueDisplayMode.Mode.MAID_BUBBLE
                && MaidDialogueDisplayMode.hasBubbleSink()) {
            return;
        }
        long now = mc.world.getTime();
        float alpha = STATE.alpha(now, tickDelta);
        int a = Math.round(alpha * 255f);
        if (a < 8 || STATE.translationKey().isEmpty()) {
            return;
        }
        TextRenderer tr = mc.textRenderer;
        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();

        Text speakerText = null;
        if (STATE.speakerEntityId() >= 0) {
            Entity speakerEntity = mc.world.getEntityById(STATE.speakerEntityId());
            if (speakerEntity != null) {
                speakerText = MaidVoiceSubtitleRouter.maidDisplayNameText(speakerEntity);
            }
        }
        if (speakerText == null) {
            speakerText = MaidVoiceSubtitleRouter.speakerText(STATE.speaker());
        }
        speakerText = speakerText.copy().formatted(Formatting.GOLD);
        Text lineText = Text.translatable(STATE.translationKey()).formatted(Formatting.WHITE);
        Text full = Text.translatable("voice.ballsports.subtitle_format", speakerText, lineText)
                .formatted(Formatting.GOLD);

        int maxW = Math.min(320, Math.max(120, sw - 48));
        List<OrderedText> wrapped = tr.wrapLines(full, maxW - 18);
        if (wrapped.isEmpty()) {
            return;
        }
        int lineCount = Math.min(2, wrapped.size());
        int longest = 0;
        for (int i = 0; i < lineCount; i++) {
            longest = Math.max(longest, tr.getWidth(wrapped.get(i)));
        }
        int boxW = Math.min(maxW, Math.max(108, longest + 18));
        int boxH = 8 + lineCount * 11;
        int bx = (sw - boxW) / 2;
        int by = resolveTopY(mc, sh, boxH, billiardsInStance, holdingSportsControl, volleyActive, volleyPowerTop);

        int bg = (Math.min(255, Math.round(a * 0.80f)) << 24) | SUB_BG;
        int border = (Math.min(255, Math.round(a * 0.90f)) << 24) | BORDER_GOLD;
        int accent = (a << 24) | ACCENT_GOLD;
        int textColor = (a << 24) | 0xFFF6E7;

        ctx.fill(bx - 1, by - 1, bx + boxW + 1, by + boxH + 1, border);
        ctx.fill(bx, by, bx + boxW, by + boxH, bg);
        ctx.fill(bx, by, bx + 2, by + boxH, accent);
        for (int i = 0; i < lineCount; i++) {
            ctx.drawCenteredTextWithShadow(tr, wrapped.get(i), sw / 2 + 1, by + 4 + i * 11, textColor);
        }
    }

    private static int resolveTopY(MinecraftClient mc, int sh, int boxH,
                                   boolean billiardsInStance, boolean holdingSportsControl,
                                   boolean volleyActive, int volleyPowerTop) {
        if (AirClient.seated(mc) != null) {
            return Math.max(54, sh - 46 - boxH);
        }
        if (volleyActive) {
            return Math.max(42, volleyPowerTop - 12 - boxH);
        }
        if (mc.player.getVehicle() instanceof MahjongSeatEntity) {
            return Math.max(54, sh - 54 - boxH);
        }
        if (mc.player.getVehicle() instanceof XiangqiSeatEntity) {
            return Math.max(44, sh - 46 - boxH);
        }
        if (billiardsInStance) {
            int baseBottom = Math.max(100, sh - 89);
            return Math.max(44, baseBottom - 66 - boxH);
        }
        if (holdingSportsControl) {
            boolean hasArmor = mc.player.getArmor() > 0;
            int bottomAnchor = sh - (hasArmor ? 54 : 44);
            if (BallSportsClientSettings.isShowStaminaHud() && BallSportsClientState.isMatchStaminaActive()) {
                bottomAnchor -= 13;
            }
            return Math.max(42, bottomAnchor - 92 - boxH);
        }
        return Math.max(44, sh - 56 - boxH);
    }
}
