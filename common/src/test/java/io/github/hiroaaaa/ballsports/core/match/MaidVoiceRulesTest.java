package io.github.hiroaaaa.ballsports.core.match;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongData;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Game;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Line;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MaidVoiceRulesTest {
	@Test
	void sportsVoicesUseOnlyTheOptionalBridge() throws java.io.IOException {
		Set<String> calls = new HashSet<String>();
		try (java.io.InputStream in = MaidSpeech.class.getResourceAsStream("MaidSpeech.class")) {
			new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
				@Override
				public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
					return new MethodVisitor(Opcodes.ASM9) {
						@Override
						public void visitMethodInsn(int opcode, String owner, String method, String descriptor, boolean itf) {
							assertFalse(owner.startsWith("net/minecraft/network/") || owner.contains("touhoulittlemaid"));
							if (owner.endsWith("MaidSpeech$VoiceBridge")) calls.add(method);
						}
					};
				}
			}, ClassReader.SKIP_DEBUG);
		}
		assertEquals(java.util.Collections.singleton("prepare"), calls);
	}

	@Test
	void nativeMuteAndSpeechWindowsIncludeTheLongestRecording() {
		assertTrue(MaidVoiceRules.canSpeak(false, 0.5F, false));
		assertFalse(MaidVoiceRules.canSpeak(true, 1, false));
		assertFalse(MaidVoiceRules.canSpeak(false, 0, false));
		assertFalse(MaidVoiceRules.canSpeak(false, 1, true));
		assertTrue(MaidVoiceRules.postponeAmbient(45) + Math.ceil(9.6 * 20) < 0);
		assertEquals(-400, MaidVoiceRules.postponeAmbient(-400));
		UUID maid = UUID.randomUUID();
		MaidVoiceRules rules = new MaidVoiceRules();
		assertTrue(rules.allowNative(maid, 10));
		assertEquals(60, rules.delay(maid, "table", 10, true));
		rules.record(maid, "table", 70);
		assertFalse(rules.allowNative(maid, 269));
		assertTrue(rules.allowNative(UUID.randomUUID(), 75));
		assertTrue(rules.allowNative(maid, 270));
	}

	@Test
	void sportsPreemptOnlyTheSameMaidAndLateAudioCannotRestart() {
		MaidVoiceRules.Channels<String, String> channels = new MaidVoiceRules.Channels<String, String>();
		Set<String> stopped = new HashSet<String>();
		assertTrue(channels.start("a", "idle", false, s -> true, stopped::add));
		assertTrue(channels.start("a", "rally", true, s -> true, stopped::add));
		assertTrue(stopped.contains("idle") && channels.retired("idle"));
		assertFalse(channels.start("a", "tts", false, s -> true, stopped::add));
		assertTrue(channels.start("b", "ambient", false, s -> true, stopped::add));
		assertTrue(channels.start("a", "finale", true, s -> true, stopped::add));
		assertTrue(channels.retired("rally"));
		assertFalse(channels.retired("ambient"));
		assertTrue(channels.start("a", "native", false, s -> false, stopped::add));
		assertFalse(channels.retired("native"));
	}

	@Test
	void venueAndSpeakerCooldownsAreIndependentAndFinalesWaitForAudio() {
		MaidVoiceRules rules = new MaidVoiceRules();
		UUID a = UUID.randomUUID(), b = UUID.randomUUID();
		assertEquals(0, rules.delay(a, "one", 0, false));
		rules.record(a, "one", 10);
		assertEquals(440, rules.delay(a, "two", 10, false));
		assertEquals(300, rules.delay(b, "one", 10, false));
		assertEquals(0, rules.delay(b, "two", 10, false));
		assertEquals(1, rules.delay(b, "one", 209, true));
		assertEquals(0, rules.delay(a, "one", 210, true));
		assertEquals(0, rules.delay(a, "one", 450, false));
	}

	@Test
	void audioAndChatShareTheSameCutoff() {
		for (Game game : Game.values()) {
			int squared = game.radius * game.radius;
			assertEquals(1F, game.volume(0));
			assertEquals(0.5F, game.volume(squared * 0.875 * 0.875), 0.001F);
			assertEquals(0F, game.volume(squared));
			assertEquals(0F, game.volume(squared + 1));
		}
		assertEquals(1F, Game.BADMINTON.volume(20 * 20));
	}

	@Test
	void linesAreDistinctAndChatHasSeparateNameIdAndEmotion() {
		Set<String> slots = new HashSet<String>();
		for (Line line : Line.values()) {
			for (int i = 0; i < line.count; i++) assertTrue(slots.add(line.slot(i)));
			assertNotEquals(MaidVoiceRules.ID_COLOR, line.color);
			assertNotEquals(MaidVoiceRules.NAME_COLOR, line.color);
		}
		assertEquals(25, slots.size());
		assertNotEquals(MaidVoiceRules.ID_COLOR, MaidVoiceRules.NAME_COLOR);
		Text chat = MaidSpeech.chat(Text.literal("Alice"), 27, Line.TAUNT, Line.TAUNT.slot(0));
		assertEquals("Alice", chat.getSiblings().get(0).getString());
		assertEquals(" #27] ", chat.getSiblings().get(1).getString());
		assertEquals(Formatting.AQUA.getColorValue(), chat.getSiblings().get(0).getStyle().getColor().getRgb());
		assertEquals(Formatting.GRAY.getColorValue(), chat.getSiblings().get(1).getStyle().getColor().getRgb());
		assertEquals(Formatting.LIGHT_PURPLE.getColorValue(), chat.getSiblings().get(2).getStyle().getColor().getRgb());
		assertEquals(Line.CONGRATS, MaidVoiceRules.result(true, false, true));
		assertEquals(Line.MAID_POINT, MaidVoiceRules.result(true, true, true));
		assertEquals(Line.PLAYER_POINT, MaidVoiceRules.result(true, false, false));
		assertEquals(Line.HAPPY, MaidVoiceRules.result(false, true, true));
		assertEquals(Line.LOSE, MaidVoiceRules.result(false, false, true));
		assertNull(MaidVoiceRules.result(false, false, false));
	}

	@Test
	void businessIsOptInAndPreservesSavedTierAndDrill() {
		MaidPingPongData old = MaidPingPongData.CODEC.parse(JsonOps.INSTANCE,
				JsonParser.parseString("{\"difficulty\":4,\"drill_mode\":2}")).result().orElseThrow(AssertionError::new);
		assertFalse(old.business());
		MaidPingPongData updated = MaidPingPongData.CODEC.parse(JsonOps.INSTANCE,
				MaidPingPongData.CODEC.encodeStart(JsonOps.INSTANCE, old.withBusiness(true)).result().orElseThrow(AssertionError::new))
				.result().orElseThrow(AssertionError::new);
		assertTrue(updated.business());
		assertEquals(MaidPingPongDifficulty.GODLIKE, updated.difficulty());
		assertEquals(old.drillMode(), updated.drillMode());
		assertFalse(MaidPingPongData.DEFAULT.withBusiness(true).isDifficultyConfigured());
		assertFalse(updated.withBusiness(false).business());
		assertTrue(MaidVoiceRules.missChance(true, false, true) > MaidVoiceRules.missChance(true, false, false));
		assertTrue(MaidVoiceRules.missChance(false, true, false) > MaidVoiceRules.missChance(false, false, false));
	}

	@Test
	void ineligibleProfileBlocksSpeechWithoutBreakingTierLookup() throws java.io.IOException {
		MaidSpeech.MaidVoiceProfile eligible = new MaidSpeech.MaidVoiceProfile(true, 4);
		assertTrue(eligible.eligible);
		MaidSpeech.MaidVoiceProfile ineligible = new MaidSpeech.MaidVoiceProfile(false, 3, false);
		assertFalse(ineligible.eligible);
		assertEquals(3, ineligible.tier);

		try {
			MaidSpeech.register(e -> ineligible, (e, s) -> p -> {
				throw new AssertionError("prepare must not be called for ineligible profile");
			});
			assertEquals(1, MaidSpeech.difficulty(null));
			assertDoesNotThrow(() -> MaidSpeech.say(null, null, Game.PINGPONG, null, Line.HAPPY, true));
			assertDoesNotThrow(() -> MaidSpeech.result(null, null, Game.PINGPONG,
					java.util.Collections.emptyList(), java.util.Collections.emptyList(), true));
			assertDoesNotThrow(() -> MaidSpeech.returnedSmash(null, null, Game.PINGPONG, null, null));
			assertDoesNotThrow(() -> MaidSpeech.tick(null));
		} finally {
			MaidSpeech.register(e -> null, (e, l) -> null);
		}

		// Verify static guards exist in source for non-task maid isolation and non-recursive sound playback
		java.nio.file.Path root = java.nio.file.Paths.get("").toAbsolutePath();
		while (root != null && !java.nio.file.Files.exists(root.resolve("compat-maid"))) {
			root = root.getParent();
		}
		assertNotNull(root);
		String compatSrc = new String(java.nio.file.Files.readAllBytes(
				root.resolve("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/MaidPingPongCompat.java")),
				java.nio.charset.StandardCharsets.UTF_8);
		assertTrue(compatSrc.contains("isMaidEligibleForModVoice"));
		String mixinSrc = new String(java.nio.file.Files.readAllBytes(
				root.resolve("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/mixin/MaidVoiceMixin.java")),
				java.nio.charset.StandardCharsets.UTF_8);
		assertTrue(mixinSrc.contains("isMaidEligibleForModVoice"));
		String boardSrc = new String(java.nio.file.Files.readAllBytes(
				root.resolve("common/src/main/java/io/github/hiroaaaa/ballsports/core/match/ScoreboardBlockEntity.java")),
				java.nio.charset.StandardCharsets.UTF_8);
		assertTrue(boardSrc.contains("Float.isFinite(volume) && Float.isFinite(pitch)"));
	}
}
