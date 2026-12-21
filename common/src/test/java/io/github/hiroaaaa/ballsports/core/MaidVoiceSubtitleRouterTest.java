package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleState;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MaidVoiceSubtitleRouterTest {

    @Test
    void participantsReceiveOnlyUiAndSpectatorsReceiveOnlyChat() {
        UUID playerInMatch = UUID.randomUUID();
        UUID teammateInMatchFar = UUID.randomUUID();
        UUID nearbySpectator = UUID.randomUUID();
        UUID farSpectator = UUID.randomUUID();

        Map<UUID, Double> distSq = new HashMap<UUID, Double>();
        distSq.put(playerInMatch, Double.valueOf(16.0));
        distSq.put(teammateInMatchFar, Double.valueOf(900.0)); // still in match
        distSq.put(nearbySpectator, Double.valueOf(100.0));
        distSq.put(farSpectator, Double.valueOf(2500.0)); // outside radius 20

        Set<UUID> participants = new HashSet<UUID>(Arrays.asList(playerInMatch, teammateInMatchFar));
        MaidVoiceSubtitleRouter.RouteResult result =
                MaidVoiceSubtitleRouter.route(distSq, participants, 20.0, false);

        assertTrue(result.uiRecipients.contains(playerInMatch));
        assertTrue(result.uiRecipients.contains(teammateInMatchFar));
        assertFalse(result.uiRecipients.contains(nearbySpectator));
        assertFalse(result.uiRecipients.contains(farSpectator));

        assertFalse(result.chatRecipients.contains(playerInMatch));
        assertFalse(result.chatRecipients.contains(teammateInMatchFar));
        assertTrue(result.chatRecipients.contains(nearbySpectator));
        assertFalse(result.chatRecipients.contains(farSpectator));
    }

    @Test
    void virtualAiRemainsCompletelySilentForBothParticipantsAndSpectators() {
        UUID participant = UUID.randomUUID();
        UUID spectator = UUID.randomUUID();
        Map<UUID, Double> distSq = new HashMap<UUID, Double>();
        distSq.put(participant, Double.valueOf(4.0));
        distSq.put(spectator, Double.valueOf(9.0));

        MaidVoiceSubtitleRouter.RouteResult result = MaidVoiceSubtitleRouter.route(
                distSq, Collections.singleton(participant), 20.0, true);

        assertTrue(result.uiRecipients.isEmpty());
        assertTrue(result.chatRecipients.isEmpty());
    }

    @Test
    void maidDisplayNamePrefersCustomNameThenFallsBackToDefault() {
        assertEquals("Reimu", MaidVoiceSubtitleRouter.resolveMaidDisplayName("Reimu", "Little Maid"));
        assertEquals("Little Maid", MaidVoiceSubtitleRouter.resolveMaidDisplayName(null, "Little Maid"));
        assertEquals("Little Maid", MaidVoiceSubtitleRouter.resolveMaidDisplayName("   ", "Little Maid"));
    }

    @Test
    void subtitleStateFadesInHoldsFadesOutAndReplacesImmediately() {
        MaidVoiceSubtitleState state = new MaidVoiceSubtitleState();
        assertFalse(state.active(100L));
        assertTrue(state.push(1, "Marisa", "volley.ballsports.voice_line.volley_serve_1", 100L));
        assertFalse(state.push(1, "Old", "volley.ballsports.voice_line.volley_miss", 102L));

        assertEquals(0.0F, state.alpha(100L, 0.0F), 0.001F);
        assertEquals(0.5F, state.alpha(103L, 0.0F), 0.001F);
        assertEquals(1.0F, state.alpha(120L, 0.0F), 0.001F);
        assertTrue(state.alpha(169L, 0.0F) > 0.0F && state.alpha(169L, 0.0F) < 1.0F);
        assertFalse(state.active(100L + MaidVoiceSubtitleState.TOTAL_TICKS));

        assertTrue(state.push(2, "Sakuya", "volley.ballsports.voice_line.volley_spike_1", 130L));
        assertEquals("Sakuya", state.speaker());
        assertEquals("volley.ballsports.voice_line.volley_spike_1", state.translationKey());
        assertTrue(state.active(130L));
    }

    @Test
    void sportsRouteDirectlyToChatWithoutUiSubtitleOrDuplicates() {
        UUID nearParticipant = UUID.randomUUID();
        UUID farParticipant = UUID.randomUUID();
        UUID nearbySpectator = UUID.randomUUID();
        UUID farSpectator = UUID.randomUUID();

        Map<UUID, Double> distSq = new HashMap<UUID, Double>();
        distSq.put(nearParticipant, Double.valueOf(9.0));
        distSq.put(farParticipant, Double.valueOf(900.0));
        distSq.put(nearbySpectator, Double.valueOf(100.0));
        distSq.put(farSpectator, Double.valueOf(2500.0));

        Set<UUID> participants = new HashSet<UUID>(Arrays.asList(nearParticipant, farParticipant));
        MaidVoiceSubtitleRouter.RouteResult result =
                MaidVoiceSubtitleRouter.route(distSq, participants, 20.0, false, true);

        assertTrue(result.uiRecipients.isEmpty());
        assertEquals(3, result.chatRecipients.size());
        assertTrue(result.chatRecipients.contains(nearParticipant));
        assertTrue(result.chatRecipients.contains(farParticipant));
        assertTrue(result.chatRecipients.contains(nearbySpectator));
        assertFalse(result.chatRecipients.contains(farSpectator));

        MaidVoiceSubtitleRouter.RouteResult silent =
                MaidVoiceSubtitleRouter.route(distSq, participants, 20.0, true, true);
        assertTrue(silent.uiRecipients.isEmpty());
        assertTrue(silent.chatRecipients.isEmpty());
    }

    @Test
    void gameCategoryClassificationAndChatFormattingMatchSpec() {
        assertTrue(MaidVoiceSubtitleRouter.isSportGame(MaidVoiceRules.Game.PINGPONG));
        assertTrue(MaidVoiceSubtitleRouter.isSportGame(MaidVoiceRules.Game.BADMINTON));
        assertTrue(MaidVoiceSubtitleRouter.isSportGame(MaidVoiceRules.Game.BILLIARDS));
        assertTrue(MaidVoiceSubtitleRouter.isSportGame(MaidVoiceRules.Game.BASEBALL));
        assertFalse(MaidVoiceSubtitleRouter.isSportGame(MaidVoiceRules.Game.MAHJONG));
        assertFalse(MaidVoiceSubtitleRouter.isSportGame(MaidVoiceRules.Game.CARDS));
        assertFalse(MaidVoiceSubtitleRouter.isSportGame(null));

        assertTrue(MaidVoiceSubtitleRouter.isSportVoiceGroup("volley"));
        assertTrue(MaidVoiceSubtitleRouter.isSportVoiceGroup("whac"));
        assertFalse(MaidVoiceSubtitleRouter.isSportVoiceGroup("air"));
        assertFalse(MaidVoiceSubtitleRouter.isSportVoiceGroup("mono"));
        assertFalse(MaidVoiceSubtitleRouter.isSportVoiceGroup("party"));
        assertFalse(MaidVoiceSubtitleRouter.isSportVoiceGroup("spirit"));

        Text direct = MaidVoiceSubtitleRouter.directChat("Reimu", "voice.ballsports.maid_normal_win_happy_1");
        assertTrue(direct.getContent() instanceof TranslatableTextContent);
        assertEquals("voice.ballsports.subtitle_format", ((TranslatableTextContent) direct.getContent()).getKey());
        assertTrue(direct.getSiblings().isEmpty());

        Text spectator = MaidVoiceSubtitleRouter.spectatorChat("Reimu", "air.ballsports.voice_line.air_win");
        assertTrue(spectator.getContent() instanceof TranslatableTextContent);
        assertEquals("voice.ballsports.spectator_prefix", ((TranslatableTextContent) spectator.getContent()).getKey());
        assertEquals(1, spectator.getSiblings().size());
        assertEquals("voice.ballsports.subtitle_format",
                ((TranslatableTextContent) spectator.getSiblings().get(0).getContent()).getKey());
    }
}
