package io.github.hiroaaaa.ballsports.core.match;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Routes maid voice subtitles by game category:
 * - sports games -> direct chat line to participants and nearby players (never HUD subtitle overlay)
 * - board/card games -> participants get S2C HUD subtitle packet only; nearby spectators get spectator chat
 * - empty-seat virtual AI -> completely silent (no UI subtitle, no chat)
 */
public final class MaidVoiceSubtitleRouter {
    public static final Identifier CHANNEL = BallSportsMod.id("maid_voice_subtitle");
    public static final String DEFAULT_SPEAKER_KEY = "voice.ballsports.default_speaker";

    public static final class RouteResult {
        public final List<UUID> uiRecipients;
        public final List<UUID> chatRecipients;

        public RouteResult(List<UUID> uiRecipients, List<UUID> chatRecipients) {
            this.uiRecipients = uiRecipients;
            this.chatRecipients = chatRecipients;
        }
    }

    private MaidVoiceSubtitleRouter() {
    }

    public static boolean isSportGame(MaidVoiceRules.Game game) {
        if (game == null) {
            return false;
        }
        switch (game) {
            case PINGPONG:
            case BADMINTON:
            case BILLIARDS:
            case BASEBALL:
                return true;
            default:
                return false;
        }
    }

    public static boolean isSportVoiceGroup(String group) {
        return "volley".equals(group) || "whac".equals(group);
    }

    public static RouteResult route(Map<UUID, Double> playerDistSq, Set<UUID> participants,
                                    double radius, boolean virtualAi) {
        return route(playerDistSq, participants, radius, virtualAi, false);
    }

    public static RouteResult route(Map<UUID, Double> playerDistSq, Set<UUID> participants,
                                    double radius, boolean virtualAi, boolean directChatOnly) {
        List<UUID> ui = new ArrayList<UUID>();
        List<UUID> chat = new ArrayList<UUID>();
        if (virtualAi || playerDistSq == null || playerDistSq.isEmpty()) {
            return new RouteResult(ui, chat);
        }
        double limitSq = radius > 0.0 ? radius * radius : -1.0;
        for (Map.Entry<UUID, Double> entry : playerDistSq.entrySet()) {
            UUID id = entry.getKey();
            if (id == null) {
                continue;
            }
            boolean isParticipant = participants != null && participants.contains(id);
            Double distSq = entry.getValue();
            boolean inRange = limitSq > 0.0 && distSq != null && distSq.doubleValue() <= limitSq;
            if (directChatOnly) {
                if (isParticipant || inRange) {
                    chat.add(id);
                }
                continue;
            }
            if (isParticipant) {
                ui.add(id);
                continue;
            }
            if (inRange) {
                chat.add(id);
            }
        }
        return new RouteResult(ui, chat);
    }

    public static Set<UUID> toParticipantSet(Collection<UUID> ids) {
        Set<UUID> set = new HashSet<UUID>();
        if (ids == null) {
            return set;
        }
        for (UUID id : ids) {
            if (id != null) {
                set.add(id);
            }
        }
        return set;
    }

    public static String resolveMaidDisplayName(String customName, String defaultName) {
        return resolveMaidDisplayName(customName, null, defaultName, "");
    }

    public static String resolveMaidDisplayName(String customName, String displayName,
                                                String defaultName, String fallbackName) {
        if (customName != null && !customName.trim().isEmpty()) {
            return customName;
        }
        if (displayName != null && !displayName.trim().isEmpty()) {
            return displayName;
        }
        if (defaultName != null && !defaultName.trim().isEmpty()) {
            return defaultName;
        }
        return fallbackName == null ? "" : fallbackName;
    }

    public static String maidDisplayName(Entity maid) {
        if (maid == null) {
            return "";
        }
        Text custom = maid.getCustomName();
        String customStr = custom == null ? null : custom.getString();
        Text display = maid.getDisplayName();
        String displayStr = display == null ? null : display.getString();
        Text name = maid.getName();
        String nameStr = name == null ? null : name.getString();
        String typeStr = maid.getType() != null && maid.getType().getName() != null
                ? maid.getType().getName().getString()
                : "";
        return resolveMaidDisplayName(customStr, displayStr, nameStr, typeStr);
    }

