package io.github.hiroaaaa.ballsports.moleroulette.core;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;

/** Local angles in ModelPart radians, relative to the rig rest pose. */
public final class MolePose {
    public float right, left, yaw, roll, rightLeg, leftLeg, torso, sway, head, tail, hop;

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
        } else if (victim != hit) {
            float hold = 1-progress(t,RELEASE,COUNTER);
            float down = MoleRouletteGeometry.hammerReach(t);
            p.left = p.right = (-2.85F*progress(t,0,WINDUP)+1.98F*down)*hold;
            p.torso = .52F*down;
            p.yaw = -.38F*hold;
            p.leftLeg = -.26F*(float)Math.sin(Math.PI*progress(t,4,WINDUP));
            if (pull) {
                float grab = progress(t,GRAB-5,GRAB), lift = progress(t,POP,HANG), release = 1-progress(t,DROP,FOX_SINK);
                p.torso = (.55F-.96F*tug(t)-.66F*lift)*grab*release;
                p.left = p.right = (p.right*(1-grab)-grab*(.68F+.85F*tug(t)+1.79F*lift))*release;
                p.yaw = -.49F*release;
                p.head = (.55F-.96F*lift)*release;
            } else if (!hit && t >= COUNTER) {
                p.roll = 1.36F*progress(t,COUNTER,LAUNCH);
                p.left = p.right = -.55F;
            }
        } else if (hit && variant != AnimationVariant.DOLL_SWAP) {
            if (pull && t < FOX_SINK) {
                float kick = progress(t,POP,HANG);
                p.rightLeg = (-.68F+.51F*wave)*kick;
                p.leftLeg = (-.68F-.51F*wave)*kick;
                p.right = (-1.36F+.86F*wave)*kick;
                p.left = (-1.36F-.86F*wave)*kick;
                p.tail = .09F*wave;
            } else if (t >= RELEASE) {
                p.holdHead(wave);
                float shock = pull ? 0 : 1-progress(t,RELEASE+6,RELEASE+15);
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
