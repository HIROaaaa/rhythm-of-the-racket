package io.github.hiroaaaa.ballsports.moleroulette.core;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;

/** Local angles in ModelPart radians, relative to the rig rest pose. */
public final class MolePose {
    public float right, left, yaw, roll, rightLeg, leftLeg, torso, torsoYaw, sway, head, tail, hop;
    /** Real multi-segment tail controls: straighten rest curvature, pitch tail root, wave wag, taut tremble. */
    public float tailFlatten, tailRootPitch, tailWag, tailTension;
    /** Real multi-segment whip-crack controls (WINE_FOX_TAIL_WHIP only; fake {@code tail} stays 0). */
    public float tailWhipActive, tailWhipTime;

    public static float arm(float value) { return Math.max(-2.94F,Math.min(0,value)); }
    public static float leg(float value) { return Math.max(-1.58F,Math.min(0,value)); }

    public static float axis(float rest, float delta, boolean geo, boolean z) {
        return rest + (geo && !z ? -delta : delta);
    }

    public static MolePose sample(AnimationVariant variant, boolean hit, boolean victim, boolean finale,
                                  MoleFlight flight, float t) {
        return sample(variant, hit, victim, finale, flight, t, false);
    }

    public static MolePose sample(AnimationVariant variant, boolean hit, boolean victim, boolean finale,
                                  MoleFlight flight, float t, boolean heavy) {
        MolePose p = new MolePose();
        boolean fox = variant.isWineFoxSpecial(), pull = hit && fox;
        boolean landed = victim && flight != null && t >= flight.impact;
        p.head = MoleRouletteGeometry.headPitch(victim != hit,pull,landed,t);
        float wave = (float)Math.sin(t*.42);
        if (finale) {
            if (victim) {
                p.holdHead(wave);
                p.rightLeg = p.leftLeg = -1.43F;
                p.head = .55F;
            } else {
                // Straight-legged joyful hop with wide outward V-cheer arms so face is never occluded.
                float jump = Math.max(0.0F, wave);
                p.hop = 0.12F * jump;
                p.rightLeg = -0.04F - 0.04F * jump;
                p.leftLeg = -0.04F - 0.03F * jump;
                p.right = -2.36F + 0.12F * wave;
                p.left = -2.36F - 0.12F * wave;
                p.roll = -0.72F;
                p.sway = 0.06F * wave;
                p.head = -0.14F;
                p.torso = 0.0F;
                p.torsoYaw = 0.0F;
            }
        } else if (landed) {
            float bounce = (float)flight.impactBounce(t);
            p.roll = (flight.wall() ? 2.12F : 1.9F)+.19F*(float)Math.sin(Math.PI*progress(t,flight.impact,flight.impact+5)) + .16F * bounce;
            if (pull) {
                p.tailFlatten = 0.0F;
                p.tailRootPitch = 0.0F;
                p.tailTension = 0.0F;
            }
        } else if (pull) {
            if (!victim) {
                // Attacker: step in & grab -> two lean-back tugs -> pull to center -> windmill spin -> fling recoil.
                if (t < GRAB) {
                    float g = progress(t, 0, GRAB);
                    p.right = p.left = -0.92F * g;
                    p.torso = 0.34F * g;
                    p.yaw = -0.18F * g;
                    p.head = 0.48F * g;
                } else if (t < POP) {
                    float pullAmt = tug(t);
                    p.torso = 0.46F - 0.84F * pullAmt;
                    p.right = p.left = -0.96F - 0.38F * pullAmt;
                    p.yaw = -0.22F;
                    p.roll = 0.08F;
                    p.head = 0.38F - 0.48F * pullAmt;
                    p.leftLeg = -0.22F * pullAmt;
                } else if (t < FLING) {
                    float spin = progress(t, POP, SPIN);
                    p.torso = -0.18F - 0.06F * spin;
                    p.right = p.left = -1.36F - 0.04F * spin;
                    p.yaw = -0.16F;
                    p.roll = 0.07F;
                    p.head = -0.10F;
                    p.rightLeg = -0.18F * spin;
                    p.leftLeg = -0.12F * spin;
                } else {
                    float rec = progress(t, FLING, FLING + 18);
                    float relax = 1.0F - progress(t, FLING + 12, PULL_END - 8);
                    p.torso = (-0.22F + 0.34F * (float)Math.sin(Math.PI * Math.min(1.0F, rec * 1.4F))) * relax;
                    p.right = p.left = (-1.92F * (1.0F - rec) - 0.42F * rec) * relax;
                    p.yaw = -0.12F * (1.0F - rec);
                    p.roll = 0.28F * (1.0F - rec);
                    p.head = -0.18F * relax;
                    p.rightLeg = -0.18F * (1.0F - rec);
                }
            } else {
                // Fox victim: real tail sticks out & wags -> taut tugs -> straight horizontal windmill -> flung limp.
                if (t < GRAB) {
                    p.tailFlatten = 1.0F;
                    p.tailRootPitch = 0.0F;
                    p.tailWag = 0.48F;
                    p.tailTension = 0.0F;
                } else if (t < POP) {
                    p.tailFlatten = 1.0F;
                    p.tailRootPitch = 0.0F;
                    p.tailWag = 0.0F;
                    p.tailTension = 1.0F;
                    float panic = tug(t);
                    p.right = (-0.45F - 0.45F * panic);
                    p.left = (-0.45F + 0.30F * panic);
                    p.rightLeg = -0.25F * panic;
                    p.leftLeg = -0.15F * panic;
                } else if (t < FLING) {
                    float toSpin = progress(t, POP, SPIN);
                    float kick = 0.45F + 0.55F * toSpin;
                    p.tailFlatten = 1.0F;
                    p.tailRootPitch = -0.61F * toSpin;
                    p.tailTension = 0.85F;
                    p.rightLeg = (-0.68F + 0.51F * wave) * kick;
                    p.leftLeg = (-0.68F - 0.51F * wave) * kick;
                    p.right = (-1.36F + 0.86F * wave) * kick;
                    p.left = (-1.36F - 0.86F * wave) * kick;
                    p.head = -0.28F * toSpin;
                } else {
                    float relax = 1.0F - progress(t, FLING, FLING + 12);
                    p.tailFlatten = relax;
                    p.tailRootPitch = -0.61F * relax;
                    p.tailTension = 0.0F;
                    p.rightLeg = -0.58F + 0.42F * wave;
                    p.leftLeg = -0.58F - 0.42F * wave;
                    p.right = -1.25F + 0.72F * wave;
                    p.left = -1.25F - 0.72F * wave;
                    p.roll = 0.85F * progress(t, FLING, FLING + 8);
                }
            }
        } else if (victim != hit) {
            int end = hitstopEnd(heavy);
            int beat = hit ? IMPACT : counterBeat(variant);
            int launchAt = launchTick(variant);
            float hold = 1.0F - progress(t, end, hit ? COUNTER : beat);
            float down = MoleRouletteGeometry.hammerReach(t, heavy);
            float raise = progress(t, 0, HIT_HOLD);
            float windArm = heavy ? -2.92F : -2.85F;
            float snapOvershoot = 0.0F;
            if (t >= IMPACT && t <= end) {
                float hitU = progress(t, IMPACT, end);
                snapOvershoot = (heavy ? 0.16F : 0.09F) * (float)Math.sin(Math.PI * hitU);
            }
            p.left = p.right = (windArm * raise + 2.02F * down) * hold;
            float windTorso = heavy ? -0.34F : -0.20F;
            float slamTorso = heavy ? 0.68F : 0.54F;
            p.torso = (windTorso * raise * (1.0F - down) + (slamTorso + snapOvershoot) * down) * hold;
            p.yaw = -0.38F * hold;
            // Knee flex absorbs the slam recoil instead of drifting stiffly.
            float brace = (heavy ? -0.34F : -0.22F) * down * hold;
            p.leftLeg = Math.min(brace, -0.26F * (float)Math.sin(Math.PI * progress(t, 4, HIT_HOLD)));
            p.rightLeg = brace * 0.85F;
            if (!hit && t >= beat) {
                if (variant == AnimationVariant.MAID_BONK && t < launchAt) {
                    // 3-tick knee-buckle stagger before launching forward.
                    float stagger = (float)Math.sin(Math.PI * progress(t, beat, BONK_STAGGER_END));
                    if (t >= beat && t < BONK_STAGGER_END) {
                        p.rightLeg = p.leftLeg = -0.62F * stagger;
                        p.torso = 0.38F * stagger;
                        p.head = 0.52F * stagger;
                        p.left = p.right = -0.75F;
                    } else {
                        float pre = progress(t, BONK_STAGGER_END, launchAt);
                        p.roll = 1.36F * pre;
                        p.left = p.right = -0.55F;
                        p.rightLeg = p.leftLeg = -0.28F * (1.0F - pre);
                    }
                } else if (variant == AnimationVariant.DODGE_TAUNT && t < launchAt) {
                    // Chest-kick hitstop fold: victim snaps torso backward right under the planted foot!
                    float u = progress(t, beat, launchAt);
                    float fold = Math.min(1.0F, u * 3.0F);
                    p.torso = -0.64F * fold;
                    p.head = -0.38F * fold;
                    p.left = p.right = -1.45F * fold;
                    p.roll = 0.82F * fold;
                    p.rightLeg = p.leftLeg = -0.28F * fold;
                } else if (fox && t < launchAt) {
                    // Tail-whip hitstop freeze: victim twists sideways against the tail pressed on torso.
                    float u = progress(t, beat, launchAt);
                    float twist = Math.min(1.0F, u * 3.0F);
                    p.torsoYaw = 0.72F * twist;
                    p.sway = 0.24F * twist;
                    p.torso = -0.26F * twist;
                    p.left = p.right = -1.30F * twist;
                    p.roll = 0.76F * twist;
                    p.rightLeg = p.leftLeg = -0.22F * twist;
                } else {
                    p.roll = 1.36F * progress(t, beat, launchAt);
                    p.left = p.right = -0.55F;
                }
            }
        } else if (hit && variant != AnimationVariant.DOLL_SWAP) {
            if (t >= hitstopEnd(heavy)) {
                p.holdHead(wave);
                float shock = 1 - progress(t, hitstopEnd(heavy) + 6, hitstopEnd(heavy) + 15);
                p.right = p.left = p.right - .5F * shock;
                p.yaw *= 1 - shock;
                p.roll -= .5F * shock;
            } else if (t >= IMPACT) {
                // Crisp impact squash/recoil inside the hitstop freeze.
                float squash = heavy ? 1.0F : 0.72F;
                p.right = p.left = -2.65F - 0.18F * squash;
                p.head = 0.38F * squash;
                p.torso = 0.28F * squash;
                p.rightLeg = p.leftLeg = -0.24F * squash;
                p.roll = -0.35F;
            } else {
                p.head = -.25F;
            }
        } else if (!hit) {
            int launchAt = launchTick(variant);
            int landAt = landTick(variant);
            float hold = 1 - progress(t, launchAt, landAt);
            if (variant == AnimationVariant.MAID_BONK) {
                // Low-center sprint -> 3-tick overhead leap freeze -> 3-tick vertical smash -> follow-through.
                float run = 1.0F - progress(t, EMERGE, BONK_HOLD);
                float raise = progress(t, IMPACT, BONK_HOLD);
                float slam = progress(t, BONK_SNAP, COUNTER);
                float snapDown = slam * slam * slam;
                float overshoot = (t >= COUNTER && t < COUNTER + 5)
                        ? 0.14F * (float)Math.sin(Math.PI * progress(t, COUNTER, COUNTER + 5)) : 0.0F;
                p.right = p.left = (-2.88F * raise + 2.24F * snapDown) * hold;
                p.rightLeg = (-0.48F * Math.max(0.0F, wave) * run - 0.24F * snapDown) * hold;
                p.leftLeg = (-0.48F * Math.max(0.0F, -wave) * run - 0.20F * snapDown) * hold;
                float windTorso = -0.22F * raise * (1.0F - snapDown);
                p.torso = (0.42F * run + windTorso + (0.56F + overshoot) * snapDown) * hold;
                p.head = -0.18F * raise * hold;
            } else if (fox) {
                // WINE_FOX_TAIL_WHIP 3-stage showcase:
                // 1) [WHIP_WINDUP..WHIP_HOLD] (13t): coiled stance, real tail straightened & raised to outer side.
                // 2) [WHIP_SNAP..WHIP_CONTACT] (9t): readable >180 deg torso rotation + delayed tail-chain sweep.
                // 3) [WHIP_CONTACT..WHIP_LAUNCH] (8t): hitstop freeze with tail pressed against attacker's torso.
                p.tailWhipActive = (t >= WHIP_EMERGE && t <= WHIP_LAUNCH + 16) ? 1.0F : 0.0F;
                p.tailWhipTime = t;
                p.tailFlatten = (t >= WHIP_EMERGE && t <= WHIP_LAUNCH + 16) ? 1.0F : 0.0F;
                if (t < WHIP_WINDUP) {
                    float e = progress(t, WHIP_EMERGE, WHIP_WINDUP);
                    float ee = e * e * (3.0F - 2.0F * e);
                    p.torsoYaw = -1.28F * ee;
                    p.torso = 0.24F * ee;
                    p.rightLeg = -0.22F * ee;
                    p.leftLeg = -0.16F * ee;
                    p.right = -0.82F * ee;
                    p.left = -0.52F * ee;
                    p.roll = 0.44F * ee;
                } else if (t < WHIP_HOLD) {
                    float sway = (float)Math.sin((t - WHIP_WINDUP) * 0.50) * 0.08F;
                    p.torsoYaw = -1.28F + sway;
                    p.torso = 0.26F;
                    p.rightLeg = -0.26F;
                    p.leftLeg = -0.20F;
                    p.right = -0.90F;
                    p.left = -0.56F;
                    p.roll = 0.48F;
                } else if (t < WHIP_CONTACT) {
                    float curve = tailWhipSweepProgress(t);
                    p.torsoYaw = -1.28F + 3.24F * curve; // ~186 deg readable horizontal whip rotation
                    p.torso = 0.26F - 0.48F * curve;
                    p.roll = 0.48F + 0.78F * curve;
                    p.right = -0.90F - 0.48F * curve;
                    p.left = -0.56F - 0.30F * curve;
                    p.rightLeg = -0.28F * curve;
                } else if (t < WHIP_LAUNCH) {
                    // Hitstop hold: full tail silhouette pressed against attacker side.
                    p.torsoYaw = 1.96F;
                    p.torso = -0.22F;
                    p.roll = 1.24F;
                    p.right = -1.36F;
                    p.left = -0.84F;
                    p.rightLeg = -0.28F;
                    p.leftLeg = -0.12F;
                } else {
                    float relax = 1.0F - progress(t, WHIP_LAUNCH, WHIP_LAND);
                    p.torsoYaw = 1.96F * relax;
                    p.torso = -0.22F * relax;
                    p.roll = 1.24F * relax;
                    p.right = -1.36F * relax;
                    p.left = -0.84F * relax;
                    p.rightLeg = -0.24F * relax;
                    p.leftLeg = -0.10F * relax;
                }
                p.tail = 0.0F; // Real tail chain driven by MaidBoneAnimHelper, never fake single-bone tail.
            } else {
                // DODGE_TAUNT Rider Kick:
                // 1) [EMERGE..KICK_CROUCH_END] (7t): crouch & spring high into midair.
                // 2) [KICK_SNAP..KICK_CONTACT] (10t): clear flying kick dash (-62 deg full-body lean-back,
                //    rightLeg straight forward -1.55 rad, leftLeg tucked -0.20 rad -> 77 deg scissor gap).
                // 3) [KICK_CONTACT..KICK_LAUNCH] (8t): foot planted flush on attacker's chest (hitstop).
                // 4) [KICK_LAUNCH..KICK_LAND]: stylish rebound settling upright on central podium.
                if (t < KICK_CROUCH_END) {
                    float crouch = progress(t, EMERGE, KICK_CROUCH_END);
                    float ce = crouch * crouch * (3.0F - 2.0F * crouch);
                    p.rightLeg = p.leftLeg = -0.68F * ce;
                    p.torso = 0.34F * ce * (1.0F - crouch * 0.65F);
                    p.right = p.left = -0.78F * ce;
                    p.roll = 0.25F * ce;
                } else if (t < KICK_CONTACT) {
                    float u = progress(t, KICK_SNAP, KICK_CONTACT);
                    float snap = Math.min(1.0F, u * 1.45F);
                    float se = 1.0F - (float)Math.pow(1.0F - snap, 2.4);
                    p.rightLeg = -0.68F + (-1.55F - (-0.68F)) * se; // snaps straight forward to -1.55 rad
                    p.leftLeg = -0.68F + (-0.20F - (-0.68F)) * se;  // opens back/down to -0.20 rad (77 deg split!)
                    p.torso = 0.12F + (-1.08F - 0.12F) * se;        // -1.08 rad (-61.9 deg Rider Kick lean-back)
                    p.roll = 0.25F + 0.80F * se;                    // wide flared balance arms
                    p.right = p.left = -0.78F + (-0.28F - (-0.78F)) * se;
                    p.head = -0.10F;
                } else if (t < KICK_LAUNCH) {
                    // Hitstop hold: crystal-clear silhouette with straight kicking leg pinned to attacker chest.
                    p.rightLeg = -1.55F;
                    p.leftLeg = -0.20F;
                    p.torso = -1.08F;
                    p.roll = 1.08F;
                    p.right = p.left = -0.26F;
                    p.head = -0.10F;
                } else {
                    float back = progress(t, KICK_LAUNCH, KICK_LAND);
                    float relax = 1.0F - back * back;
                    p.rightLeg = -1.55F * relax;
                    p.leftLeg = -0.20F * relax;
                    p.torso = -1.08F * relax;
                    p.roll = 1.08F * relax;
                    p.right = p.left = -0.26F * relax;
                    p.head = -0.10F * relax;
                }
            }
        }
        p.right = arm(p.right);
        p.left = arm(p.left);
        p.rightLeg = leg(p.rightLeg);
        p.leftLeg = leg(p.leftLeg);
        return p;
    }

    private void holdHead(float wave) {
        right = left = -2.32F;
        yaw = -.38F;
        roll = .23F;
        head = .28F;
        sway = .09F*wave;
    }
}
