package io.github.hiroaaaa.ballsports.moleroulette.core;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;

/** Local angles in ModelPart radians, relative to the rig rest pose. */
public final class MolePose {
    public float proud, happy, shoulderBack, foreRoll, pain, earDrop, browTilt;
    public float headYaw, peek, tailTime;
    public float right, left, yaw, roll, rightLeg, leftLeg, torso, torsoYaw, sway, head, tail, hop;
    public boolean hitCelebrating;
    /** Real multi-segment tail controls: straighten rest curvature, pitch tail root, wave wag, taut tremble. */
    public float tailFlatten, tailRootPitch, tailWag, tailTension;
    /** Real multi-segment whip-crack controls (WINE_FOX_TAIL_WHIP only; fake {@code tail} stays 0). */
    public float tailWhipActive, tailWhipTime, elbow;
    /** Real multi-segment tail-slam controls (WINE_FOX_TAIL_SLAM attacker only). */
    public float tailSlamActive, tailSlamTime, tailSlamScale;

    /** MC 1.21.1 HumanoidModel hip anchor in model pixels (+Y points downward toward feet). */
    public static final float HUMANOID_HIP_X = 0.0F;
    public static final float HUMANOID_HIP_Y = 12.0F;
    public static final float HUMANOID_HIP_Z = 0.0F;

    /**
     * Computes a rotated upper-body part's pivot (x, y, z) welded around the fixed hip anchor (0, 12, 0)
     * matching Minecraft {@code ModelPart.rotate} ZYX Euler order: R = R_z(roll) * R_y(yaw) * R_x(pitch).
     */
    public static float[] hipLockedPivot(float restX, float restY, float restZ,
                                         float bodyPitch, float bodyYaw, float bodyRoll) {
        double dx = restX - HUMANOID_HIP_X;
        double dy = restY - HUMANOID_HIP_Y;
        double dz = restZ - HUMANOID_HIP_Z;
        // R_x(bodyPitch)
        double cx = Math.cos(bodyPitch), sx = Math.sin(bodyPitch);
        double x1 = dx;
        double y1 = dy * cx - dz * sx;
        double z1 = dy * sx + dz * cx;
        // R_y(bodyYaw)
        double cy = Math.cos(bodyYaw), sy = Math.sin(bodyYaw);
        double x2 = x1 * cy + z1 * sy;
        double y2 = y1;
        double z2 = -x1 * sy + z1 * cy;
        // R_z(bodyRoll)
        double cz = Math.cos(bodyRoll), sz = Math.sin(bodyRoll);
        double x3 = x2 * cz - y2 * sz;
        double y3 = x2 * sz + y2 * cz;
        double z3 = z2;
        return new float[]{
                (float) (HUMANOID_HIP_X + x3),
                (float) (HUMANOID_HIP_Y + y3),
                (float) (HUMANOID_HIP_Z + z3)
        };
    }

    /** Transforms a local offset on a rotated upper-body part into HumanoidModel rest space. */
    public static float[] applyPartPoint(float[] pivot, float localX, float localY, float localZ,
                                         float bodyPitch, float bodyYaw, float bodyRoll) {
        double cx = Math.cos(bodyPitch), sx = Math.sin(bodyPitch);
        double x1 = localX;
        double y1 = localY * cx - localZ * sx;
        double z1 = localY * sx + localZ * cx;
        double cy = Math.cos(bodyYaw), sy = Math.sin(bodyYaw);
        double x2 = x1 * cy + z1 * sy;
        double y2 = y1;
        double z2 = -x1 * sy + z1 * cy;
        double cz = Math.cos(bodyRoll), sz = Math.sin(bodyRoll);
        double x3 = x2 * cz - y2 * sz;
        double y3 = x2 * sz + y2 * cz;
        double z3 = z2;
        return new float[]{
                (float) (pivot[0] + x3),
                (float) (pivot[1] + y3),
                (float) (pivot[2] + z3)
        };
    }

