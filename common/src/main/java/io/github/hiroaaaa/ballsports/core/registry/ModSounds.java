package io.github.hiroaaaa.ballsports.core.registry;

import io.github.hiroaaaa.ballsports.card.CardVoice;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleVoice;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import net.minecraft.sound.SoundEvent;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 模组音效事件注册表（含四规则麻将日语事件播报语音）。
 */
public final class ModSounds {

	public static SoundEvent MAHJONG_VOICE_ROUND_START;
	public static SoundEvent MAHJONG_VOICE_CHI;
	public static SoundEvent MAHJONG_VOICE_PON;
	public static SoundEvent MAHJONG_VOICE_KAN;
	public static SoundEvent MAHJONG_VOICE_RIICHI;
	public static SoundEvent MAHJONG_VOICE_DOUBLE_RIICHI;
	public static SoundEvent MAHJONG_VOICE_TENPAI;
	public static SoundEvent MAHJONG_VOICE_FLOWER;
	public static SoundEvent MAHJONG_VOICE_DORA;
	public static SoundEvent MAHJONG_VOICE_TSUMO;
	public static SoundEvent MAHJONG_VOICE_RON;
	public static SoundEvent MAHJONG_VOICE_DRAW;
	public static SoundEvent MAHJONG_VOICE_MANGAN;
	public static SoundEvent MAHJONG_VOICE_HANEMAN;
	public static SoundEvent MAHJONG_VOICE_BAIMAN;
	public static SoundEvent MAHJONG_VOICE_SANBAIMAN;
	public static SoundEvent MAHJONG_VOICE_YAKUMAN;
	public static SoundEvent MAHJONG_VOICE_RINSHAN;
	public static SoundEvent MAHJONG_VOICE_CHANKAN;
	public static SoundEvent MAHJONG_VOICE_HAITEI;

	public static SoundEvent BILLIARDS_CUE_HIT;
	public static SoundEvent BILLIARDS_CUE_SOFT;
	public static SoundEvent BILLIARDS_BALL_CLACK;
	public static SoundEvent BILLIARDS_CUSHION;
	public static SoundEvent BILLIARDS_POCKET;

	private static final Map<String, SoundEvent> VOICE_BY_SLOT = new HashMap<String, SoundEvent>();

	private ModSounds() {
	}

	private static final Map<String, SoundEvent> MAID_LINES = new HashMap<String, SoundEvent>();
	private static final Map<CardVoice, SoundEvent> CARD_VOICES = new EnumMap<CardVoice, SoundEvent>(CardVoice.class);
	private static final Map<String, SoundEvent> CARD_VOICE_BY_ID = new HashMap<String, SoundEvent>();
	private static final Map<XiangqiVoice, SoundEvent> XIANGQI_VOICES = new EnumMap<XiangqiVoice, SoundEvent>(XiangqiVoice.class);
	private static final Map<String, SoundEvent> XIANGQI_VOICE_BY_ID = new HashMap<String, SoundEvent>();
	private static final Map<MaidNewVoice, SoundEvent> NEW_MAID_VOICES = new EnumMap<MaidNewVoice, SoundEvent>(MaidNewVoice.class);
	private static final Map<String, SoundEvent> NEW_MAID_VOICE_BY_ID = new HashMap<String, SoundEvent>();
	private static final Map<MoleVoice, SoundEvent> MOLE_VOICES = new EnumMap<MoleVoice, SoundEvent>(MoleVoice.class);
	private static final Map<String, SoundEvent> MOLE_VOICE_BY_ID = new HashMap<String, SoundEvent>();

	public static SoundEvent maidLine(String slot) {
		return MAID_LINES.get(slot);
	}

	public static SoundEvent cardVoice(CardVoice voice) {
		return voice == null ? null : CARD_VOICES.get(voice);
	}

	public static SoundEvent cardVoice(String id) {
		return id == null ? null : CARD_VOICE_BY_ID.get(id);
	}

	public static Map<String, SoundEvent> getRegisteredCardVoices() {
		return Collections.unmodifiableMap(CARD_VOICE_BY_ID);
	}

	public static SoundEvent xiangqiVoice(XiangqiVoice voice) {
		return voice == null ? null : XIANGQI_VOICES.get(voice);
	}

	public static SoundEvent xiangqiVoice(String id) {
		return id == null ? null : XIANGQI_VOICE_BY_ID.get(id);
	}

	public static Map<String, SoundEvent> getRegisteredXiangqiVoices() {
		return Collections.unmodifiableMap(XIANGQI_VOICE_BY_ID);
	}

	public static SoundEvent newMaidVoice(MaidNewVoice voice) {
		return voice == null ? null : NEW_MAID_VOICES.get(voice);
	}

	public static SoundEvent newMaidVoice(String id) {
		return id == null ? null : NEW_MAID_VOICE_BY_ID.get(id);
	}

	public static Map<String, SoundEvent> getRegisteredNewMaidVoices() {
		return Collections.unmodifiableMap(NEW_MAID_VOICE_BY_ID);
	}

	public static SoundEvent moleVoice(MoleVoice voice) {
		return voice == null ? null : MOLE_VOICES.get(voice);
	}

	public static SoundEvent moleVoice(String id) {
		return id == null ? null : MOLE_VOICE_BY_ID.get(id);
	}

	public static Map<String, SoundEvent> getRegisteredMoleVoices() {
		return Collections.unmodifiableMap(MOLE_VOICE_BY_ID);
	}

