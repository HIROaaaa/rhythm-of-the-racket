package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.ILocationModel;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.processor.ILocationBone;
import java.util.List;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.util.RenderUtils;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyAnimationState;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import net.minecraft.util.math.MathHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class YsmMaidStick {
    private YsmMaidStick() {}

    public static boolean draw(LivingEntity maid, ItemStack item, ILocationModel model, Arm arm,
                               MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        if (maid == null || model == null || arm == null || item == null || matrices == null || buffers == null
                || !(item.getItem() instanceof HockeyStickItem)) return false;
        HockeyAnimationState.Pose pose = YsmMaidPose.stick(maid);
        if (pose == null || pose.action.isCelebration()) return false;
        MatrixStack hand = new MatrixStack();
        try {
            List<? extends ILocationBone> bones = arm == Arm.LEFT ? model.leftHandBones() : model.rightHandBones();
            if (bones == null || bones.isEmpty() || bones.stream().anyMatch(java.util.Objects::isNull)
                    || RenderUtils.prepMatrixForLocator(hand, bones)) return false;
        } catch (RuntimeException | LinkageError incompatible) {
            return false;
        }
        Vector3f grip = hand.peek().getPositionMatrix().transformPosition(new Vector3f(0, -.025F, 0));
        if (!grip.isFinite() || grip.y < .05F || grip.lengthSquared() > 16) return false;
        int side = arm == Arm.LEFT ? -1 : 1;
        float delta = MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(false);
        float yaw = MathHelper.lerpAngleDegrees(delta, maid.prevBodyYaw, maid.bodyYaw);
        Matrix4f rink = HockeyPlayerAnimator.rinkFrame(matrices, maid.getId(), yaw);
        if (rink == null) return false;
        matrices.peek().getPositionMatrix().transformPosition(grip);
        new Matrix4f(rink).invert().transformPosition(grip);
        float travel = pose.bladeTravel;
        double[] puck = new double[3];
        boolean reach = HockeyClient.findTrackedPuckForEntity(maid, delta, false, puck) != null
                && puck[0] > .15 && Math.hypot(puck[0], puck[1]) < 1.45;
        float lateral = reach ? (float)puck[1] : 0;
        float forward = reach ? (float)puck[0] : .94F;
        Vector3f heel = new Vector3f(lateral + side * (.22F + travel * travel * .62F),
                .025F + .42F * travel * travel, -forward - travel + .08F);
        if (pose.action == HockeyAnimationState.Action.BUTTERFLY_SAVE)
            heel.lerp(new Vector3f(side * .33F, .03F, -.50F), pose.weight);
        // The hand follows the animated locator, the heel follows the ice, independently of body roll.
        HockeyPlayerAnimator.alignModel(rink, grip, heel, new Vector3f(side, 0, 0), true, side);
        if (!rink.isFinite() || Math.abs(rink.determinant()) < 1E-6F) return false;
        matrices.push();
        try {
            matrices.peek().getPositionMatrix().set(rink);
            matrices.peek().getPositionMatrix().normal(matrices.peek().getNormalMatrix());
            MinecraftClient.getInstance().getItemRenderer().renderItem(item, ModelTransformationMode.NONE,
                    light, OverlayTexture.DEFAULT_UV, matrices, buffers, maid.getWorld(), maid.getId());
        } finally {
            matrices.pop();
        }
        return true;
    }
}
