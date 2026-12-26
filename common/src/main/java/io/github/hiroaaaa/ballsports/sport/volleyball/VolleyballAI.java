package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.match.*;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballAiDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import net.minecraft.entity.*;
import net.minecraft.entity.player.PlayerEntity;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyPracticeRules;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import java.util.UUID;

final class VolleyballAI {
    private VolleyballAI() {}

    static void play(ServerWorld world, ScoreboardBlockEntity b, VolleyCourt c, LivingEntity m,
                     MaidPingPongDifficulty level, VolleyballEntity ball) {
        play(world,b,c,m,level,ball,null,null,0);
    }

    static void play(ServerWorld world, ScoreboardBlockEntity b, VolleyCourt c, LivingEntity m,
                     MaidPingPongDifficulty level, VolleyballEntity ball, Entity teammate, PlayerEntity opponent, int practiceSide) {
        boolean practice = b == null;
        UUID id = m.getUuid();
        int side = practice ? practiceSide : b.assignedSideSign(id);
        if (side*c.u(m.getPos())<0) {
            move(m,c,c.at(side*2,0,0),.2);
            return;
        }
        boolean serving = practice ? ball != null && ball.ownedBy(id) : id.equals(b.getCurrentServerUuid());
        VolleyballAiDifficulty ai = new VolleyballAiDifficulty(level);
        boolean active = practice || b.getPhase() == ScoreboardBlockEntity.PHASE_PLAYING;
        double end = c.rule.length*.5, edge = c.rule.width*.5-1;
        double lane = practice ? (teammate == null ? 0 : (m.getId()<teammate.getId() ? -1 : 1)*edge*.55)
                : b.isDoublesMode() ? (b.isSlotOne(id) ? -1 : 1)*edge*.55 : 0;
        Vec3d home = c.at(side*(serving && ball == null ? end+.65 : end*.55),0,lane);
        if (ball == null || !active) {
            face(m,c.center);
            move(m,c,home,ai.speed);
            if (!practice && active && serving && m.squaredDistanceTo(home)<1 && world.getTime()>=b.volley.pauseUntil) {
                net.minecraft.item.ItemStack stock = VolleySession.maids.serveBall(m,
                        stack -> MatchBallHelper.matchesSession(stack,b.getPos(),b.getMatchSession()));
                if (!stock.isEmpty()) VolleyballEntity.toss(m,stock);
            }
            return;
        }
        face(m,ball.getPos());
        int elapsed = ball.age-ball.lastHit;
        if (ball.shot()==Shot.TOSS) {
            if (!serving) move(m,c,home,ai.speed);
            if (serving && level.id>=3 && ball.age==10) jump(m);
            if (serving && ball.age>=14+ai.reaction/2) {
                double serveDepth = level.id == 0 ? 0.62
                        : (level.id == 1 ? 0.70
                        : (level.id == 2 ? 0.78
                        : (m.getRandom().nextDouble() < 0.25 ? 0.44 : 0.85)));
                double serveW = level.id <= 1 ? (-lane * 0.55)
                        : (level.id == 2 ? (-lane * 0.90)
                        : ((m.getRandom().nextBoolean() ? 1.0 : -1.0) * edge * 0.78));
                ball.hit(m, level.id >= 3 ? 0.97 : 0.92, Shot.SERVE, c.at(-side * end * serveDepth, .2, serveW));
            }
            return;
        }
        if (elapsed<ai.reaction || (id.equals(ball.hitter) && ball.shot()!=Shot.BLOCK)) {
            move(m,c,c.at(side*(ball.touches()==2 ? 1.6 : end*.45),0,lane),ai.speed);
            return;
        }
        Vec3d predicted = ball.receptionPoint(c);
        boolean block = level.id>=2 && ball.rally.side!=side && Math.abs(c.u(ball.getPos()))<2.6
                && ball.getY()>=c.center.y+c.rule.top-.15 && ball.shot()!=Shot.SERVE
                && side*(c.x ? ball.getVelocity().x : ball.getVelocity().z)>0 && ball.getVelocity().y<=0;
        UUID partner = practice ? (teammate == null ? null : teammate.getUuid()) : b.getPartnerUuid(id);
        Entity mate = partner==null ? null : world.getEntity(partner);
        Vec3d reception = block ? ball.getPos() : predicted;
        boolean cover = mate != null && !VolleyPracticeRules.receives(m.squaredDistanceTo(reception),m.getId(),
                mate.squaredDistanceTo(reception),mate.getId(),id.equals(ball.hitter),partner.equals(ball.hitter),ball.shot()==Shot.BLOCK);
        // Tier-scaled out-of-bounds leave judgment: EASY chases everything, NORMAL leaves only obvious wide outs,
        // HARD..GODLIKE tighten line reading progressively.
        double leaveSideMargin = level.id == 1 ? 2.5 : (level.id == 2 ? 1.9 : 1.45);
        double leaveEndMargin = level.id == 1 ? 1.7 : (level.id == 2 ? 1.05 : 0.65);
        if (cover || !block && (side*c.u(predicted)<0 || level.id>0 && (Math.abs(c.w(predicted))>edge+leaveSideMargin
                || Math.abs(c.u(predicted))>end+leaveEndMargin))) {
            move(m,c,home,ai.speed);
            return;
        }
        double phaseAngle = ball.getId()*17 + ball.lastHit*13 + m.getId()*7;
        double biasU = ai.error * Math.sin(phaseAngle);
        double biasW = ai.error * Math.cos(phaseAngle * 1.37 + 0.9);
        Vec3d intercept = c.at(side*(block ? .87 : MathHelper.clamp(side*c.u(predicted)+biasU,.85,end+.4)),
                0,MathHelper.clamp(c.w(predicted)+biasW,-edge-.65,edge+.65));
        move(m,c,intercept,ai.speed);
        double h = ball.getY()-c.center.y;
        boolean attack = Math.abs(c.u(m.getPos()))<=c.rule.approachDistance()
                && (block || ai.attacks(ball.getId(),ball.lastHit,m.getId()));
        if (attack && h>c.rule.top && h<5 && m.getPos().subtract(intercept).horizontalLength()<1.15) jump(m);
        boolean spikeReach = attack && !m.isOnGround() && VolleyballMatchLogic.maidSpike(true, h - c.rule.top);
        if (!VolleyballMatchLogic.inHitRange(ball.getX() - m.getX(), ball.getY() - m.getEyeY(), ball.getZ() - m.getZ(), spikeReach)
                || ball.getVelocity().y>.04 && !block
                || !block && c.u(ball.getPos())*side<0 || attack && m.isOnGround() && h>c.rule.top) return;
        int hits = ball.rally.side==side ? ball.touches() : 0;
        boolean pass = mate!=null && hits<2 && !block && m.getRandom().nextDouble()<ai.combination;
        double free = practice ? -c.w(opponent.getPos()) : 0;
        if (!practice) for (UUID opponentId : new UUID[]{b.getParticipantA(),b.getParticipantB(),b.getParticipantA2(),b.getParticipantB2()}) {
            if (opponentId!=null && b.assignedSideSign(opponentId)!=side && world.getEntity(opponentId)!=null)
                free -= c.w(world.getEntity(opponentId).getPos());
        }
        double depth = level.id>=3 && m.getRandom().nextDouble()<.18 ? .31
                : (level.id == 2 && m.getRandom().nextDouble() < 0.10 ? 0.36 : .76);
        Vec3d target = pass ? c.at(side*(hits==0 ? c.rule.approachDistance() : 1.6),1.9,c.w(mate.getPos()))
                : c.at(-side*end*depth,.18,Math.copySign(edge*.81,free)+biasW);
        Shot plan = block ? Shot.BLOCK : pass ? (hits==1 ? Shot.SET : Shot.BUMP) :
                attack && VolleyballMatchLogic.maidSpike(!m.isOnGround(),h-c.rule.top) ? Shot.SPIKE : Shot.BUMP;
        if (plan==Shot.SPIKE) {
            double net = side*c.u(ball.getPos());
            long seed = 31L*(31L*ball.getId()+ball.lastHit)+m.getId();
            int tier = ai.tier(seed,h-c.rule.top,net);
            double deep = tier<=4 ? .45 : .84;
            double w = c.w(ball.getPos());
            double laneTarget = MathHelper.clamp(c.w(target),-edge,edge);
            target = c.at(-side*end*deep,.13,laneTarget);
            double distance = target.subtract(ball.getPos()).horizontalLength();
            double scale = distance/(net+end*deep);
            double limit = (net+end-.3)*scale;
            if (laneTarget!=w) {
                double sideline = Math.copySign(c.rule.width*.5-.25,laneTarget-w);
                limit = Math.min(limit,distance*(sideline-w)/(laneTarget-w));
            }
            for (;tier>=2;tier--) {
                VolleyballMatchLogic.Flight flight = VolleyballAiDifficulty.aim(tier,h,c.rule.top,net*scale,distance,limit);
                if (flight!=null) {
                    ball.hit(m,tier/9.0,plan,target,flight);
                    return;
                }
            }
            plan = Shot.BUMP;
        }
        ball.hit(m,.93,plan,target);
    }

