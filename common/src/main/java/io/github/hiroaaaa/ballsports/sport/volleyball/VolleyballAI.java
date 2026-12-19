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
import static io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt.RULE;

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
        double end = RULE.length*.5, edge = RULE.width*.5-1;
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
            if (serving && ball.age>=14+ai.reaction/2)
                ball.hit(m,.95,Shot.SERVE,c.at(-side*end*.72,.2,-lane));
            return;
        }
        if (elapsed<ai.reaction || (id.equals(ball.hitter) && ball.shot()!=Shot.BLOCK)) {
            move(m,c,c.at(side*(ball.touches()==2 ? 1.6 : end*.45),0,lane),ai.speed);
            return;
        }
        Vec3d predicted = ball.getPos(), velocity = ball.getVelocity();
        for (int t=0;t<50;t++) {
            predicted = predicted.add(velocity);
            if (velocity.y<0 && predicted.y<c.center.y+1.65) break;
            velocity = velocity.multiply(VolleyballEntity.DRAG).add(RULE.windAccel,-VolleyballEntity.GRAVITY,0);
        }
        boolean block = level.id>=2 && ball.rally.side!=side && Math.abs(c.u(ball.getPos()))<2.6
                && ball.getY()>=c.center.y+RULE.top-.15 && ball.shot()!=Shot.SERVE
                && side*(c.x ? ball.getVelocity().x : ball.getVelocity().z)>0 && ball.getVelocity().y<=0;
        UUID partner = practice ? (teammate == null ? null : teammate.getUuid()) : b.getPartnerUuid(id);
        Entity mate = partner==null ? null : world.getEntity(partner);
        Vec3d reception = block ? ball.getPos() : predicted;
        boolean cover = mate != null && !VolleyPracticeRules.receives(m.squaredDistanceTo(reception),m.getId(),
                mate.squaredDistanceTo(reception),mate.getId(),id.equals(ball.hitter),partner.equals(ball.hitter),ball.shot()==Shot.BLOCK);
        if (cover || !block && (side*c.u(predicted)<0 || level.id>0 && (Math.abs(c.w(predicted))>edge+1.6
                || Math.abs(c.u(predicted))>end+.7))) {
            move(m,c,home,ai.speed);
            return;
        }
        double bias = ai.error*Math.sin(ball.getId()*17+ball.lastHit+m.getId());
        Vec3d intercept = c.at(side*(block ? .87 : MathHelper.clamp(side*c.u(predicted)+bias,.85,end+.4)),
                0,MathHelper.clamp(c.w(predicted)+bias,-edge-.65,edge+.65));
        move(m,c,intercept,ai.speed);
        double h = ball.getY()-c.center.y;
        boolean attack = Math.abs(c.u(m.getPos()))<=RULE.attackLine
                && (block || ai.attacks(ball.getId(),ball.lastHit,m.getId()));
        if (attack && h>RULE.top && h<5 && m.getPos().subtract(intercept).horizontalLength()<1.3) jump(m);
        if (m.getEyePos().squaredDistanceTo(ball.getPos())>4.9 || ball.getVelocity().y>.04 && !block
                || !block && c.u(ball.getPos())*side<0 || attack && m.isOnGround() && h>RULE.top) return;
        int hits = ball.rally.side==side ? ball.touches() : 0;
        boolean pass = mate!=null && hits<2 && !block && m.getRandom().nextDouble()<ai.combination;
        double free = practice ? -c.w(opponent.getPos()) : 0;
        if (!practice) for (UUID opponentId : new UUID[]{b.getParticipantA(),b.getParticipantB(),b.getParticipantA2(),b.getParticipantB2()}) {
            if (opponentId!=null && b.assignedSideSign(opponentId)!=side && world.getEntity(opponentId)!=null)
                free -= c.w(world.getEntity(opponentId).getPos());
        }
        double depth = level.id>=3 && m.getRandom().nextDouble()<.12 ? .31 : .76;
        Vec3d target = pass ? c.at(side*(hits==0 ? RULE.attackLine : 1.6),1.9,c.w(mate.getPos()))
                : c.at(-side*end*depth,.18,Math.copySign(edge*.81,free)+bias);
        Shot plan = block ? Shot.BLOCK : pass ? (hits==1 ? Shot.SET : Shot.BUMP) :
                attack && VolleyballMatchLogic.maidSpike(!m.isOnGround(),h-RULE.top) ? Shot.SPIKE : Shot.BUMP;
        if (plan==Shot.SPIKE) {
            double net = side*c.u(ball.getPos());
            long seed = 31L*(31L*ball.getId()+ball.lastHit)+m.getId();
            int tier = ai.tier(seed,h-RULE.top,net);
            double deep = tier<=4 ? .45 : .84;
            double w = c.w(ball.getPos());
            double laneTarget = MathHelper.clamp(c.w(target),-edge,edge);
            target = c.at(-side*end*deep,.13,laneTarget);
            double distance = target.subtract(ball.getPos()).horizontalLength();
            double scale = distance/(net+end*deep);
            double limit = (net+end-.3)*scale;
            if (laneTarget!=w) {
                double sideline = Math.copySign(RULE.width*.5-.25,laneTarget-w);
                limit = Math.min(limit,distance*(sideline-w)/(laneTarget-w));
            }
            for (;tier>=2;tier--) {
                VolleyballMatchLogic.Flight flight = VolleyballAiDifficulty.aim(tier,h,RULE.top,net*scale,distance,limit);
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
        if (c.u(p)*c.u(target)<0 || Math.abs(c.u(p))<.8 && Math.abs(c.w(p))>RULE.width*.5) {
            double bypass = Math.copySign(RULE.width*.5+1.5,c.w(p));
            double u = Math.abs(c.w(p))<Math.abs(bypass)-.3 ? c.u(p) : Math.copySign(1.5,c.u(target));
            target = c.at(u,0,bypass);
        }
        Vec3d d = target.subtract(p).multiply(1,0,1);
        Vec3d vel = d.normalize().multiply(Math.min(speed,d.length()));
        m.setVelocity(vel.x,m.getVelocity().y,vel.z);
    }
}