    public static Text maidDisplayNameText(Entity maid) {
        if (maid == null) {
            return Text.translatable(DEFAULT_SPEAKER_KEY);
        }
        Text custom = maid.getCustomName();
        if (custom != null && !custom.getString().trim().isEmpty()) {
            return custom.copy();
        }
        Text display = maid.getDisplayName();
        if (display != null && !display.getString().trim().isEmpty()) {
            return display.copy();
        }
        Text name = maid.getName();
        if (name != null && !name.getString().trim().isEmpty()) {
            return name.copy();
        }
        if (maid.getType() != null && maid.getType().getName() != null
                && !maid.getType().getName().getString().trim().isEmpty()) {
            return maid.getType().getName().copy();
        }
        return Text.translatable(DEFAULT_SPEAKER_KEY);
    }

    public static Text speakerText(String maidName) {
        if (maidName != null && !maidName.trim().isEmpty()) {
            return Text.literal(maidName);
        }
        return Text.translatable(DEFAULT_SPEAKER_KEY);
    }

    public static Text speakerText(Text speaker) {
        if (speaker != null && !speaker.getString().trim().isEmpty()) {
            return speaker.copy();
        }
        return Text.translatable(DEFAULT_SPEAKER_KEY);
    }

    public static Text directChat(String maidName, String translationKey) {
        return directChat(speakerText(maidName), translationKey);
    }

    public static Text directChat(Text speaker, String translationKey) {
        return Text.translatable("voice.ballsports.subtitle_format",
                speakerText(speaker).copy().formatted(Formatting.LIGHT_PURPLE),
                Text.translatable(translationKey).formatted(Formatting.WHITE)).formatted(Formatting.LIGHT_PURPLE);
    }

    public static Text spectatorChat(String maidName, String translationKey) {
        return spectatorChat(speakerText(maidName), translationKey);
    }

    public static Text spectatorChat(Text speaker, String translationKey) {
        return Text.translatable("voice.ballsports.spectator_prefix").formatted(Formatting.GOLD)
                .append(directChat(speaker, translationKey));
    }

    public static void sendToParticipant(ServerPlayerEntity player, String speaker, String translationKey) {
        sendToParticipant(player, speaker, translationKey, -1);
    }

    public static void sendToParticipant(ServerPlayerEntity player, String speaker, String translationKey,
                                         int speakerEntityId) {
        if (player == null || player.isDisconnected() || translationKey == null || translationKey.isEmpty()) {
            return;
        }
        final String safeSpeaker = speaker == null ? "" : speaker;
        final String safeKey = translationKey;
        BallSportsServices.PLATFORM.sendToPlayer(player, CHANNEL, buf -> {
            buf.writeString(safeSpeaker, 128);
            buf.writeString(safeKey, 256);
            buf.writeInt(speakerEntityId);
        });
    }

    public static void dispatchSubtitleAndChat(ServerWorld world, Entity maid, String translationKey,
                                               Collection<UUID> participants, double radius, boolean virtualAi) {
        dispatchSubtitleAndChat(world, maid, translationKey, participants, radius, virtualAi, false);
    }

    public static void dispatchSubtitleAndChat(ServerWorld world, Entity maid, String translationKey,
                                               Collection<UUID> participants, double radius, boolean virtualAi,
                                               boolean directChatOnly) {
        if (world == null || maid == null || virtualAi || translationKey == null || translationKey.isEmpty()) {
            return;
        }
        String speaker = maidDisplayName(maid);
        Text speakerComponent = maidDisplayNameText(maid);
        int speakerEntityId = maid.getId();
        Map<UUID, Double> distMap = new HashMap<UUID, Double>();
        Map<UUID, ServerPlayerEntity> byUuid = new HashMap<UUID, ServerPlayerEntity>();
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p == null || p.isDisconnected()) {
                continue;
            }
            distMap.put(p.getUuid(), Double.valueOf(p.squaredDistanceTo(maid)));
            byUuid.put(p.getUuid(), p);
        }
        Set<UUID> participantSet = toParticipantSet(participants);
        RouteResult result = route(distMap, participantSet, radius, false, directChatOnly);
        for (UUID uiId : result.uiRecipients) {
            sendToParticipant(byUuid.get(uiId), speaker, translationKey, speakerEntityId);
        }
        if (!result.chatRecipients.isEmpty()) {
            Text chat = directChatOnly
                    ? directChat(speakerComponent, translationKey)
                    : spectatorChat(speakerComponent, translationKey);
            for (UUID chatId : result.chatRecipients) {
                ServerPlayerEntity sp = byUuid.get(chatId);
                if (sp != null && !sp.isDisconnected()) {
                    sp.sendMessage(chat, false);
                }
            }
        }
    }
}
