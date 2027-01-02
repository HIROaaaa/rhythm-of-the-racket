package io.github.hiroaaaa.ballsports.card;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency;
import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.PlayerPrivateView;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Comprehensive verification suite for all 26 Spirit Folios maid voice lines:
 * trigger node mapping across real {@link FolioTableSession} settlements, AOE anti-overlap
 * global cooldowns, event priority &amp; preemption, {@code folio_turn} low probability &amp;
 * independent cooldown, bilingual key parity, and Ogg Vorbis 32 kHz Mono header/CRC validation.
 */
public class FolioVoiceTest {

    private static final MaidNewVoice[] ALL_26 = new MaidNewVoice[] {
        FOLIO_START, FOLIO_TURN, FOLIO_ATTACK, FOLIO_BLOCK, FOLIO_HEAL, FOLIO_CRAFT,
        FOLIO_TNT, FOLIO_STORM, FOLIO_CONTROL, FOLIO_MILK, FOLIO_DIMENSION, FOLIO_EQUIP, FOLIO_TOTEM,
        FOLIO_SKILL_CREEPER, FOLIO_SKILL_SKELETON, FOLIO_SKILL_ENDERMAN, FOLIO_SKILL_GOLEM,
        FOLIO_SKILL_VILLAGER, FOLIO_SKILL_WITCH, FOLIO_SKILL_ZOMBIE, FOLIO_SKILL_WARDEN,
        FOLIO_HIT, FOLIO_LOW_HP, FOLIO_KO, FOLIO_WIN, FOLIO_LOSE
    };

    private static Path resolveResource(String rel) {
        Path direct = Paths.get("src/main/resources", rel);
        if (Files.exists(direct)) {
            return direct;
        }
        return Paths.get("common/src/main/resources", rel);
    }

    private static JsonObject readJson(String rel) throws Exception {
        String text = new String(Files.readAllBytes(resolveResource(rel)), StandardCharsets.UTF_8);
        return JsonParser.parseString(text).getAsJsonObject();
    }

    /** Builds a deterministic session where seat {@code first} receives {@code firstHand}, rest get fillers. */
    private static FolioTableSession fixture(MatchConfig.Progression progression, int hp,
                                             MatchConfig.Trait[] traits,
                                             FolioId[][] seatHands, Card.Ore[][] seatOres) {
        Random rng = new Random(0L);
        int first = GameMode.PAIRS.first(rng);
        List<Integer> positions = new ArrayList<Integer>(32);
        for (int i = 0; i < 32; i++) positions.add(i);
        Collections.shuffle(positions, rng);
        Card[] deck = new Card[32];
        for (int i = 0; i < 32; i++) {
            FolioId kind = Card.CHEST;
            Card.Ore ore = Card.Ore.values()[i % 4];
            if (i < 16) {
                int seat = i / 4;
                int slot = i % 4;
                if (seatHands != null && seat < seatHands.length && seatHands[seat] != null && slot < seatHands[seat].length && seatHands[seat][slot] != null) {
                    kind = seatHands[seat][slot];
                }
                if (seatOres != null && seat < seatOres.length && seatOres[seat] != null && slot < seatOres[seat].length && seatOres[seat][slot] != null) {
                    ore = seatOres[seat][slot];
                }
            }
            deck[positions.get(31 - i)] = new Card(i, kind, ore);
        }
        MatchConfig cfg = new MatchConfig(Arrays.asList(deck), hp, progression, traits);
        FolioTableSession session = new FolioTableSession();
        session.startWithConfig(0L, cfg, 100L, true);
        assertEquals(first, session.actorSeat());
        return session;
    }

    private static Action findAction(FolioTableSession session, int seat, Action.Kind kind, FolioId cardKind) {
        PlayerPrivateView v = session.match().view(seat);
        for (Action a : v.legal()) {
            if (a.kind != kind) continue;
            if (cardKind == null) return a;
            for (Card c : v.hand) {
                if (c.instance == a.card && c.is(cardKind)) return a;
            }
        }
        return null;
    }

    private static Action findActionTarget(FolioTableSession session, int seat, Action.Kind kind, FolioId cardKind, int target) {
        PlayerPrivateView v = session.match().view(seat);
        for (Action a : v.legal()) {
            if (a.kind != kind || a.target != target) continue;
            if (cardKind == null) return a;
            for (Card c : v.hand) {
                if (c.instance == a.card && c.is(cardKind)) return a;
            }
        }
        return null;
    }

    private static boolean hasCandidate(FolioTableSession.StepOutcome out, MaidNewVoice voice) {
        for (FolioVoiceArbiter.Candidate c : out.voiceCandidates) {
            if (c.voice == voice) return true;
        }
        return false;
    }

    private static boolean hasCandidate(FolioTableSession.StepOutcome out, int seat, MaidNewVoice voice) {
        for (FolioVoiceArbiter.Candidate c : out.voiceCandidates) {
            if (c.seat == seat && c.voice == voice) return true;
        }
        return false;
    }

