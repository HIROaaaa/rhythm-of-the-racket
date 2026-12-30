package io.github.hiroaaaa.ballsports.folios;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.folios.GameMode.Result.*;
import static io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait;

/** Eight games per block, one appearance per creature per seat. Seven blocks cover every pair. */
class BalanceTest {
    private final Map<String, int[]> outcomes = new TreeMap<>();
    private final Map<String, Integer> counts = new TreeMap<>();
    private final Random seeds = new Random(140001L);

    private void count(String key) { counts.merge(key, 1, Integer::sum); }
    private void outcome(String key, boolean win, boolean draw) {
        int[] sample = outcomes.computeIfAbsent(key, k -> new int[3]);
        sample[0]++;
        if (win) sample[1]++;
        if (draw) sample[2]++;
    }

    private FolioMatch run(long seed, MatchConfig cfg) {
        FolioMatch g = new FolioMatch(seed, cfg);
        for (int n = 0; g.result() == PLAYING; n++) {
            if (n >= 5000) fail("Stalled at " + seed);
            g.playAi(io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty.NORMAL);
        }
        g.check();
        return g;
    }

    private void paired(Trait[] r, Trait[] b, int orientation) {
        for (int j = 0; j < 2; j++) {
            int k = (orientation + j) & 1;
            MatchConfig cfg = MatchConfig.standard(r[j], b[k], b[1-k], r[1-j]);
            long seed = seeds.nextLong();
            try {
                FolioMatch game = run(seed, cfg);
                FolioMatch repeat = run(seed, cfg);
                assertEquals(game.result(), repeat.result());
                assertEquals(game.log().events(), repeat.log().events());
                assertEquals(game.result(), game.log().replay().result());
                collect(game);
            } catch (RuntimeException | AssertionError e) {
                throw new AssertionError("Seed " + seed + " " + cfg.traits, e);
            }
        }
    }

    @Test void thousandGames() {
        // All 28 * 15 ordered matchups, reversing both pairs for 840 games.
        List<Trait[]> duos = new ArrayList<>();
        for (Trait a : Trait.values()) {
            for (Trait b : Trait.values()) {
                if (a != Trait.NONE && a.ordinal() < b.ordinal()) duos.add(new Trait[]{a, b});
            }
        }
        for (Trait[] red : duos) {
            for (Trait[] blue : duos) {
                if (Collections.disjoint(Arrays.asList(red), Arrays.asList(blue))) {
                    paired(red, blue, red[0].ordinal() + blue[1].ordinal());
                }
            }
        }
        // Twenty balanced blocks add 160 games without changing seat frequencies.
        for (int block = 0; block < 20; block++) {
            int pivot = block % 7;
            int shift = 1 + (block / 7) % 3;
            Trait[][] teams = new Trait[4][2];
            for (int i = 0; i < 4; i++) {
                teams[i][0] = Trait.values()[1 + (pivot + i) % 7];
                teams[i][1] = Trait.values()[i == 0 ? 8 : 1 + (pivot + 7 - i) % 7];
            }
            for (int i = 0; i < 4; i++) {
                Trait[] r = teams[i], b = teams[(i + shift) % 4];
                paired(r, b, block / 7);
            }
        }
        for (Trait t : Trait.values()) {
            if (t == Trait.NONE) continue;
            assertEquals(500, outcomes.get(t.name())[0]);
            for (int i = 0; i < 4; i++) assertEquals(125, counts.get("seat" + i + "/" + t).intValue());
        }
        assertEquals(28, outcomes.keySet().stream().filter(k -> k.contains("+")).count());
        assertNull(outcomes.get("adjacentStart"));
        assertNull(outcomes.get("first1"));
        assertNull(outcomes.get("first3"));
        outcomes.forEach((key, x) -> System.out.println("RESULT " + key + " " + Arrays.toString(x)));
        counts.forEach((key, n) -> System.out.println("COUNT " + key + " " + n));
    }

