package io.github.hiroaaaa.ballsports.moleroulette.core;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;

/** Local angles in ModelPart radians, relative to the rig rest pose. */
public final class MolePose {
    public float right, left, yaw, roll, rightLeg, leftLeg, torso, sway, head, tail, hop;
    /** Real multi-segment tail controls: straighten rest curvature, pitch tail root, wave wag, taut tremble. */
    public float tailFlatten, tailRootPitch, tailWag, tailTension;

    public static float arm(float value) { return Math.max(-2.94F,Math.min(0,value)); }
    public static float leg(float value) { return Math.max(-1.58F,Math.min(0,value)); }

    public static float axis(float rest, float delta, boolean geo, boolean z) {
        return rest + (geo && !z ? -delta : delta);
    }

    public static MolePose sample(AnimationVariant variant, boolean hit, boolean victim, boolean finale,
                                  MoleFlight flight, float t) {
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
                float jump = Math.max(0,wave);
                p.hop = .15F*jump;
                p.rightLeg = -.08F-.24F*jump;
                p.leftLeg = -.08F-.18F*jump;
                p.right = -2.52F+.24F*wave;
                p.left = -2.5F-.24F*wave;
                p.roll = -.34F;
                p.sway = .1F*wave;
                p.head = -.22F;
            }
        } else if (landed) {
            p.roll = (flight.wall() ? 2.12F : 1.9F)+.19F*(float)Math.sin(Math.PI*progress(t,flight.impact,flight.impact+5));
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
            float hold = 1-progress(t,RELEASE,COUNTER);
            float down = MoleRouletteGeometry.hammerReach(t);
            p.left = p.right = (-2.85F*progress(t,0,WINDUP)+1.98F*down)*hold;
            p.torso = .52F*down;
            p.yaw = -.38F*hold;
            p.leftLeg = -.26F*(float)Math.sin(Math.PI*progress(t,4,WINDUP));
            if (!hit && t >= COUNTER) {
                p.roll = 1.36F*progress(t,COUNTER,LAUNCH);
                p.left = p.right = -.55F;
            }
        } else if (hit && variant != AnimationVariant.DOLL_SWAP) {
            if (t >= RELEASE) {
                p.holdHead(wave);
                float shock = 1-progress(t,RELEASE+6,RELEASE+15);
                p.right = p.left = p.right-.5F*shock;
                p.yaw *= 1-shock;
                p.roll -= .5F*shock;
            } else p.head = -.25F;
        } else if (!hit) {
            float u = progress(t,EMERGE,COUNTER), hold = 1-progress(t,LAUNCH,LAND);
            if (variant == AnimationVariant.MAID_BONK) {
                p.right = p.left = (-2.8F*progress(t,IMPACT,EMERGE)+1.6F*progress(t,COUNTER-5,COUNTER))*hold;
                p.rightLeg = -.4F*Math.max(0,wave)*(1-u);
                p.leftLeg = -.4F*Math.max(0,-wave)*(1-u);
                p.torso = .3F*u*hold;
            } else {
                p.roll = 1.23F*u*hold;
                if (fox) p.tail = 1.3F*(progress(t,COUNTER-7,COUNTER)-1+progress(t,LAUNCH,LAUNCH+7))*hold;
                else {
                    p.rightLeg = -(float)Math.PI*.5F*u*hold;
                    p.leftLeg = -.24F*u*hold;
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
