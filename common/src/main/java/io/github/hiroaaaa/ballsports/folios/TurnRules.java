package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.*;

final class TurnRules {
    final int anchor;
    int round = 1;
    private final List<Set<FolioId>> personalUses = new ArrayList<>();
    final int[] played = new int[4], vibration = new int[4];
    int used, redstoneExtra;
    boolean crossbow, redstone, horde, followUp, swift;
    boolean skill, supply, craft, enchanted, bonus, pierce, pearl, punch, skipPlay, skipDraw;
    boolean xpEnchanted, sharpBonus, nightBonus;
    final boolean[] emergency = new boolean[4];
    final int[] pendingRedstone = new int[4];
    final boolean[] pendingPierce = new boolean[4];

    TurnRules(int first) {
        anchor = first;
        for (int i = 0; i < 4; i++) personalUses.add(new HashSet<>());
    }

    void begin(int seat) {
        personalUses.get(seat).clear();
        Arrays.fill(played, 0);
        if (pendingRedstone[seat] > 0) {
            redstone = true;
            redstoneExtra += pendingRedstone[seat] - 1;
            pendingRedstone[seat] = 0;
        }
        if (pendingPierce[seat]) {
            pierce = true;
            pendingPierce[seat] = false;
        }
    }

    boolean available(int seat, FolioId skill) {
        return !personalUses.get(seat).contains(skill);
    }

    boolean tryPersonalSkill(int seat, FolioId skill) {
        return personalUses.get(seat).add(skill);
    }

    int cap() { return 1 + (crossbow ? 2 : 0) + (redstone ? 1 : 0) + redstoneExtra + (horde ? 1 : 0) + (swift ? 1 : 0); }

    void onPlay(int actor, boolean sensed) {
        if (++played[actor] == 3 && sensed) vibration[actor] = Math.min(3, vibration[actor] + 1);
    }

    void finish() {
        Arrays.fill(played, 0);
        used = 0;
        redstoneExtra = 0;
        crossbow = redstone = horde = followUp = swift = false;
        skill = supply = craft = enchanted = bonus = pierce = pearl = punch = skipPlay = skipDraw = false;
        xpEnchanted = sharpBonus = nightBonus = false;
        Arrays.fill(emergency, false);
    }

    // Only regular transitions advance the round. Crossing a dead anchor counts once.
    int next(int current, boolean[] alive) {
        if (!alive[0] && !alive[1] && !alive[2] && !alive[3]) throw new IllegalStateException("Empty ring");
        int next = current;
        do {
            next = (next + 1) % alive.length;
            if (next == anchor) round++;
        } while (!alive[next]);
        return next;
    }

    static int distance(boolean[] alive, int from, int to, int offense, int defense, boolean pearl) {
        if (!alive[from] || !alive[to] || from == to) throw new IllegalArgumentException();
        int clockwise = 0, total = 0;
        for (int step = 1; step <= alive.length; step++) {
            int seat = (from + step) % alive.length;
            if (alive[seat]) total++;
            if (seat == to) clockwise = total;
        }
        int base = Math.min(clockwise, total - clockwise);
        return pearl ? 1 : Math.max(1, base + offense + defense);
    }
}
