package io.github.hiroaaaa.ballsports.moleroulette.client;

import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleFlight;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine.EventKind;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;

/** One instance per machine and phase. Rendering never initiates playback. */
public final class MoleRouletteSfx {
    public static final class Cue {
        public final int tick;
        public final String sound;
        public final float volume, pitch;

        Cue(int tick, String sound, float volume, float pitch) {
            this.tick = tick;
            this.sound = sound;
            this.volume = Math.min(.65F,volume);
            this.pitch = pitch;
        }
    }

    private final List<Cue> cues = new ArrayList<>();
    private long fired;

    public List<Cue> getCues() {
        return java.util.Collections.unmodifiableList(cues);
    }

    private void add(int tick, String id, float volume, float pitch) {
        if (cues.size() >= Long.SIZE) throw new IllegalStateException("Too many cues");
        cues.add(new Cue(tick,id,volume,pitch));
    }

    public boolean advance(int tick, Consumer<Cue> output) {
        boolean done = true;
        for (int i=0;i<cues.size();i++) {
            long bit = 1L<<i;
            if ((fired & bit) != 0) continue;
            Cue cue = cues.get(i);
            if (tick < cue.tick) {
                done = false;
                continue;
            }
            fired |= bit;
            // A late spectator must not hear a backlog of hits.
            if (tick-cue.tick <= 5) output.accept(cue);
        }
        return done;
    }

    private void stars(int start) {
        for (int i=0;i<4;i++) add(start+7*i,"block.note_block.chime",.19F-i*.025F,i%2==0 ? 1.55F : 1.22F);
    }

    public MoleRouletteSfx(boolean hit, AnimationVariant variant, boolean heavy, boolean helmet,
                           boolean finale, MoleFlight flight) {
        this(hit, variant, heavy, helmet, finale, flight, variant != null && variant.isTailSlam());
    }

    public MoleRouletteSfx(boolean hit, AnimationVariant variant, boolean heavy, boolean helmet,
                           boolean finale, MoleFlight flight, boolean attackerTailSlam) {
        if (finale) {
            for (int i=0;i<3;i++) {
                add(3+i*4,"block.note_block.chime",.32F,1+i*.25F);
                add(4+i*4,"block.note_block.harp",.23F,.75F+i*.18F);
                add(20+i*5,"block.note_block.flute",.21F,1.19F-i*.23F);
            }
            return;
        }
        boolean pull = hit && variant.isTailPull();
        boolean whip = !hit && variant.isTailWhip();
        int beat = hit ? (pull ? POP : IMPACT) : counterBeat(variant);
        if (helmet) {
            add(beat,"item.shield.block",.44F,1.24F);
            add(beat+1,"block.anvil.land",.17F,1.86F);
        }
        if (pull) {
            add(GRAB,"entity.leash_knot.place",.37F,.9F);
            add(TUG_ONE,"entity.slime.squish_small",.36F,.85F);
            add(TUG_TWO,"entity.leash_knot.place",.28F,1.3F);
            add(TUG_TWO+1,"entity.slime.squish_small",.32F,1.25F);
            add(POP,"block.bubble_column.bubble_pop",.6F,1.56F);
            add(POP+1,"entity.fishing_bobber.retrieve",.31F,1.48F);
            // Accelerating wind-whistle every half-turn across the 6.25-turn (2250 deg) windmill spin.
            int spinSpan = FLING - SPIN;
            int totalSweeps = 12;
            int prevTick = SPIN;
            for (int k = 1; k <= totalSweeps; k++) {
                float u = spinCurveInverse(k / 12.5F);
                int tick = SPIN + (int)Math.round(spinSpan * u);
                if (tick <= prevTick && prevTick < FLING - 1) {
                    tick = prevTick + 1;
                }
                prevTick = tick;
                float vol = Math.min(0.46F, 0.22F + k * 0.02F);
                float pitch = Math.min(1.90F, 0.88F + k * 0.085F);
                add(tick, "entity.player.attack.sweep", vol, pitch);
            }
            // Crisp release whoosh as the fox is flung tangentially out of the cabinet.
            add(FLING,"entity.firework_rocket.launch",.24F,1.65F);
            add(FLING+1,"entity.player.attack.knockback",.42F,1.05F);
            addFlightSfx(flight);
            return;
        }
        if (attackerTailSlam) {
            add(2, "entity.player.attack.sweep", .26F, .78F);
            add(SLAM_RISE_END, "entity.player.attack.sweep", .36F, 1.38F);
            add(SLAM_APEX_END + 1, "entity.player.attack.sweep", .48F, 1.72F);
        } else {
            add(WINDUP+2,"entity.player.attack.sweep",.34F,1.45F);
        }
        if (hit) {
            if (variant == AnimationVariant.DOLL_SWAP) {
                add(IMPACT,"block.wood.break",.49F,1.34F);
                add(IMPACT+2,"block.grass.break",.32F,1.2F);
                return;
            }
            if (attackerTailSlam) {
                add(IMPACT,"block.anvil.land", heavy ? .58F : .46F, heavy ? .52F : .66F);
                add(IMPACT,"block.note_block.basedrum",.60F, heavy ? .48F : .58F);
                add(IMPACT+1,"entity.player.attack.strong", heavy ? .52F : .42F, .72F);
                add(IMPACT+2,"entity.generic.explode", heavy ? .18F : .12F, .65F);
            } else if (heavy) {
                add(IMPACT,"block.anvil.place",.52F,.56F);
                add(IMPACT,"block.note_block.basedrum",.55F,.55F);
                add(IMPACT+1,"entity.player.attack.strong",.44F,.78F);
                add(IMPACT+3,"entity.zombie.break_wooden_door",.22F,.62F);
            } else {
                add(IMPACT,"block.bamboo_wood.hit",.53F,1.19F);
                add(IMPACT+1,"block.note_block.bass",.43F,.84F);
                add(IMPACT+2,"entity.player.attack.crit",.29F,1.24F);
            }
            stars(RELEASE+4);
            return;
        }
        if (attackerTailSlam) {
            add(IMPACT,"block.note_block.basedrum",.48F,.62F);
            add(IMPACT,"block.wooden_trapdoor.close",.46F,.82F);
        } else {
            add(IMPACT,"block.wooden_trapdoor.close",.48F,.92F);
        }
        add(IMPACT+2,"block.note_block.flute",.26F,1.07F);
        add(IMPACT+6,"block.note_block.flute",.25F,.68F);
        if (variant == AnimationVariant.MAID_BONK) {
            add(EMERGE,"block.wood.step",.33F,1.48F);
            add(EMERGE+4,"block.wood.step",.29F,1.72F);
            add(COUNTER,"block.wood.hit",.57F,.87F);
            add(COUNTER+1,"block.note_block.basedrum",.46F,.78F);
            add(COUNTER+2,"entity.player.attack.crit",.29F,1.2F);
        } else if (whip) {
            add(WHIP_PROUD,"entity.fox.ambient",.46F,1.36F);
            add(WHIP_PROUD+2,"block.amethyst_block.chime",.36F,1.68F);
            add(WHIP_WINDUP,"entity.player.attack.sweep",.20F,1.15F);
            add(WHIP_SNAP+1,"entity.player.attack.sweep",.34F,1.48F);
            add(WHIP_CONTACT-2,"entity.player.attack.sweep",.44F,1.82F);
            add(WHIP_CONTACT-1,"block.amethyst_block.chime",.36F,1.42F);
            add(WHIP_CONTACT,"entity.player.attack.knockback",.56F,.86F);
            add(WHIP_CONTACT+1,"entity.generic.explode",.12F,.70F);
        } else {
            add(EMERGE,"entity.firework_rocket.launch",.18F,1.68F);
            add(KICK_SNAP+2,"entity.player.attack.sweep",.30F,1.52F);
            add(KICK_CONTACT,"entity.player.attack.knockback",.56F,.84F);
            add(KICK_CONTACT+1,"entity.generic.explode",.12F,.68F);
        }
        addFlightSfx(flight);
    }

