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
            float hold = 1.0F - progress(t, end, COUNTER);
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
            if (!hit && t >= COUNTER) {
                if (variant == AnimationVariant.MAID_BONK && t < LAUNCH) {
                    // 3-tick knee-buckle stagger before launching forward.
                    float stagger = (float)Math.sin(Math.PI * progress(t, COUNTER, BONK_STAGGER_END));
                    if (t >= COUNTER && t < BONK_STAGGER_END) {
                        p.rightLeg = p.leftLeg = -0.62F * stagger;
                        p.torso = 0.38F * stagger;
                        p.head = 0.52F * stagger;
                        p.left = p.right = -0.75F;
                    } else {
                        float pre = progress(t, BONK_STAGGER_END, LAUNCH);
                        p.roll = 1.36F * pre;
                        p.left = p.right = -0.55F;
                        p.rightLeg = p.leftLeg = -0.28F * (1.0F - pre);
                    }
                } else {
                    p.roll = 1.36F * progress(t, COUNTER, LAUNCH);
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
            float u = progress(t, EMERGE, COUNTER), hold = 1 - progress(t, LAUNCH, LAND);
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
                // WINE_FOX_TAIL_WHIP: coil back 72 deg (hold 3t) -> snap 195 deg+ -> real tail whip-crack!
                p.tailWhipActive = (t >= WHIP_WINDUP && t <= LAUNCH + 12) ? 1.0F : 0.0F;
                p.tailWhipTime = t;
                if (t < WHIP_HOLD) {
                    float c = progress(t, WHIP_WINDUP, WHIP_HOLD);
                    float ce = c * c * (3.0F - 2.0F * c);
                    p.torsoYaw = -1.26F * ce;
                    p.torso = 0.26F * ce;
                    p.rightLeg = -0.24F * ce;
                    p.leftLeg = -0.18F * ce;
                    p.right = -0.85F * ce;
                    p.left = -0.55F * ce;
                    p.roll = 0.42F * ce;
                } else if (t < WHIP_SNAP) {
                    // Taut anticipation pause right before the whip crack.
                    p.torsoYaw = -1.26F;
                    p.torso = 0.28F;
                    p.rightLeg = p.leftLeg = -0.26F;
                    p.right = -0.92F;
                    p.left = -0.58F;
                    p.roll = 0.45F;
                } else if (t < COUNTER) {
                    float s = progress(t, WHIP_SNAP, COUNTER);
                    float snap = 1.0F - (float)Math.pow(1.0F - s, 3.0);
                    p.torsoYaw = -1.26F + 3.40F * snap; // 195 deg explosive torso rotation
                    p.torso = 0.28F - 0.56F * snap;
                    p.roll = 0.45F + 0.85F * snap;
                    p.right = -0.92F - 0.55F * snap;
                    p.left = -0.58F - 0.35F * snap;
                    p.rightLeg = -0.30F * snap;
                } else {
                    float ov = progress(t, COUNTER, COUNTER + 5);
                    float relax = 1.0F - progress(t, COUNTER + 3, LAND);
                    p.torsoYaw = (2.14F + 0.24F * (float)Math.sin(Math.PI * ov)) * relax;
                    p.torso = -0.22F * relax;
                    p.roll = 1.24F * relax;
                    p.right = -1.28F * relax;
                    p.left = -0.82F * relax;
                    p.rightLeg = -0.20F * relax;
                }
                p.tail = 0.0F; // Real tail chain driven by MaidBoneAnimHelper, never fake single-bone tail.
            } else {
                // DODGE_TAUNT flying kick: 3-tick crouch -> dash -> 3-tick snap kick with -55 deg torso lean-back.
                if (t < KICK_CROUCH_END) {
                    float crouch = progress(t, EMERGE, KICK_CROUCH_END);
                    float ce = crouch * crouch * (3.0F - 2.0F * crouch);
                    p.rightLeg = p.leftLeg = -0.68F * ce;
                    p.torso = 0.34F * ce;
                    p.right = p.left = -0.78F * ce;
                } else if (t < KICK_SNAP) {
                    float dash = progress(t, KICK_CROUCH_END, KICK_SNAP);
                    p.rightLeg = -0.68F + 0.18F * dash;
                    p.leftLeg = -0.68F + 0.42F * dash;
                    p.torso = 0.34F - 0.52F * dash;
                    p.right = p.left = -0.78F - 0.42F * dash;
                    p.roll = 0.25F * dash;
                } else if (t < COUNTER) {
                    float s = progress(t, KICK_SNAP, COUNTER);
                    float snap = 1.0F - (float)Math.pow(1.0F - s, 3.0);
                    p.rightLeg = -0.50F - 1.07F * snap; // snaps to -1.57F forward kick
                    p.leftLeg = -0.26F;
                    p.torso = -0.18F - 0.78F * snap;    // -0.96 rad (~-55 deg lean-back)
                    p.roll = 0.25F + 0.47F * snap;
                    p.right = p.left = -1.20F - 0.36F * snap;
                } else {
                    float bounce = (t < COUNTER + 5)
                            ? 0.14F * (float)Math.sin(Math.PI * progress(t, COUNTER, COUNTER + 5)) : 0.0F;
                    p.rightLeg = (-(float)Math.PI * 0.5F + bounce) * hold;
                    p.leftLeg = -0.24F * hold;
                    p.torso = (-0.96F + bounce) * hold;
                    p.roll = (0.72F + 0.51F * progress(t, COUNTER, COUNTER + 4)) * hold;
                    p.right = p.left = -1.10F * hold;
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