	public static void register() {
		for (MaidVoiceRules.Line line : MaidVoiceRules.Line.values()) {
			for (int i = 0; i < line.count; i++) {
				String slot = line.slot(i);
				regSound("maid." + slot, sound -> MAID_LINES.put(slot, sound));
			}
		}
		for (CardVoice voice : CardVoice.values()) {
			regSound(voice.soundPath(), sound -> {
				CARD_VOICES.put(voice, sound);
				CARD_VOICE_BY_ID.put(voice.id(), sound);
			});
		}
		for (XiangqiVoice voice : XiangqiVoice.values()) {
			regSound(voice.soundPath(), sound -> {
				XIANGQI_VOICES.put(voice, sound);
				XIANGQI_VOICE_BY_ID.put(voice.id(), sound);
			});
		}
		for (MaidNewVoice voice : MaidNewVoice.values()) {
			regSound(voice.soundPath(), sound -> {
				NEW_MAID_VOICES.put(voice, sound);
				NEW_MAID_VOICE_BY_ID.put(voice.id(), sound);
			});
		}
		for (MoleVoice voice : MoleVoice.values()) {
			regSound(voice.soundPath(), sound -> {
				MOLE_VOICES.put(voice, sound);
				MOLE_VOICE_BY_ID.put(voice.id(), sound);
			});
		}

		regVoice("round_start", s -> MAHJONG_VOICE_ROUND_START = s);
		regVoice("chi", s -> MAHJONG_VOICE_CHI = s);
		regVoice("pon", s -> MAHJONG_VOICE_PON = s);
		regVoice("kan", s -> MAHJONG_VOICE_KAN = s);
		regVoice("riichi", s -> MAHJONG_VOICE_RIICHI = s);
		regVoice("double_riichi", s -> MAHJONG_VOICE_DOUBLE_RIICHI = s);
		regVoice("tenpai", s -> MAHJONG_VOICE_TENPAI = s);
		regVoice("flower", s -> MAHJONG_VOICE_FLOWER = s);
		regVoice("dora", s -> MAHJONG_VOICE_DORA = s);
		regVoice("tsumo", s -> MAHJONG_VOICE_TSUMO = s);
		regVoice("ron", s -> MAHJONG_VOICE_RON = s);
		regVoice("draw", s -> MAHJONG_VOICE_DRAW = s);
		regVoice("mangan", s -> MAHJONG_VOICE_MANGAN = s);
		regVoice("haneman", s -> MAHJONG_VOICE_HANEMAN = s);
		regVoice("baiman", s -> MAHJONG_VOICE_BAIMAN = s);
		regVoice("sanbaiman", s -> MAHJONG_VOICE_SANBAIMAN = s);
		regVoice("yakuman", s -> MAHJONG_VOICE_YAKUMAN = s);
		regVoice("rinshan", s -> MAHJONG_VOICE_RINSHAN = s);
		regVoice("chankan", s -> MAHJONG_VOICE_CHANKAN = s);
		regVoice("haitei", s -> MAHJONG_VOICE_HAITEI = s);

		regSound("billiards.cue_hit", s -> BILLIARDS_CUE_HIT = s);
		regSound("billiards.cue_soft", s -> BILLIARDS_CUE_SOFT = s);
		regSound("billiards.ball_clack", s -> BILLIARDS_BALL_CLACK = s);
		regSound("billiards.cushion", s -> BILLIARDS_CUSHION = s);
		regSound("billiards.pocket", s -> BILLIARDS_POCKET = s);
	}

	private static void regSound(String path, Consumer<SoundEvent> setter) {
		Registrar.soundEvent(path, () -> SoundEvent.of(Registrar.id(path)), setter);
	}

	private static void regVoice(String slot, Consumer<SoundEvent> setter) {
		String path = "mahjong.voice." + slot;
		Registrar.soundEvent(path, () -> SoundEvent.of(Registrar.id(path)), sound -> {
			setter.accept(sound);
			VOICE_BY_SLOT.put(slot, sound);
		});
	}

	public static SoundEvent forMahjongVoiceSlot(String slot) {
		if (slot == null) {
			return null;
		}
		return VOICE_BY_SLOT.get(slot);
	}

	public static Map<String, SoundEvent> getRegisteredVoiceSlots() {
		return Collections.unmodifiableMap(VOICE_BY_SLOT);
	}

	public static boolean isMahjongVoiceSound(net.minecraft.util.Identifier id) {
		if (id == null || !"ballsports".equals(id.getNamespace())) {
			return false;
		}
		String path = id.getPath();
		if (path == null || !path.startsWith("mahjong.voice.")) {
			return false;
		}
		return forMahjongVoiceSlot(path.substring("mahjong.voice.".length())) != null;
	}

	public static int mahjongVoicePriority(net.minecraft.util.Identifier id) {
		if (id == null || !"ballsports".equals(id.getNamespace())) {
			return 0;
		}
		String path = id.getPath();
		if (path == null || !path.startsWith("mahjong.voice.")) {
			return 0;
		}
		String slot = path.substring("mahjong.voice.".length());
		if ("tsumo".equals(slot) || "ron".equals(slot) || "mangan".equals(slot)
			|| "haneman".equals(slot) || "baiman".equals(slot)
			|| "sanbaiman".equals(slot) || "yakuman".equals(slot)) {
			return 3;
		}
		if ("riichi".equals(slot) || "double_riichi".equals(slot) || "kan".equals(slot)
			|| "rinshan".equals(slot) || "chankan".equals(slot)
			|| "haitei".equals(slot) || "tenpai".equals(slot)) {
			return 2;
		}
		return 1;
	}
}
