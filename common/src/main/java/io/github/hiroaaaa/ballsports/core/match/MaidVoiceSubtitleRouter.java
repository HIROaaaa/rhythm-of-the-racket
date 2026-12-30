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
    public static final String DEFAULT_SPECTATOR_PREFIX_KEY = "voice.ballsports.spectator_prefix";
    public static final byte KIND_UI_SUBTITLE = 0;
    public static final byte KIND_DIRECT_CHAT = 1;
    public static final byte KIND_SPECTATOR_CHAT = 2;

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
        return spectatorChat(speaker, translationKey, DEFAULT_SPECTATOR_PREFIX_KEY);
    }

    public static Text spectatorChat(Text speaker, String translationKey, String prefixKey) {
        String safePrefix = (prefixKey == null || prefixKey.isEmpty()) ? DEFAULT_SPECTATOR_PREFIX_KEY : prefixKey;
        return Text.translatable(safePrefix).formatted(Formatting.GOLD)
                .append(directChat(speaker, translationKey));
    }

    public static void sendToParticipant(ServerPlayerEntity player, String speaker, String translationKey) {
        sendToParticipant(player, speaker, translationKey, -1);
    }

    public static void sendToParticipant(ServerPlayerEntity player, String speaker, String translationKey,
                                         int speakerEntityId) {
        sendToPlayer(player, speaker, translationKey, speakerEntityId, KIND_UI_SUBTITLE, "");
    }

    public static void sendToPlayer(ServerPlayerEntity player, String speaker, String translationKey,
                                    int speakerEntityId, byte kind) {
        sendToPlayer(player, speaker, translationKey, speakerEntityId, kind, "");
    }

    public static void sendToPlayer(ServerPlayerEntity player, String speaker, String translationKey,
                                    int speakerEntityId, byte kind, String chatPrefixKey) {
        if (player == null || player.isDisconnected() || translationKey == null || translationKey.isEmpty()) {
            return;
        }
        final String safeSpeaker = speaker == null ? "" : speaker;
        final String safeKey = translationKey;
        final String safePrefix = chatPrefixKey == null ? "" : chatPrefixKey;
        BallSportsServices.PLATFORM.sendToPlayer(player, CHANNEL, buf -> {
            buf.writeString(safeSpeaker, 128);
            buf.writeString(safeKey, 256);
            buf.writeInt(speakerEntityId);
            buf.writeByte(kind);
            buf.writeString(safePrefix, 128);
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
        int priority = (translationKey.endsWith(".win") || translationKey.endsWith(".lose")
                || translationKey.endsWith(".fever"))
                ? MaidVoiceFrequency.PRIORITY_HIGH
                : MaidVoiceFrequency.PRIORITY_MEDIUM;
        Set<UUID> allowed = MaidVoiceFrequency.selectRecipients(world, maid, participants, radius, priority, 40);
        if (allowed.isEmpty()) {
            return;
        }
        dispatchSubtitleAndChatToRecipients(world, maid, translationKey, participants, radius,
                false, directChatOnly, allowed);
    }

    public static void dispatchSubtitleAndChatToRecipients(ServerWorld world, Entity maid, String translationKey,
                                                           Collection<UUID> participants, double radius,
                                                           boolean virtualAi, boolean directChatOnly,
                                                           Set<UUID> allowedRecipients) {
        if (world == null || maid == null || virtualAi || translationKey == null || translationKey.isEmpty()) {
            return;
        }
        if (allowedRecipients != null && allowedRecipients.isEmpty()) {
            return;
        }
        String speaker = maidDisplayName(maid);
        int speakerEntityId = maid.getId();
        Map<UUID, Double> distMap = new HashMap<UUID, Double>();
        Map<UUID, ServerPlayerEntity> byUuid = new HashMap<UUID, ServerPlayerEntity>();
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p == null || p.isDisconnected()) {
                continue;
            }
            if (allowedRecipients != null && !allowedRecipients.contains(p.getUuid())) {
                continue;
            }
            distMap.put(p.getUuid(), Double.valueOf(p.squaredDistanceTo(maid)));
            byUuid.put(p.getUuid(), p);
        }
        if (distMap.isEmpty()) {
            return;
        }
        Set<UUID> participantSet = toParticipantSet(participants);
        RouteResult result = route(distMap, participantSet, radius, false, directChatOnly);
        for (UUID uiId : result.uiRecipients) {
            sendToParticipant(byUuid.get(uiId), speaker, translationKey, speakerEntityId);
        }
        if (!result.chatRecipients.isEmpty()) {
            byte chatKind = directChatOnly ? KIND_DIRECT_CHAT : KIND_SPECTATOR_CHAT;
            for (UUID chatId : result.chatRecipients) {
                ServerPlayerEntity sp = byUuid.get(chatId);
                if (sp != null && !sp.isDisconnected()) {
                    sendToPlayer(sp, speaker, translationKey, speakerEntityId, chatKind);
                }
            }
        }
    }
}