    private void addFlightSfx(MoleFlight flight) {
        if (flight == null) return;
        int at = flight.impact;
        if (flight.wall()) {
            int hold = flight.splatHold();
            add(at,"entity.player.big_fall",.48F,.78F);
            add(at+1,"block.stone.break",.36F,.91F);
            add(at+hold,"block.sand.step",.38F,.55F);
            add(at+hold+9,"block.sand.step",.29F,.51F);
        } else {
            add(at,"block.mud.fall",.57F,.88F);
            add(at+1,"entity.player.small_fall",.42F,1.12F);
            add(at+2,"entity.slime.squish_small",.32F,1.24F);
            stars(at+6);
        }
    }

    public MoleRouletteSfx(EventKind kind) {
        switch (kind) {
            case ITEM_MAGNIFY:
                add(0,"block.amethyst_cluster.hit",.45F,1.47F);
                break;
            case ITEM_DECOY_BELL:
                add(0,"block.bell.use",.23F,1.67F);
                add(2,"block.note_block.bell",.31F,1.49F);
                break;
            case ITEM_BOARD:
                add(0,"block.wood.place",.4F,.94F);
                add(3,"block.wood.place",.36F,1.21F);
                break;
            case ITEM_CARROT:
                add(0,"entity.generic.eat",.4F,1.23F);
                add(4,"entity.experience_orb.pickup",.27F,1.35F);
                break;
            case ITEM_MALLET:
                add(0,"block.anvil.place",.3F,1.25F);
                add(2,"entity.player.attack.strong",.18F,.92F);
                break;
            case ITEM_HELMET:
                add(0,"item.armor.equip_iron",.45F,1.15F);
                add(2,"item.shield.block",.18F,1.38F);
                break;
            case ITEM_SUBSTITUTE:
                add(0,"block.wool.place",.34F,1.35F);
                add(2,"block.note_block.harp",.18F,1.45F);
                break;
            case ITEM_STEAL:
                add(0,"entity.player.attack.sweep",.38F,1.55F);
                add(3,"entity.item.pickup",.42F,1.32F);
                break;
            case ITEM_DRUM:
                add(0,"block.note_block.basedrum",.62F,.52F);
                add(2,"block.glass.break",.44F,1.20F);
                break;
            case ITEM_THORN_USE:
                add(0,"item.armor.equip_chain",.42F,.88F);
                add(2,"enchant.thorns.hit",.24F,1.35F);
                break;
            case ITEM_DICE:
                add(0,"block.wood.hit",.32F,1.55F);
                add(2,"block.wood.hit",.28F,1.82F);
                add(5,"block.note_block.chime",.30F,1.38F);
                break;
            default:
                break;
        }
    }
}