    private void collect(FolioMatch g) {
        List<Trait> seats = g.log().initial.traits;
        boolean draw = g.result() == DRAW;
        int win = draw ? -1 : g.result() == RED ? 0 : 1;
        count(g.result().name());
        counts.merge("turns", g.turns(), Integer::sum);
        if (g.turns() > 40) count("over40");
        for (int i = 0; i < 4; i++) {
            count("seat" + i + "/" + seats.get(i));
            outcome(seats.get(i).name(), GameMode.PAIRS.team(i) == win, draw);
        }
        for (int i = 0; i < 2; i++) {
            Trait a = seats.get(i), b = seats.get(3-i);
            outcome(a.compareTo(b) < 0 ? a + "+" + b : b + "+" + a, win == i, draw);
        }

        boolean early = false, stormCheck = false;
        int[] lastWeb = {-2,-2,-2,-2}, personal = new int[4];
        int revival = -1, death = -1, bomber = -1, target = -1, passiveBomber = -1, passiveTarget = -1;
        Set<String> crafts = new HashSet<>();
        for (MatchLog.Event e : g.log().events()) {
            int seat = e.seat;
            String type = e.type;
            if (e.action != null) {
                count("actions");
                if (e.action.kind == Action.Kind.SUPPLY && e.action.option == 2 && e.action.other == 1) {
                    count("supply/2draw");
                }
            }
            if (type.equals("dimension")) count("dimension" + e.value);
            if (type.equals("phase/PREPARE")) {
                personal[seat]++;
                if (revival >= 0 && seats.get(seat) == Trait.ZOMBIE) count("afterReviveOwnTurns");
                if (e.turn == 1) {
                    boolean won = GameMode.PAIRS.team(seat) == win;
                    outcome("first", won, draw);
                    outcome("first" + seat, won, draw);
                    outcome(GameMode.PAIRS.team((seat + 1) % 4) == GameMode.PAIRS.team(seat)
                            ? "adjacentStart" : "splitStart", won, draw);
                }
            }
            if (type.startsWith("skill/") || type.startsWith("use/") || type.startsWith("craft/")
                    || type.startsWith("damage/") || type.equals("shuffle") || type.equals("counter")
                    || type.equals("armor") || type.equals("totem")) count(type);
            if (type.equals("totem") && seat == bomber) count("totemBomber");
            if (type.equals("damage/SONIC")) counts.merge("sonicDamage", e.value, Integer::sum);
            if (type.startsWith("craft/")) crafts.add(type);
            switch (type) {
                case "vibration":
                    count(type);
                    break;
                case "horde": case "followUp": case "precision": case "teleport":
                case "emergencyHeal": case "emergencyHit": case "guard": case "punch": case "ignite":
                case "exchange": case "hunger": case "passStorm":
                    count(type);
                    break;
                case "supply":
                    count(type);
                    count("supply/" + e.value);
                    break;
                case "judgeModifyWindow":
                    stormCheck = e.value >= 0 && e.value < g.log().initial.deck.size()
                            && g.log().initial.deck.get(e.value).is(Card.STORM);
                    if (stormCheck) count("stormJudge");
                    break;
                case "judgeResolve":
                    if (stormCheck && e.value == 1) count("stormJudgeHit");
                    stormCheck = false;
                    break;
                case "detonate":
                    count(type);
                    bomber = seat;
                    target = e.value;
                    break;
                case "passive":
                    count(type);
                    passiveBomber = seat;
                    passiveTarget = e.value;
                    break;
                case "death":
                    if (e.value == 1) {
                        early = true;
                        count("round1Deaths");
                    }
                    if (seat == target) count("detonationKill");
                    if (seat == passiveTarget) count("passiveKill");
                    if (seats.get(seat) == Trait.ZOMBIE) death = e.turn;
                    break;
                case "rescued":
                    if (seat == bomber) count("savedBomber");
                    if (seat == passiveBomber) count("savedPassive");
                    break;
                case "revive":
                    revival = e.turn;
                    count(type);
                    break;
                case "web":
                    count(type);
                    if (lastWeb[seat] == personal[seat] - 1) count("chainWeb");
                    lastWeb[seat] = personal[seat];
                    break;
                default:
                    if (type.startsWith("result/")) {
                        if (bomber >= 0) {
                            if (g.result() != PLAYING && GameMode.PAIRS.team(bomber) == win) count("bomberWin");
                            bomber = target = -1;
                        }
                        if (passiveBomber >= 0) {
                            if (g.result() != PLAYING && GameMode.PAIRS.team(passiveBomber) == win) {
                                count("passiveBomberWin");
                            }
                            passiveBomber = passiveTarget = -1;
                        }
                    }
            }
        }
        if (revival >= 0) {
            counts.merge("afterRevive", (death < 0 ? g.turns() : death) - revival, Integer::sum);
            if (death < 0) count("survivedRevive");
        }
        if (early) count("firstDeathGames");
        for (String craft : crafts) count("games/" + craft);
    }
}