    public static boolean isHitCelebrating(AnimationVariant variant, boolean hit, boolean victim,
                                           boolean finale, boolean terminal, boolean heavy, float t) {
        if (finale || terminal || !hit || victim
                || (variant != AnimationVariant.STANDARD && variant != AnimationVariant.WINE_FOX_TAIL_SLAM)) {
            return false;
        }
        return t >= hitCelebrateStart(heavy) && t <= HIT_CELEBRATE_END;
    }

    public float peekYaw(int depth) {
        return (tailWag*.53F*(float)Math.sin(tailTime*.43F-depth*.55F)
                + tailTension*.026F*(float)Math.sin(tailTime*2.1F-depth*.4F)) * (depth == 0 ? 1 : .18F);
    }

    public static float arm(float value) { return arm(value, false); }
    public static float arm(float value, boolean overheadCheer) {
        return Math.max(overheadCheer ? -3.20F : -2.94F, Math.min(0, value));
    }
    public static float leg(float value) { return Math.max(-1.58F,Math.min(0,value)); }

    public static float axis(float rest, float delta, boolean geo, boolean z) {
        return rest + (geo && !z ? -delta : delta);
    }

    public static MolePose sample(AnimationVariant variant, boolean hit, boolean victim, boolean finale,
                                  MoleFlight flight, float t) {
        return sample(variant, hit, victim, finale, flight, t, false, false);
    }

    public static MolePose sample(AnimationVariant variant, boolean hit, boolean victim, boolean finale,
                                  MoleFlight flight, float t, boolean heavy) {
        return sample(variant, hit, victim, finale, flight, t, heavy, false);
    }

    public static MolePose sample(AnimationVariant variant, boolean hit, boolean victim, boolean finale,
                                  MoleFlight flight, float t, boolean heavy, boolean terminal) {
        return sample(variant, hit, victim, finale, flight, t, heavy, terminal, false);
    }