    private static void face(LivingEntity m, Vec3d target) {
        Vec3d d = target.subtract(m.getPos());
        float yaw = (float)Math.toDegrees(Math.atan2(-d.x,d.z));
        m.setYaw(yaw);
        m.setHeadYaw(yaw);
        m.setBodyYaw(yaw);
    }

    private static void jump(LivingEntity m) {
        if (m.isOnGround()) m.setVelocity(m.getVelocity().x,.42,m.getVelocity().z);
    }

    private static void move(LivingEntity m, VolleyCourt c, Vec3d target, double speed) {
        Vec3d p = m.getPos();
        // Clear both the post and the referee board before cutting across the centre line.
        if (c.u(p)*c.u(target)<0 || Math.abs(c.u(p))<.8 && Math.abs(c.w(p))>c.rule.width*.5) {
            double bypass = Math.copySign(c.rule.width*.5+1.5,c.w(p));
            double u = Math.abs(c.w(p))<Math.abs(bypass)-.3 ? c.u(p) : Math.copySign(1.5,c.u(target));
            target = c.at(u,0,bypass);
        }
        Vec3d d = target.subtract(p).multiply(1,0,1);
        Vec3d vel = d.normalize().multiply(Math.min(speed,d.length()));
        m.setVelocity(vel.x,m.getVelocity().y,vel.z);
    }
}