    @Test
    public void all26FolioEventsMapFromRealSessionSettlements() {
        EnumSet<MaidNewVoice> covered = EnumSet.noneOf(MaidNewVoice.class);
        Random deterministicRng = new Random(1L) {
            @Override public double nextDouble() { return 0.05; }
            @Override public int nextInt(int bound) { return 0; }
        };

        // 1. folio_start
        FolioTableSession draftSession = new FolioTableSession();
        draftSession.start(42L, 100L, true);
        FolioVoiceArbiter.Cue startCue = draftSession.selectStartVoice(0b1110, 100L, deterministicRng);
        assertNotNull(startCue);
        assertEquals(FOLIO_START, startCue.voice);
        assertTrue((0b1110 & (1 << startCue.seat)) != 0);
        draftSession.commitVoice(startCue, 100L);
        assertNull(draftSession.selectStartVoice(0b1110, 101L, deterministicRng), "folio_start must fire once per match");
        covered.add(startCue.voice);

        int first = GameMode.PAIRS.first(new Random(0L));
        int foe = (first + 1) % 4;
        int ally = (first + 3) % 4;
        int otherFoe = (first + 2) % 4;

        // 2-11. Basic cards, highlight cards, block, heal, craft, equip, milk, hit, low_hp, turn
        FolioId[][] hands = new FolioId[4][4];
        Card.Ore[][] ores = new Card.Ore[4][4];
        hands[first] = new FolioId[] { Card.ATTACK, Card.SWORD, Card.TNT, Card.STORM };
        ores[first] = new Card.Ore[] { Card.Ore.EMERALD, Card.Ore.EMERALD, Card.Ore.REDSTONE, Card.Ore.LAPIS };
        hands[foe] = new FolioId[] { Card.BLOCK, Card.MILK, Card.WEB, Card.APPLE };
        hands[otherFoe] = new FolioId[] { Card.CHEST, Card.CHEST, Card.CHEST, Card.CHEST };
        hands[ally] = new FolioId[] { Card.HEALING, Card.CHEST, Card.CHEST, Card.CHEST };

        FolioTableSession s1 = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 3,
                new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE },
                hands, ores);
        // folio_equip
        Action equip = findAction(s1, first, Action.Kind.PLAY, Card.SWORD);
        FolioTableSession.StepOutcome eqOut = s1.submitHuman(first, equip, 110L, true, 0);
        assertTrue(hasCandidate(eqOut, first, FOLIO_EQUIP));
        covered.add(FOLIO_EQUIP);

        // folio_attack + folio_block
        Action atk = findActionTarget(s1, first, Action.Kind.PLAY, Card.ATTACK, foe);
        FolioTableSession.StepOutcome atkOut = s1.submitHuman(first, atk, 120L, true, 0);
        assertTrue(hasCandidate(atkOut, first, FOLIO_ATTACK));
        covered.add(FOLIO_ATTACK);
        Action blk = findAction(s1, foe, Action.Kind.PLAY, Card.BLOCK);
        FolioTableSession.StepOutcome blkOut = s1.submitHuman(foe, blk, 130L, true, 0);
        assertTrue(hasCandidate(blkOut, foe, FOLIO_BLOCK));
        covered.add(FOLIO_BLOCK);

        // folio_tnt + folio_milk (counter)
        Action tnt = findAction(s1, first, Action.Kind.PLAY, Card.TNT);
        FolioTableSession.StepOutcome tntOut = s1.submitHuman(first, tnt, 140L, true, 0);
        assertTrue(hasCandidate(tntOut, first, FOLIO_TNT));
        covered.add(FOLIO_TNT);
        Action milk = findAction(s1, foe, Action.Kind.PLAY, Card.MILK);
        FolioTableSession.StepOutcome milkOut = s1.submitHuman(foe, milk, 150L, true, 0);
        assertTrue(hasCandidate(milkOut, foe, FOLIO_MILK));
        covered.add(FOLIO_MILK);

        // folio_storm
        Action storm = findAction(s1, first, Action.Kind.PLAY, Card.STORM);
        FolioTableSession.StepOutcome stormOut = s1.submitHuman(first, storm, 160L, true, 0);
        assertTrue(hasCandidate(stormOut, first, FOLIO_STORM));
        covered.add(FOLIO_STORM);

        // folio_turn (end first seat's turn -> foe enters PLAY on turn 2)
        Action passTurn = findAction(s1, first, Action.Kind.PASS, null);
        FolioTableSession.StepOutcome turnOut = s1.submitHuman(first, passTurn, 170L, true, 0);
        while (s1.match().view(s1.actorSeat()).window == ResolverStack.Window.DISCARD) {
            turnOut = s1.submitHuman(s1.actorSeat(), s1.match().view(s1.actorSeat()).legal().get(0), 175L, true, 0);
        }
        assertTrue(hasCandidate(turnOut, foe, FOLIO_TURN));
        covered.add(FOLIO_TURN);

        // folio_control (WEB)
        Action web = findActionTarget(s1, foe, Action.Kind.PLAY, Card.WEB, first);
        FolioTableSession.StepOutcome webOut = s1.submitHuman(foe, web, 180L, true, 0);
        assertTrue(hasCandidate(webOut, foe, FOLIO_CONTROL));
        covered.add(FOLIO_CONTROL);

        // folio_craft (Emerald pair)
        FolioId[][] craftHands = new FolioId[4][4];
        Card.Ore[][] craftOres = new Card.Ore[4][4];
        craftHands[first] = new FolioId[] { Card.CHEST, Card.CHEST, Card.HARM, Card.HEALING };
        craftOres[first] = new Card.Ore[] { Card.Ore.EMERALD, Card.Ore.EMERALD, Card.Ore.REDSTONE, Card.Ore.LAPIS };
        FolioTableSession sCraft = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 3,
                new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE },
                craftHands, craftOres);
        Action craft = findAction(sCraft, first, Action.Kind.CRAFT, null);
        FolioTableSession.StepOutcome craftOut = sCraft.submitHuman(first, craft, 110L, true, 0);
        assertTrue(hasCandidate(craftOut, first, FOLIO_CRAFT));
        covered.add(FOLIO_CRAFT);

        // folio_hit (3 -> 2 HP) + folio_low_hp (2 -> 1 HP) + folio_heal (1 -> 2 HP)
        FolioId[][] dmgHands = new FolioId[4][4];
        dmgHands[first] = new FolioId[] { Card.HARM, Card.HARM, Card.HEALING, Card.CHEST };
        FolioTableSession sDmg = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 3,
                new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE },
                dmgHands, null);
        Action harm1 = findActionTarget(sDmg, first, Action.Kind.PLAY, Card.HARM, foe);
        FolioTableSession.StepOutcome hitOut = sDmg.submitHuman(first, harm1, 110L, true, 0);
        assertTrue(hasCandidate(hitOut, foe, FOLIO_HIT), "3->2 HP should emit folio_hit");
        covered.add(FOLIO_HIT);
        Action harm2 = findActionTarget(sDmg, first, Action.Kind.PLAY, Card.HARM, foe);
        FolioTableSession.StepOutcome lowOut = sDmg.submitHuman(first, harm2, 120L, true, 0);
        assertTrue(hasCandidate(lowOut, foe, FOLIO_LOW_HP), "2->1 HP should emit folio_low_hp");
        covered.add(FOLIO_LOW_HP);
        Action healAct = findActionTarget(sDmg, first, Action.Kind.PLAY, Card.HEALING, foe);
        FolioTableSession.StepOutcome healOut = sDmg.submitHuman(first, healAct, 130L, true, 0);
        assertTrue(hasCandidate(healOut, first, FOLIO_HEAL));
        covered.add(FOLIO_HEAL);

        // folio_totem
        FolioId[][] totemHands = new FolioId[4][4];
        totemHands[first] = new FolioId[] { Card.HARM, Card.HARM, Card.HARM, Card.HARM };
        totemHands[foe] = new FolioId[] { Card.TOTEM, Card.CHEST, Card.CHEST, Card.CHEST };
        FolioTableSession sTotem = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 1,
                new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE },
                totemHands, null);
        // Pass first -> foe equips Totem -> pass to first -> first Harms foe -> Totem pops!
        sTotem.submitHuman(first, findAction(sTotem, first, Action.Kind.PASS, null), 105L, true, 0);
        while (sTotem.actorSeat() == first && sTotem.match().view(first).window == ResolverStack.Window.DISCARD) {
            List<Action> disc = sTotem.match().view(first).legal();
            sTotem.submitHuman(first, disc.get(disc.size() - 1), 106L, true, 0);
        }
        Action totemEquip = findAction(sTotem, foe, Action.Kind.PLAY, Card.TOTEM);
        assertNotNull(totemEquip, "foe should be able to equip Totem");
        sTotem.submitHuman(foe, totemEquip, 110L, true, 0);
        int guard = 0;
        while (sTotem.actorSeat() != first && guard++ < 40) {
            int aSeat = sTotem.actorSeat();
            Action p = findAction(sTotem, aSeat, Action.Kind.PASS, null);
            if (p == null) p = sTotem.match().view(aSeat).legal().get(0);
            sTotem.submitHuman(aSeat, p, 115L + guard, true, 0);
        }
        Action harmTotemFoe = findActionTarget(sTotem, first, Action.Kind.PLAY, Card.HARM, foe);
        assertNotNull(harmTotemFoe, "first should still hold HARM to pop foe's Totem");
        FolioTableSession.StepOutcome totemOut = sTotem.submitHuman(first, harmTotemFoe, 200L, true, 0);
        assertTrue(hasCandidate(totemOut, foe, FOLIO_TOTEM));
        covered.add(FOLIO_TOTEM);

        // folio_ko + folio_win + folio_lose
        FolioId[][] koHands = new FolioId[4][4];
        koHands[first] = new FolioId[] { Card.HARM, Card.HARM, Card.CHEST, Card.CHEST };
        FolioTableSession sKo = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 1,
                new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE },
                koHands, null);
        FolioTableSession.StepOutcome koOut = sKo.submitHuman(
                first, findActionTarget(sKo, first, Action.Kind.PLAY, Card.HARM, foe), 110L, true, 0);
        assertFalse(koOut.finished);
        assertTrue(hasCandidate(koOut, foe, FOLIO_KO));
        covered.add(FOLIO_KO);
        FolioTableSession.StepOutcome endOut = sKo.submitHuman(
                first, findActionTarget(sKo, first, Action.Kind.PLAY, Card.HARM, otherFoe), 120L, true, 0);
        assertTrue(endOut.finished);
        int winningTeam = FolioVoiceArbiter.teamOfSeat(first);
        int winTeamMask = winningTeam == 0 ? ((1 << 0) | (1 << 3)) : ((1 << 1) | (1 << 2));
        int loseTeamMask = (~winTeamMask) & 0b1111;
        FolioVoiceArbiter.Cue winCue = sKo.selectStepVoice(endOut, winTeamMask, 120L, deterministicRng);
        assertNotNull(winCue);
        assertEquals(FOLIO_WIN, winCue.voice);
        covered.add(FOLIO_WIN);
        sKo.voiceArbiter.reset();
        FolioVoiceArbiter.Cue loseCue = sKo.selectStepVoice(endOut, loseTeamMask, 120L, deterministicRng);
        assertNotNull(loseCue);
        assertEquals(FOLIO_LOSE, loseCue.voice);
        covered.add(FOLIO_LOSE);

        // folio_dimension (progress to round 5 Nether)
        FolioTableSession sDim = fixture(MatchConfig.Progression.STANDARD, 4,
                new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE },
                null, null);
        boolean sawDimension = false;
        for (int step = 0; step < 120 && sDim.active(); step++) {
            int actor = sDim.actorSeat();
            Action a = findAction(sDim, actor, Action.Kind.PASS, null);
            if (a == null) a = sDim.match().view(actor).legal().get(0);
            FolioTableSession.StepOutcome o = sDim.submitHuman(actor, a, 200L + step, true, 0);
            if (hasCandidate(o, FOLIO_DIMENSION)) {
                sawDimension = true;
                break;
            }
        }
        assertTrue(sawDimension, "Advancing to Nether/End must emit folio_dimension");
        covered.add(FOLIO_DIMENSION);

        // 8 Mob Skills (Creeper, Skeleton, Enderman, Golem, Villager, Witch, Zombie, Warden)
        MatchConfig.Trait[] tCreeper = new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE };
        tCreeper[first] = MatchConfig.Trait.CREEPER;
        FolioTableSession sCreeper = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 3, tCreeper, null, null);
        assertTrue(hasCandidate(sCreeper.submitHuman(first, findAction(sCreeper, first, Action.Kind.CHARGE, null), 110L, true, 0),
                first, FOLIO_SKILL_CREEPER));
        covered.add(FOLIO_SKILL_CREEPER);

        MatchConfig.Trait[] tSkel = new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE };
        tSkel[first] = MatchConfig.Trait.SKELETON;
        FolioId[][] skelHands = new FolioId[4][4];
        skelHands[first] = new FolioId[] { Card.ATTACK, Card.CHEST, Card.CHEST, Card.CHEST };
        FolioTableSession sSkel = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 4, tSkel, skelHands, null);
        assertTrue(hasCandidate(sSkel.submitHuman(first, findActionTarget(sSkel, first, Action.Kind.PLAY, Card.ATTACK, otherFoe), 110L, true, 0),
                first, FOLIO_SKILL_SKELETON));
        covered.add(FOLIO_SKILL_SKELETON);

        MatchConfig.Trait[] tEnder = new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE };
        tEnder[first] = MatchConfig.Trait.ENDERMAN;
        FolioTableSession sEnder = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 3, tEnder, null, null);
        assertTrue(hasCandidate(sEnder.submitHuman(first, findActionTarget(sEnder, first, Action.Kind.STEAL, null, foe), 110L, true, 0),
                first, FOLIO_SKILL_ENDERMAN));
        covered.add(FOLIO_SKILL_ENDERMAN);

        MatchConfig.Trait[] tGolem = new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE };
        tGolem[first] = MatchConfig.Trait.GOLEM;
        FolioId[][] golemHands = new FolioId[4][4];
        golemHands[first] = new FolioId[] { Card.ATTACK, Card.CHEST, Card.CHEST, Card.CHEST };
        FolioTableSession sGolem = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 4, tGolem, golemHands, null);
        sGolem.submitHuman(first, findActionTarget(sGolem, first, Action.Kind.PLAY, Card.ATTACK, foe), 110L, true, 0);
        Action punch = findAction(sGolem, first, Action.Kind.PUNCH, null);
        assertNotNull(punch);
        assertTrue(hasCandidate(sGolem.submitHuman(first, punch, 120L, true, 0), first, FOLIO_SKILL_GOLEM));
        covered.add(FOLIO_SKILL_GOLEM);

        MatchConfig.Trait[] tVil = new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE };
        tVil[first] = MatchConfig.Trait.VILLAGER;
        FolioTableSession sVil = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 4, tVil, null, null);
        assertTrue(hasCandidate(sVil.submitHuman(first, findActionTarget(sVil, first, Action.Kind.TRADE, null, foe), 110L, true, 0),
                first, FOLIO_SKILL_VILLAGER));
        covered.add(FOLIO_SKILL_VILLAGER);

        MatchConfig.Trait[] tWitch = new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE };
        tWitch[first] = MatchConfig.Trait.WITCH;
        FolioTableSession sWitch = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 3, tWitch, null, null);
        assertTrue(hasCandidate(sWitch.submitHuman(first, findActionTarget(sWitch, first, Action.Kind.POISON, null, foe), 110L, true, 0),
                first, FOLIO_SKILL_WITCH));
        covered.add(FOLIO_SKILL_WITCH);

        MatchConfig.Trait[] tZombie = new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE };
        tZombie[first] = MatchConfig.Trait.ZOMBIE;
        FolioId[][] zomHands = new FolioId[4][4];
        zomHands[first] = new FolioId[] { Card.ATTACK, Card.CHEST, Card.CHEST, Card.CHEST };
        FolioTableSession sZombie = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 4, tZombie, zomHands, null);
        sZombie.submitHuman(first, findActionTarget(sZombie, first, Action.Kind.PLAY, Card.ATTACK, foe), 110L, true, 0);
        Action horde = findAction(sZombie, first, Action.Kind.HORDE, null);
        assertNotNull(horde);
        assertTrue(hasCandidate(sZombie.submitHuman(first, horde, 120L, true, 0), first, FOLIO_SKILL_ZOMBIE));
        covered.add(FOLIO_SKILL_ZOMBIE);

        MatchConfig.Trait[] tWarden = new MatchConfig.Trait[] { MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE, MatchConfig.Trait.NONE };
        tWarden[foe] = MatchConfig.Trait.WARDEN;
        FolioId[][] wardenHands = new FolioId[4][4];
        wardenHands[first] = new FolioId[] { Card.CHEST, Card.CHEST, Card.CHEST, Card.CHEST };
        FolioTableSession sWarden = fixture(MatchConfig.Progression.OVERWORLD_ONLY, 5, tWarden, wardenHands, null);
        // Play 3 cards on first seat twice to build 2 vibration on first -> Warden uses SONIC!
        for (int round = 0; round < 2; round++) {
            for (int play = 0; play < 3; play++) {
                Action chest = findAction(sWarden, first, Action.Kind.PLAY, Card.CHEST);
                assertNotNull(chest);
                sWarden.submitHuman(first, chest, 110L + round * 40 + play, true, 0);
            }
            // End first's turn so vibration can accrue again on next turn (or hand off to foe).
            sWarden.submitHuman(first, findAction(sWarden, first, Action.Kind.PASS, null), 150L + round * 40, true, 0);
            while (sWarden.actorSeat() == first && sWarden.match().view(first).window == ResolverStack.Window.DISCARD) {
                sWarden.submitHuman(first, sWarden.match().view(first).legal().get(0), 155L + round * 40, true, 0);
            }
            int targetActor = round == 0 ? first : foe;
            int g2 = 0;
            while ((sWarden.actorSeat() != targetActor
                    || sWarden.match().view(targetActor).window != ResolverStack.Window.PLAY) && g2++ < 80) {
                int actor = sWarden.actorSeat();
                Action p = findAction(sWarden, actor, Action.Kind.PASS, null);
                if (p == null) p = sWarden.match().view(actor).legal().get(0);
                sWarden.submitHuman(actor, p, 200L + round * 80 + g2, true, 0);
            }
        }
        Action sonic = findActionTarget(sWarden, foe, Action.Kind.SONIC, null, first);
        assertNotNull(sonic, "Warden should have SONIC available once foe reaches 2 vibration");
        assertTrue(hasCandidate(sWarden.submitHuman(foe, sonic, 300L, true, 0), foe, FOLIO_SKILL_WARDEN));
        covered.add(FOLIO_SKILL_WARDEN);

        assertEquals(26, covered.size(), "All 26 folio_* voice events must map from real FolioTableSession transitions");
        for (MaidNewVoice expected : ALL_26) {
            assertTrue(covered.contains(expected), "Missing coverage for " + expected.id());
        }
    }

    @Test
    public void aoeGlobalCooldownPreventsMultiMaidOverlapAndSilencesVirtualAi() {
        FolioVoiceArbiter arbiter = new FolioVoiceArbiter();
        Random rng = new Random(7L);

        // 1. Virtual AI (not in realMaidMask) NEVER speaks and NEVER consumes cooldown.
        List<FolioVoiceArbiter.Candidate> virtualOnly = Collections.singletonList(
                FolioVoiceArbiter.Candidate.seat(0, FOLIO_HIT));
        assertNull(arbiter.select(virtualOnly, 0b1110, 0b1111, 100L, rng));

        // 2. Simultaneous AOE hits on 3 real maids in a single step -> strictly AT MOST ONE speaks.
        List<FolioVoiceArbiter.Candidate> aoeSimultaneous = Arrays.asList(
                FolioVoiceArbiter.Candidate.seat(1, FOLIO_HIT),
                FolioVoiceArbiter.Candidate.seat(2, FOLIO_HIT),
                FolioVoiceArbiter.Candidate.seat(3, FOLIO_HIT));
        FolioVoiceArbiter.Cue firstHit = arbiter.select(aoeSimultaneous, 0b1110, 0b1111, 100L, rng);
        assertNotNull(firstHit);
        assertEquals(FOLIO_HIT, firstHit.voice);
        arbiter.commit(firstHit, 100L);

        // 3. Staggered AOE hits 20t and 40t later (e.g. TNT resolving seat by seat) are blocked by table global cooldown.
        int otherMaid1 = firstHit.seat == 1 ? 2 : 1;
        int otherMaid2 = firstHit.seat == 3 ? 2 : 3;
        long normalLock = Math.max(FolioVoiceArbiter.TABLE_GLOBAL_COOLDOWN_TICKS, FOLIO_HIT.audioTicks());
        assertNull(arbiter.select(Collections.singletonList(FolioVoiceArbiter.Candidate.seat(otherMaid1, FOLIO_HIT)),
                0b1110, 0b1111, 120L, rng), "AOE hit 20t later must be blocked by table global cooldown");
        assertNull(arbiter.select(Collections.singletonList(FolioVoiceArbiter.Candidate.seat(otherMaid2, FOLIO_HIT)),
                0b1110, 0b1111, 100L + normalLock - 1, rng), "AOE hit before global cooldown expires must be blocked");

        // After global cooldown expires, another maid may speak cleanly.
        FolioVoiceArbiter.Cue laterHit = arbiter.select(
                Collections.singletonList(FolioVoiceArbiter.Candidate.seat(otherMaid1, FOLIO_HIT)),
                0b1110, 0b1111, 100L + normalLock, rng);
        assertNotNull(laterHit);
        assertEquals(otherMaid1, laterHit.seat);

        // Same-tier HIGH events (e.g. two maids hit low HP 20 ticks apart during TNT) respect HIGH_SAME_TIER_COOLDOWN_TICKS.
        arbiter.reset();
        FolioVoiceArbiter.Cue low1 = arbiter.select(
                Collections.singletonList(FolioVoiceArbiter.Candidate.seat(1, FOLIO_LOW_HP)),
                0b1110, 0b1111, 500L, rng);
        assertNotNull(low1);
        arbiter.commit(low1, 500L);
        assertNull(arbiter.select(
                Collections.singletonList(FolioVoiceArbiter.Candidate.seat(2, FOLIO_LOW_HP)),
                0b1110, 0b1111, 500L + FolioVoiceArbiter.HIGH_SAME_TIER_COOLDOWN_TICKS - 1, rng));
        assertNotNull(arbiter.select(
                Collections.singletonList(FolioVoiceArbiter.Candidate.seat(2, FOLIO_LOW_HP)),
                0b1110, 0b1111, 500L + FolioVoiceArbiter.HIGH_SAME_TIER_COOLDOWN_TICKS, rng));
    }

    @Test
    public void priorityPreemptionTurnPolicyPauseShiftAndFrequencyRespected() {
        FolioVoiceArbiter arbiter = new FolioVoiceArbiter();
        Random alwaysTriggerTurn = new Random(0L) {
            @Override public double nextDouble() { return 0.10; }
        };
        Random neverTriggerTurn = new Random(0L) {
            @Override public double nextDouble() { return 0.90; }
        };

        // 1. Highlight events outrank normal attack and turn start within the same step.
        List<FolioVoiceArbiter.Candidate> mixed = Arrays.asList(
                FolioVoiceArbiter.Candidate.seat(1, FOLIO_TURN),
                FolioVoiceArbiter.Candidate.seat(2, FOLIO_ATTACK),
                FolioVoiceArbiter.Candidate.seat(3, FOLIO_TOTEM));
        FolioVoiceArbiter.Cue winner = arbiter.select(mixed, 0b1110, 0b1111, 100L, alwaysTriggerTurn);
        assertNotNull(winner);
        assertEquals(FOLIO_TOTEM, winner.voice);

        // 2. Highlight events (totem / skill / dimension / KO) preempt normal attack after HIGH_PREEMPT_COOLDOWN_TICKS.
        FolioVoiceArbiter.Cue atk = arbiter.select(
                Collections.singletonList(FolioVoiceArbiter.Candidate.seat(1, FOLIO_ATTACK)),
                0b1110, 0b1111, 100L, alwaysTriggerTurn);
        assertNotNull(atk);
        arbiter.commit(atk, 100L);
        assertNull(arbiter.select(
                Collections.singletonList(FolioVoiceArbiter.Candidate.seat(2, FOLIO_SKILL_WARDEN)),
                0b1110, 0b1111, 119L, alwaysTriggerTurn), "Preemption must still respect 20-tick anti-overlap floor");
        FolioVoiceArbiter.Cue skillPreempt = arbiter.select(
                Collections.singletonList(FolioVoiceArbiter.Candidate.seat(2, FOLIO_SKILL_WARDEN)),
                0b1110, 0b1111, 120L, alwaysTriggerTurn);
        assertNotNull(skillPreempt);
        assertEquals(FOLIO_SKILL_WARDEN, skillPreempt.voice);
        arbiter.commit(skillPreempt, 120L);

        // Normal attack cannot preempt a highlight within normal table lock.
        assertNull(arbiter.select(
                Collections.singletonList(FolioVoiceArbiter.Candidate.seat(3, FOLIO_ATTACK)),
                0b1110, 0b1111, 150L, alwaysTriggerTurn));

        // Win/Lose ALWAYS cuts through even 1 tick later.
        FolioVoiceArbiter.Cue winNow = arbiter.select(
                Collections.singletonList(FolioVoiceArbiter.Candidate.matchResult(0, 3)),
                0b1000, 0b1000, 121L, alwaysTriggerTurn);
        assertNotNull(winNow);
        assertEquals(FOLIO_WIN, winNow.voice);

        // 3. folio_turn low probability & independent 360-tick cooldown.
        arbiter.reset();
        assertNull(arbiter.select(Collections.singletonList(FolioVoiceArbiter.Candidate.seat(1, FOLIO_TURN)),
                0b1110, 0b1111, 1000L, neverTriggerTurn), "folio_turn must respect low trigger probability");
        FolioVoiceArbiter.Cue turn1 = arbiter.select(
                Collections.singletonList(FolioVoiceArbiter.Candidate.seat(1, FOLIO_TURN)),
                0b1110, 0b1111, 1000L, alwaysTriggerTurn);
        assertNotNull(turn1);
        arbiter.commit(turn1, 1000L);
        // Even after global/per-maid cooldowns (100t) expire, folio_turn stays blocked until +360t!
        assertNull(arbiter.select(Collections.singletonList(FolioVoiceArbiter.Candidate.seat(2, FOLIO_TURN)),
                0b1110, 0b1111, 1000L + FolioVoiceArbiter.TURN_INDEPENDENT_COOLDOWN_TICKS - 1, alwaysTriggerTurn));
        assertNotNull(arbiter.select(Collections.singletonList(FolioVoiceArbiter.Candidate.seat(2, FOLIO_TURN)),
                0b1110, 0b1111, 1000L + FolioVoiceArbiter.TURN_INDEPENDENT_COOLDOWN_TICKS, alwaysTriggerTurn));

        // 4. shiftPause preserves cooldown across pauses.
        arbiter.shiftPause(500L);
        assertNull(arbiter.select(Collections.singletonList(FolioVoiceArbiter.Candidate.seat(2, FOLIO_TURN)),
                0b1110, 0b1111, 1500L + FolioVoiceArbiter.TURN_INDEPENDENT_COOLDOWN_TICKS - 1, alwaysTriggerTurn));
        assertNotNull(arbiter.select(Collections.singletonList(FolioVoiceArbiter.Candidate.seat(2, FOLIO_TURN)),
                0b1110, 0b1111, 1500L + FolioVoiceArbiter.TURN_INDEPENDENT_COOLDOWN_TICKS, alwaysTriggerTurn));

        // 5. MaidVoiceFrequency config respected for all 26 folio voices.
        for (MaidNewVoice v : ALL_26) {
            assertTrue(v.folio());
            assertTrue(v.audioTicks() > 0);
            assertFalse(MaidVoiceFrequency.shouldDeliver(0, v.priority(), 1000L, v.recipientCooldown(), 0.0),
                    "0% maid voice frequency must mute " + v.id());
            assertTrue(MaidVoiceFrequency.shouldDeliver(100, v.priority(), 1000L, v.recipientCooldown(), 0.99),
                    "100% maid voice frequency must deliver " + v.id());
        }
        assertEquals(0, FOLIO_WIN.recipientCooldown());
        assertEquals(0, FOLIO_LOSE.recipientCooldown());
        assertTrue(MaidVoiceFrequency.effectiveProbability(50, FOLIO_TOTEM.priority())
                > MaidVoiceFrequency.effectiveProbability(50, FOLIO_ATTACK.priority()));
    }

    @Test
    public void bilingualParityAndOggVorbis32kHzMonoIntegrity() throws Exception {
        JsonObject zh = readJson("assets/ballsports/lang/zh_cn.json");
        JsonObject en = readJson("assets/ballsports/lang/en_us.json");
        JsonObject sounds = readJson("assets/ballsports/sounds.json");

        assertEquals(new HashSet<String>(zh.keySet()), new HashSet<String>(en.keySet()),
                "zh_cn.json and en_us.json keys must be 100% identical");

        Set<String> hashes = new HashSet<String>();
        for (MaidNewVoice v : ALL_26) {
            assertTrue(zh.has(v.translationKey()) && !zh.get(v.translationKey()).getAsString().trim().isEmpty(),
                    "Missing/empty zh_cn key for " + v.id());
            assertTrue(en.has(v.translationKey()) && !en.get(v.translationKey()).getAsString().trim().isEmpty(),
                    "Missing/empty en_us key for " + v.id());

            assertTrue(sounds.has(v.soundPath()), "Missing sounds.json entry: " + v.soundPath());
            JsonObject entry = sounds.getAsJsonObject(v.soundPath());
            assertEquals(v.translationKey(), entry.get("subtitle").getAsString());
            JsonArray arr = entry.getAsJsonArray("sounds");
            assertEquals(1, arr.size());
            JsonObject soundObj = arr.get(0).getAsJsonObject();
            assertEquals("ballsports:custom/voice/" + v.id(), soundObj.get("name").getAsString());
            assertTrue(soundObj.has("volume") && soundObj.get("volume").getAsDouble() <= 0.65,
                    "Voice volume must stay <= 0.65 for " + v.id());
            assertFalse(soundObj.get("stream").getAsBoolean());

            Path oggPath = resolveResource(v.oggRelativePath());
            assertTrue(Files.isRegularFile(oggPath), "Missing OGG file: " + oggPath);
            byte[] data = Files.readAllBytes(oggPath);
            assertTrue(data.length > 2048 && data.length <= 49152,
                    "Unexpected voice file size for " + v.id() + ": " + data.length);

            String sha = sha256Hex(data);
            assertTrue(hashes.add(sha), "Duplicate audio hash detected for " + v.id());

            VorbisMeta meta = probeOggVorbis(data, v.id());
            assertEquals(1, meta.channels, "Voice must be strictly Mono (1ch): " + v.id());
            assertEquals(32000, meta.sampleRate, "Voice must be 32 kHz: " + v.id());
            assertTrue(meta.durationSeconds > 1.0 && meta.durationSeconds < 10.0,
                    "Invalid duration for " + v.id() + ": " + meta.durationSeconds);
            double kbps = (data.length * 8.0) / meta.durationSeconds / 1000.0;
            assertTrue(kbps <= 65.0, "Voice bitrate above 65 kbps for " + v.id() + ": " + kbps);
            int expectedTicks = (int) Math.ceil(meta.durationSeconds * 20.0);
            assertTrue(Math.abs(v.audioTicks() - expectedTicks) <= 1,
                    "audioTicks mismatch for " + v.id() + ": enum=" + v.audioTicks() + " actual=" + expectedTicks);
        }
    }

    private static final class VorbisMeta {
        final int channels;
        final int sampleRate;
        final double durationSeconds;

        VorbisMeta(int channels, int sampleRate, double durationSeconds) {
            this.channels = channels;
            this.sampleRate = sampleRate;
            this.durationSeconds = durationSeconds;
        }
    }

    private static final int[] OGG_CRC_TABLE = new int[256];
    static {
        for (int i = 0; i < 256; i++) {
            int crc = i << 24;
            for (int b = 0; b < 8; b++) {
                crc = (crc << 1) ^ ((crc & 0x80000000) != 0 ? 0x04c11db7 : 0);
            }
            OGG_CRC_TABLE[i] = crc;
        }
    }

    private static VorbisMeta probeOggVorbis(byte[] buf, String label) {
        ByteBuffer bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN);
        int page = 0;
        int seq = 0;
        int packets = 0;
        long samples = 0L;
        int channels = 0;
        int sampleRate = 0;
        int serial = 0;
        boolean continued = false;
        boolean eos = false;

        while (page < buf.length) {
            assertFalse(eos, "Trailing bytes after EOS in " + label);
            assertTrue(page + 27 <= buf.length, "Truncated Ogg header in " + label);
            assertEquals('O', (char) buf[page], "Bad Ogg magic in " + label);
            assertEquals('g', (char) buf[page + 1], "Bad Ogg magic in " + label);
            assertEquals('g', (char) buf[page + 2], "Bad Ogg magic in " + label);
            assertEquals('S', (char) buf[page + 3], "Bad Ogg magic in " + label);
            assertEquals(0, buf[page + 4], "Bad Ogg version in " + label);

            int flags = buf[page + 5] & 0xFF;
            int segments = buf[page + 26] & 0xFF;
            int body = page + 27 + segments;
            assertTrue(body <= buf.length, "Truncated segment table in " + label);
            if (page == 0) serial = bb.getInt(page + 14);
            assertEquals(serial, bb.getInt(page + 14), "Mismatched serial in " + label);
            assertEquals(seq++, bb.getInt(page + 18), "Bad page sequence in " + label);
            assertEquals(page == 0, (flags & 2) != 0, "Bad BOS flag in " + label);
            assertEquals(continued, (flags & 1) != 0, "Bad continuation flag in " + label);

            int end = body;
            for (int s = page + 27; s < body; s++) {
                int sz = buf[s] & 0xFF;
                if (!continued && packets < 3) {
                    assertTrue(sz >= 7, "Missing Vorbis header packet in " + label);
                    assertEquals(1 + 2 * packets, buf[end] & 0xFF, "Bad Vorbis packet type in " + label);
                    assertEquals("vorbis", new String(buf, end + 1, 6, StandardCharsets.ISO_8859_1),
                            "Bad Vorbis signature in " + label);
                    if (packets == 0) {
                        assertEquals(30, sz, "Invalid Vorbis ID header size in " + label);
                        assertEquals(0, bb.getInt(end + 7), "Invalid Vorbis version in " + label);
                        assertTrue((buf[end + 29] & 1) != 0, "Invalid Vorbis framing bit in " + label);
                        channels = buf[end + 11] & 0xFF;
                        sampleRate = bb.getInt(end + 12);
                    }
                }
                end += sz;
                continued = (sz == 255);
                if (!continued) packets++;
            }
            assertTrue(end <= buf.length, "Truncated Ogg body in " + label);

            int crc = 0;
            for (int i = page; i < end; i++) {
                int b = (i >= page + 22 && i < page + 26) ? 0 : (buf[i] & 0xFF);
                crc = (crc << 8) ^ OGG_CRC_TABLE[((crc >>> 24) ^ b) & 0xFF];
            }
            assertEquals(bb.getInt(page + 22), crc, "Ogg CRC-32 mismatch in " + label);

            eos = (flags & 4) != 0;
            if (eos) {
                samples = bb.getLong(page + 6);
            }
            page = end;
        }
        assertTrue(eos && !continued && packets >= 4 && samples > 0 && sampleRate > 0,
                "Incomplete Vorbis stream in " + label);
        return new VorbisMeta(channels, sampleRate, samples / (double) sampleRate);
    }

    private static String sha256Hex(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (int i = 0; i < digest.length; i++) {
            sb.append(String.format("%02x", digest[i] & 0xFF));
        }
        return sb.toString();
    }
}