    public static MolePose sample(AnimationVariant variant, boolean hit, boolean victim, boolean finale,
                                  MoleFlight flight, float t, boolean heavy, boolean terminal,
                                  boolean attackerTailSlam) {
        MolePose p = new MolePose();
        boolean pull = hit && variant.isTailPull();
        boolean whip = !hit && variant.isTailWhip();
        boolean slamAttacker = !finale && (victim != hit) && (attackerTailSlam || variant.isTailSlam());
        boolean fox = pull || whip;
        boolean landed = victim && flight != null && t >= flight.impact;
        p.head = MoleRouletteGeometry.headPitch(victim != hit,pull,landed,t);
        float wave = (float)Math.sin(t*.42);
        if (finale) {
            if (victim) {
                p.holdHead(wave);
                p.rightLeg = p.leftLeg = -1.43F;
                p.head = .61F + .04F*(float)Math.sin(t*1.7);
            } else {
                // Straight-legged joyful hop with pure vertical, slightly splayed V-cheer arms (zero forward lean).
                float jump = Math.max(0.0F, wave);
                p.hop = 0.12F * jump;
                p.rightLeg = -0.04F - 0.04F * jump;
                p.leftLeg = -0.04F - 0.03F * jump;
                p.right = -3.13F + 0.04F * wave;
                p.left = -3.13F - 0.04F * wave;
                p.yaw = 0.0F;
                p.roll = -0.29F - 0.025F * (float)Math.cos(t * 0.42);
                p.elbow = 0.0F;
                p.foreRoll = 0.0F;
                p.shoulderBack = 0.0F;
                p.sway = 0.06F * wave;
                p.head = -0.10F;
                p.torso = 0.0F;
                p.torsoYaw = 0.0F;
            }
        } else if (landed) {
            float bounce = (float)flight.impactBounce(t);
            p.roll = (flight.wall() ? 2.12F : 1.9F)+.19F*(float)Math.sin(Math.PI*progress(t,flight.impact,flight.impact+5)) + .16F * bounce;
            if (flight.wall()) {
                p.head = 0;
                p.roll += .30F * flight.slideProgress(t);
                p.leftLeg = p.rightLeg = -.09F * flight.slideProgress(t);
            }
            if (pull && flight.wall()) {
                float slide = flight.slideProgress(t);
                float shake = (1-slide)*.045F*(float)Math.sin(2.4*(t-flight.impact));
                p.head = -(float)Math.toRadians(flight.wallPitch(t));
                p.roll = .24F + 1.55F * slide + shake;
                p.right = -.15F + shake;
                p.left = -.15F - shake;
                p.rightLeg = -.055F*(1-slide) + shake;
                p.leftLeg = -.055F*(1-slide) - shake;
                p.tailFlatten = 1;
                p.tailRootPitch = -.61F + .08F*slide + shake;
            }
        } else if (pull) {
            if (!victim) {
                // Attacker: step in & grab -> braced lean-back tugs -> upright anti-centrifugal spin -> fling recoil.
                if (t < GRAB) {
                    float g = progress(t, 0, GRAB);
                    p.right = p.left = -0.92F * g;
                    p.torso = -0.14F * g;
                    p.yaw = -0.18F * g;
                    p.head = 0.24F * g;
                } else if (t < POP) {
                    float pullAmt = tug(t);
                    p.torso = -0.14F - 0.12F * pullAmt;
                    p.right = p.left = -0.96F - 0.38F * pullAmt;
                    p.yaw = -0.22F;
                    p.roll = 0.08F;
                    p.head = 0.16F - 0.26F * pullAmt;
                    p.leftLeg = -0.22F * pullAmt;
                } else if (t < FLING) {
                    float spin = progress(t, POP, SPIN);
                    p.torso = -0.10F - 0.12F * spin;
                    p.right = p.left = -1.36F - 0.04F * spin;
                    p.yaw = -0.16F;
                    p.roll = 0.07F;
                    p.head = -0.10F;
                    p.rightLeg = -0.18F * spin;
                    p.leftLeg = -0.12F * spin;
                } else {
                    float rec = progress(t, FLING, FLING + 18);
                    float relax = 1.0F - progress(t, FLING + 12, PULL_END - 8);
                    p.torso = (-0.22F + 0.18F * (float)Math.sin(Math.PI * Math.min(1.0F, rec * 1.4F))) * relax;
                    p.right = p.left = (-1.92F * (1.0F - rec) - 0.42F * rec) * relax;
                    p.yaw = -0.12F * (1.0F - rec);
                    p.roll = 0.28F * (1.0F - rec);
                    p.head = -0.18F * relax;
                    p.rightLeg = -0.18F * (1.0F - rec);
                }
            } else {
                // Fox victim: real tail sticks out & wags -> taut tugs -> straight horizontal windmill -> flung limp.
                if (t <= FLING) {
                    float u = progress(t, POP, SPIN);
                    u *= u*(3-2*u);
                    float sArg = spinStrugglePhase(t);
                    float flail = (float)Math.sin(sArg);
                    float kick = (float)Math.sin(sArg * 0.58F + 1.2F);
                    p.peek = 1-u;
                    p.tailTime = t;
                    p.tailFlatten = 1;
                    p.tailRootPitch = -.61F*u;
                    p.tailWag = .48F*(1-progress(t,GRAB-2,GRAB));
                    p.tailTension = progress(t,GRAB-2,GRAB)*(1-.15F*u);
                    p.rightLeg = -1.53F*p.peek + (-.65F + .57F*kick)*u;
                    p.leftLeg = -1.53F*p.peek + (-.65F - .57F*kick)*u;
                    p.right = -.52F*p.peek + (-1.70F + 1.12F*flail)*u;
                    p.left = -.52F*p.peek + (-1.70F - 1.12F*flail)*u;
                    p.roll = (.32F + .08F*flail*flail)*u;
                    p.elbow = (-.19F + .12F*(float)Math.cos(sArg))*u;
                    p.headYaw = .32F*(float)Math.sin(sArg * 0.62F)*u;
                    p.head = (-.34F + .07F*kick)*u;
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
                    if (flight != null && flight.wall()) {
                        float approach = progress(t, FLING, flight.impact);
                        p.tailFlatten = 1.0F;
                        p.tailRootPitch = -0.61F;
                        p.head = -.34F - approach*((float)Math.toRadians(flight.wallPitch(t))-.34F);
                        float release = (float)Math.sin(spinStrugglePhase(FLING));
                        p.right = (-1.70F + 1.12F*release)*(1-approach) - .15F*approach;
                        p.left = (-1.70F - 1.12F*release)*(1-approach) - .15F*approach;
                        p.rightLeg += (-.055F-p.rightLeg)*approach;
                        p.leftLeg += (-.055F-p.leftLeg)*approach;
                        p.roll = .32F-.08F*approach;
                    }
                }
            }
        } else if (victim != hit) {
            if (slamAttacker && t < SLAM_RELEASE_HEAVY + 16) {
                p.tailSlamActive = 1.0F;
                p.tailSlamTime = t;
                float swell = t < SLAM_RISE_END ? progress(t, 0, SLAM_RISE_END)
                        : (t < SLAM_RELEASE_HEAVY ? 1.0F : 1.0F - progress(t, SLAM_RELEASE_HEAVY, SLAM_RELEASE_HEAVY + 16));
                p.tailSlamScale = 1.0F + (heavy ? 0.48F : 0.38F) * swell;
                p.tailFlatten = 1.0F;
                p.tail = 0.0F;
                if (t < SLAM_RISE_END) {
                    float u = progress(t, 0, SLAM_RISE_END);
                    float e = u * u * (3.0F - 2.0F * u);
                    p.torso = -(heavy ? 0.72F : 0.62F) * e;
                    p.head = -0.34F * e;
                    p.right = p.left = -2.25F * e;
                    p.roll = 0.38F * e;
                    p.rightLeg = -0.45F * e;
                    p.leftLeg = -0.22F * e;
                } else if (t < SLAM_APEX_END) {
                    p.torso = heavy ? -0.74F : -0.64F;
                    p.head = -0.36F;
                    p.right = p.left = -2.35F;
                    p.roll = 0.44F;
                    p.rightLeg = -0.48F;
                    p.leftLeg = -0.24F;
                } else if (t < IMPACT) {
                    float u = tailSlamSweepProgress(t);
                    p.torso = (heavy ? -0.74F : -0.64F) + (heavy ? 1.56F : 1.42F) * u;
                    p.head = -0.36F + 0.74F * u;
                    p.right = p.left = -2.35F + 1.55F * u;
                    p.roll = 0.44F + 0.24F * u;
                    p.rightLeg = -0.48F + 0.14F * u;
                    p.leftLeg = -0.24F - 0.12F * u;
                } else if (t < slamHitstopEnd(heavy)) {
                    p.torso = heavy ? 0.84F : 0.78F;
                    p.head = 0.40F;
                    p.right = p.left = -0.80F;
                    p.roll = 0.68F;
                    p.rightLeg = -0.36F;
                    p.leftLeg = -0.34F;
                } else {
                    float rec = 1.0F - progress(t, slamHitstopEnd(heavy), SLAM_RELEASE_HEAVY + 16);
                    p.torso = (heavy ? 0.84F : 0.78F) * rec;
                    p.head = 0.40F * rec;
                    p.right = p.left = -0.80F * rec;
                    p.roll = 0.68F * rec;
                    p.rightLeg = -0.36F * rec;
                    p.leftLeg = -0.34F * rec;
                }
            } else {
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
            }
            int beat = hit ? IMPACT : counterBeat(variant);
            int launchAt = launchTick(variant);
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
                p.proud = pride(t);
                float beat = (float)Math.sin((t-WHIP_PROUD)*.63);
                float stance = progress(t, WHIP_COIL, WHIP_WINDUP) * hold;
                p.head = p.head * (1-p.proud) - (.295F+.042F*beat)*p.proud;
                p.headYaw = .10F*wave*p.proud;
                p.sway = .045F*beat*p.proud;
                p.shoulderBack = .22F*p.proud;
                p.foreRoll = -1.21F*p.proud;
                float snap = tailWhipSweepProgress(t);
                p.torsoYaw = (float)Math.toRadians(whipBodyYaw(t));
                p.torso = (.18F - .27F * snap) * stance - (.225F+.033F*beat)*p.proud;
                p.rightLeg = -.26F * stance;
                p.leftLeg = -.18F * stance;
                p.right = (-.38F + .24F * snap) * stance;
                p.left = (-.29F + .48F * snap) * stance;
                p.roll = (.12F + .86F * snap) * stance + .79F*p.proud;
                p.elbow = (-.85F + .51F * snap) * stance - .53F*p.proud;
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
        if (isHitCelebrating(variant, hit, victim, finale, terminal, heavy, t)) {
            int celStart = hitCelebrateStart(heavy);
            float cIn = progress(t, celStart, celStart + 4);
            float cOut = 1.0F - progress(t, HIT_CELEBRATE_END - 5, HIT_CELEBRATE_END);
            float c = cIn * cOut;
            float phase = (t - celStart) * 0.42F;
            float beatWave = (float)Math.sin(phase);
            float hopWave = Math.max(0.0F, beatWave);
            float swayWave = (float)Math.sin(phase * 0.5F);
            p.hitCelebrating = c > 0.01F;
            p.happy = c;
            p.hop = 0.12F * hopWave * c;
            // Pure vertical overhead V-cheer (-3.17..-3.09 rad) with zero forearm bend and gentle outward splay (0.265..0.315 rad).
            float cheerRight = -3.13F + 0.04F * beatWave;
            float cheerLeft = -3.13F - 0.04F * beatWave;
            float cheerRoll = -0.29F - 0.025F * (float)Math.cos(phase);
            p.right = p.right * (1.0F - c) + cheerRight * c;
            p.left = p.left * (1.0F - c) + cheerLeft * c;
            p.yaw = p.yaw * (1.0F - c);
            p.roll = p.roll * (1.0F - c) + cheerRoll * c;
            p.elbow = p.elbow * (1.0F - c);
            p.foreRoll = p.foreRoll * (1.0F - c);
            p.shoulderBack = p.shoulderBack * (1.0F - c);
            p.rightLeg = p.rightLeg * (1.0F - c) + (-0.04F - 0.04F * hopWave) * c;
            p.leftLeg = p.leftLeg * (1.0F - c) + (-0.04F - 0.03F * hopWave) * c;
            p.torso = p.torso * (1.0F - c);
            p.torsoYaw = 0.0F;
            p.sway = 0.06F * swayWave * c;
            p.head = p.head * (1.0F - c) + (-0.10F - 0.03F * hopWave) * c;
            p.headYaw = 0.08F * swayWave * c;
            // Happy Wine Fox ears (perky & gently quivering) and big wagging real tail chain.
            p.tailWag = 0.72F * c;
            p.tailTime = t;
            p.earDrop = (-0.28F - 0.08F * Math.abs((float)Math.sin(t * 0.72F))) * c;
        }
        if (hurting(variant, hit, victim, finale, t)) {
            p.pain = finale ? .82F : 1;
            p.earDrop = p.pain * (1.02F + .05F*wave);
            p.browTilt = .32F*p.pain;
        } else if (!p.hitCelebrating) {
            p.earDrop = -.20F * (finale ? 1 : p.proud);
        }
        boolean overheadCheer = (finale && !victim) || p.hitCelebrating;
        p.right = arm(p.right, overheadCheer);
        p.left = arm(p.left, overheadCheer);
        p.rightLeg = leg(p.rightLeg);
        p.leftLeg = leg(p.leftLeg);
        return p;
    }

    public static boolean hurting(AnimationVariant variant, boolean hit, boolean victim, boolean finale, float tick) {
        if (!victim) return false;
        if (finale) return true;
        if (!hit) return tick >= counterBeat(variant);
        return variant != AnimationVariant.DOLL_SWAP && tick >= (variant.isTailPull() ? GRAB : IMPACT);
    }

    private void holdHead(float wave) {
        right = left = -2.32F;
        yaw = -.38F;
        roll = .23F;
        head = .49F + .045F*wave;
        sway = .09F*wave;
    }
}
