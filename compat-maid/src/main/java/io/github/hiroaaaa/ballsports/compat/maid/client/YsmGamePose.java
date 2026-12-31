package io.github.hiroaaaa.ballsports.compat.maid.client;

import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.client.AirClient;
import io.github.hiroaaaa.ballsports.core.client.BallSportsModelPose;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePose;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingRenderer;
import io.github.hiroaaaa.ballsports.sport.baseball.client.MaidBaseballAnimation;
import io.github.hiroaaaa.ballsports.sport.baseball.core.MaidBatPose;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientAnimator;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;
import io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClientAnimator;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiClientAnimator;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.LivingEntity;

/** Shared player and maid sampling. No direct dependency on either optional mod. */
final class YsmGamePose {
    private final BonePose pose;
    private final MolePose reaction;
    private final float leg;
    private final boolean atTable;

    private YsmGamePose(BonePose pose, MolePose reaction, float leg) {
        this(pose, reaction, leg, false);
    }

    private YsmGamePose(BonePose pose, MolePose reaction, float leg, boolean atTable) {
        this.atTable = atTable;
        this.pose = pose;
        this.reaction = reaction;
        this.leg = leg;
    }

    void apply(YsmRig.Frame frame) throws ReflectiveOperationException {
        if (atTable) frame.sit();
        if (pose != null) frame.play(pose, reaction, leg);
    }

    static YsmGamePose sample(LivingEntity actor, float delta) {
        BonePose pose = MoleRouletteClientAnimator.sampleMaid(actor);
        if (pose != null) return new YsmGamePose(pose, MoleRouletteClientAnimator.joints(actor.getId()), 0);
        if (actor.hasVehicle()) {
            if (!(actor.getVehicle() instanceof MahjongSeatEntity || actor.getVehicle() instanceof CardSeatEntity
                    || actor.getVehicle() instanceof XiangqiSeatEntity)) return null;
            return new YsmGamePose(seated(actor, delta), null, 0, true);
        } else if (actor instanceof AbstractClientPlayerEntity) {
            AbstractClientPlayerEntity player = (AbstractClientPlayerEntity)actor;
            pose = WhacAMoleClientAnimator.samplePlayer(player);
            if (pose == null && actor.getMainHandStack().isOf(Baseball.BAT)) pose = BattingRenderer.sample(player, delta);
            if (pose == null) pose = VolleyClient.pose(player);
            if (pose == null) pose = BallSportsModelPose.racketPose(player, delta);
        } else {
            pose = MaidBaseballAnimation.sample(actor);
            if (pose != null) return new YsmGamePose(pose, null, MaidBaseballAnimation.leg(actor));
            if (actor.getMainHandStack().isOf(Baseball.BAT)) {
                MaidBatPose bat = MaidBaseballAnimation.bat(actor);
                pose = new BonePose();
                pose.rightArmRotX = bat.pitch;
                pose.rightArmRotY = bat.rightYaw;
            } else pose = WhacAMoleClientAnimator.sampleMaid(actor);
        }
        if (pose == null) pose = BilliardsClientAnimator.sampleMaid(actor);
        if (pose == null) pose = EntityAnimCache.sample(actor.getId());
        return pose == null ? null : new YsmGamePose(pose, null, 0);
    }

    private static BonePose seated(LivingEntity actor, float delta) {
        if (actor.getVehicle() instanceof MahjongSeatEntity) {
            MahjongSeatEntity seat = (MahjongSeatEntity)actor.getVehicle();
            if (seat.getTablePos() == null) return null;
            MahjongClientView view = MahjongNetwork.getClientView(seat.getTablePos());
            int index = seat.getSeatIndex();
            if (view == null || index < 0 || index >= 4 || view.getPhase() == GamePhase.INIT) return null;
            float reach = (float)Math.sin(Math.PI * actor.getHandSwingProgress(delta));
            if (view.getAnimTriggerSeat() == index && view.getAnimDurationTicks() > 0) {
                double phase = (view.getAnimElapsedTicks() + delta) / view.getAnimDurationTicks();
                if (phase > 0 && phase < 1) reach = Math.max(reach, (float)Math.sin(Math.PI * phase));
            }
            BonePose pose = new BonePose();
            pose.leftArmRotX = -.82F;
            pose.rightArmRotX = (view.getCurrentSeat() == index ? -1.12F : -.84F) - .55F * reach;
            pose.bodyRotX = .13F * reach;
            return pose;
        }
        if (!(actor.getVehicle() instanceof CardSeatEntity)) return XiangqiClientAnimator.sampleMaid(actor);
        CardTableBlockEntity table = ((CardSeatEntity)actor.getVehicle()).table();
        if (table == null) return null;
        BonePose pose = AirClient.pose(actor);
        if (pose != null || table.folios != null || table.display() == null) return pose;
        int seat = table.seatOf(actor.getUuid());
        if (seat < 0) return null;
        float flick = table.gesture(seat, delta, true), pick = table.gesture(seat, delta, false);
        pose = new BonePose();
        pose.leftArmRotX = -1.19F + .017F * (float)Math.sin((actor.age + delta) * .11);
        pose.leftArmRotY = .22F;
        pose.rightArmRotX = -.80F - .52F * pick - .93F * flick;
        pose.rightArmRotY = -.22F - .55F * pick + .22F * flick;
        return pose;
    }
}
