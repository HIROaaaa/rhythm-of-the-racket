package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.match.*;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballAiDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyMotion;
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
        VolleyballAiDifficulty ai = VolleyballAiDifficulty.of(level);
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
                double serveW = attackLane(world,b,c,side,opponent,ai,edge,m.getRandom().nextDouble());
                ball.hit(m, level.id >= 3 ? 0.97 : 0.92, Shot.SERVE, c.at(-side * end * serveDepth, .2, serveW));
            }
            return;
        }
        if (elapsed<ai.reaction || ball.rally.isServeFlight() && ball.rally.side==side
                || (id.equals(ball.hitter) && ball.shot()!=Shot.BLOCK)) {
            move(m,c,c.at(side*(ball.touches()==2 ? 1.6 : end*.45),0,lane),ai.speed);
            return;
        }
        VolleyMotion projection = ball.projection(c);
        Vec3d predicted = projection.reception;
        boolean block = level.id>=2 && ball.rally.side!=side && Math.abs(c.u(ball.getPos()))<2.6
                && ball.getY()>=c.center.y+c.rule.top-.15 && !ball.rally.isServeFlight()
                && side*(c.x ? ball.getVelocity().x : ball.getVelocity().z)>0 && ball.getVelocity().y<=0;
        UUID partner = practice ? (teammate == null ? null : teammate.getUuid()) : b.getPartnerUuid(id);
        Entity mate = partner==null ? null : world.getEntity(partner);
        Vec3d reception = block ? ball.getPos() : predicted;
        boolean cover = mate != null && !VolleyPracticeRules.receives(m.squaredDistanceTo(reception),m.getId(),
                mate.squaredDistanceTo(reception),mate.getId(),id.equals(ball.hitter),partner.equals(ball.hitter),ball.shot()==Shot.BLOCK);
        if (cover || !block && (side*c.u(predicted)<0 || shouldLeave(c,projection,level,ball.rally.side!=side))) {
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
        boolean attack = !ball.rally.isServeFlight() && Math.abs(c.u(m.getPos()))<=c.rule.approachDistance()
                && (block || ai.attacks(ball.getId(),ball.lastHit,m.getId()));
        if (attack && h>c.rule.top && h<5 && m.getPos().subtract(intercept).horizontalLength()<1.15) jump(m);
        boolean spikeReach = attack && !m.isOnGround() && VolleyballMatchLogic.maidSpike(true, h - c.rule.top);
        if (!VolleyballMatchLogic.inHitRange(ball.getX() - m.getX(), ball.getY() - m.getEyeY(), ball.getZ() - m.getZ(), spikeReach)
                || ball.getVelocity().y>.04 && !block
                || !block && c.u(ball.getPos())*side<0 || attack && m.isOnGround() && h>c.rule.top) return;
        int hits = ball.rally.side==side ? ball.touches() : 0;
        boolean pass = mate!=null && hits<2 && !block && m.getRandom().nextDouble()<ai.combination;
        double depth = level.id>=3 && m.getRandom().nextDouble()<.18 ? .31
                : (level.id == 2 && m.getRandom().nextDouble() < 0.10 ? 0.36 : .76);
        Vec3d target = pass ? c.at(side*(hits==0 ? c.rule.approachDistance() : 1.6),1.9,c.w(mate.getPos()))
                : c.at(-side*end*depth,.18,attackLane(world,b,c,side,opponent,ai,edge,m.getRandom().nextDouble())+biasW);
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

    static boolean shouldLeave(VolleyCourt court, VolleyMotion projection, MaidPingPongDifficulty level, boolean incoming) {
        // Let an opponent's shot go long, but keep chasing an errant pass from a teammate.
        if (!incoming || level.id == 0) return false;
        double leaveSideMargin = level.id == 1 ? 1.5 : level.id == 2 ? .9 : level.id == 3 ? .45 : .2;
        double leaveEndMargin = level.id == 1 ? 1.7 : level.id == 2 ? 1.05 : level.id == 3 ? .65 : .3;
        return Math.abs(court.w(projection.landing)) > court.rule.width*.5+leaveSideMargin
                || Math.abs(court.u(projection.landing)) > court.rule.length*.5+leaveEndMargin;
    }

    private static double attackLane(ServerWorld world, ScoreboardBlockEntity board, VolleyCourt court, int side,
                                     Entity opponent, VolleyballAiDifficulty profile, double edge, double roll) {
        Entity other = null;
        if (board != null) {
            boolean faceA = board.assignedSideSign(board.getParticipantA()) == -side;
            UUID first = faceA ? board.getParticipantA() : board.getParticipantB();
            UUID second = faceA ? board.getParticipantA2() : board.getParticipantB2();
            opponent = first == null ? null : world.getEntity(first);
            if (board.isDoublesMode() && second != null) other = world.getEntity(second);
        }
        return profile.lane(defenderLane(court,opponent),defenderLane(court,other),edge,roll);
    }

    private static double defenderLane(VolleyCourt court, Entity e) {
        return e == null || !e.isAlive() || e.isSpectator() ? Double.NaN : court.w(e.getPos());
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
        double dx = target.x-p.x, dz = target.z-p.z;
        double lengthSquared = dx*dx+dz*dz;
        double scale = lengthSquared > speed*speed ? speed/Math.sqrt(lengthSquared) : 1;
        m.setVelocity(dx*scale,m.getVelocity().y,dz*scale);
    }
}
