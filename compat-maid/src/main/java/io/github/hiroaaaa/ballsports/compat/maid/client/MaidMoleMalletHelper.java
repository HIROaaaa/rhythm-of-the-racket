package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.touhoulittlemaid.client.model.bedrock.BedrockModel;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.ILocationModel;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.util.RenderUtils;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteRenderer;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMole;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.math.RotationAxis;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders the Mole Roulette winner's handheld toy mallet directly on the maid's right-hand bone
 * (both Bedrock and GeckoLib rigs) at normal proportional scale so it never floats detached.
 */
public final class MaidMoleMalletHelper {
    private static final Map<Integer, ILocationModel> GECKO_MODELS = new ConcurrentHashMap<Integer, ILocationModel>();

    private MaidMoleMalletHelper() {
    }

    public static void rememberGeckoModel(int entityId, ILocationModel model) {
        if (model != null) {
            GECKO_MODELS.put(Integer.valueOf(entityId), model);
        }
    }

    public static void forgetGeckoModel(int entityId) {
        GECKO_MODELS.remove(Integer.valueOf(entityId));
    }

    public static void bedrock(MobEntity entity, BedrockModel<?> model, MatrixStack m,
                               VertexConsumerProvider buffers, int light) {
        if (entity == null || model == null || isYsmMaid(entity)
                || !MoleRouletteClientAnimator.shouldDrawWinnerMallet(entity.getId())) {
            return;
        }
        BedrockPart rightArm = model.getRightArm();
        if (rightArm == null) {
            return;
        }
        m.push();
        try {
            chain(m, rightArm);
            if (model.hasArmPositioningModel(Arm.RIGHT)) {
                model.translateToPositioningHand(Arm.RIGHT, m);
                m.translate(0.0, 0.0625, -0.0625);
            } else {
                m.translate(-1.0 / 16.0, 7.0 / 16.0, 0.0);
            }
            m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-115.0F));
            float size = MoleRouletteRenderer.FINALE_MALLET_SCALE;
            m.scale(size, size, size);
            // Align handle grip (y=2.625 in 16-unit model centered at y=8) squarely inside the palm.
            m.translate(0.0, 5.375 / 16.0, 0.0);
            renderMallet(entity, m, buffers, light);
            MoleRouletteClientAnimator.markBoneMallet(entity.getId());
        } finally {
            m.pop();
        }
    }

    public static void gecko(MobEntity entity, MatrixStack m, VertexConsumerProvider buffers, int light) {
        if (entity == null
                || !MoleRouletteClientAnimator.shouldDrawWinnerMallet(entity.getId())) {
            return;
        }
        ILocationModel model = isYsmMaid(entity) ? YsmMaidPose.locations(entity)
                : GECKO_MODELS.remove(Integer.valueOf(entity.getId()));
        if (model == null || model.rightHandBones() == null || model.rightHandBones().isEmpty()
                || model.rightHandBones().stream().anyMatch(java.util.Objects::isNull)) {
            return;
        }
        m.push();
        try {
            if (!RenderUtils.prepMatrixForLocator(m, model.rightHandBones())) {
                m.translate(-0.0625, -0.0625, -0.0625);
            } else {
                if (isYsmMaid(entity)) return;
                m.translate(0.0, -0.0625, -0.0625);
            }
            m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-75.0F));
            float size = MoleRouletteRenderer.FINALE_MALLET_SCALE;
            m.scale(size, size, size);
            m.translate(0.0, 5.375 / 16.0, 0.0);
            renderMallet(entity, m, buffers, light);
            MoleRouletteClientAnimator.markBoneMallet(entity.getId());
        } finally {
            m.pop();
        }
    }

    private static boolean isYsmMaid(MobEntity entity) {
        return entity instanceof com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid
                && ((com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid) entity).isYsmModel();
    }

    private static void renderMallet(MobEntity entity, MatrixStack m, VertexConsumerProvider buffers, int light) {
        boolean heavy = MoleRouletteClientAnimator.isWinnerHeavyMallet(entity.getId());
        MinecraftClient.getInstance().getItemRenderer().renderItem(
                new ItemStack(heavy ? WhacAMole.HAMMER_GOLD : WhacAMole.HAMMER_RED),
                ModelTransformationMode.NONE, light, OverlayTexture.DEFAULT_UV, m, buffers, entity.getWorld(), 0);
    }

    private static void chain(MatrixStack m, BedrockPart bone) {
        if (bone.getParent() != null) {
            chain(m, bone.getParent());
        }
        bone.translateAndRotate(m);
    }
}
