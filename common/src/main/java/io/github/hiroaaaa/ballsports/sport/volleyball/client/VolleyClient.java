package io.github.hiroaaaa.ballsports.sport.volleyball.client;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballState;

import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleyballEntity;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;

public final class VolleyClient {
    public static void animate(BonePose out, int type, float w, float f, float fo, float env) {
        switch (Shot.values()[type]) {
            case TOSS:
                out.leftArmRotX = -2.4F*env;
                out.rightArmRotX = .7F*env;
                break;
            case SERVE:
            case SPIKE:
                out.rightArmRotX = -3.5F*w - 1.7F*f + .4F*fo;
                out.leftArmRotX = -1.6F*w;
                out.bodyRotY = .48F*(w-f);
                out.bodyRotX = .38F*f-.19F*w;
                out.rightForeArmRotX = -.8F*w;
                break;
            case BUMP:
                out.rightArmRotX = out.leftArmRotX = -1.47F*env;
                out.rightArmRotY = -.29F*env;
                out.leftArmRotY = .29F*env;
                out.bodyRotX = .24F*env;
                break;
            case SET:
                out.rightArmRotX = out.leftArmRotX = -2.54F*env;
                out.rightForeArmRotX = out.leftForeArmRotX = -.54F*w;
                break;
            case BLOCK:
                out.rightArmRotX = out.leftArmRotX = -3.04F*env;
                out.rightArmRotZ = .17F*env;
                out.leftArmRotZ = -.17F*env;
                break;
        }
    }

    private static int tier = 6;

    public static boolean active() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.player != null && mc.currentScreen == null && VolleyballEntity.nearby(mc.player) != null;
    }

    public static boolean keys(MinecraftClient mc) {
        if (!active()) return false;
        for (int i=0;i<9;i++) {
            net.minecraft.client.option.KeyBinding key = io.github.hiroaaaa.ballsports.core.client.BallSportsClient.KEY_BADMINTON_TIERS[i];
            if (key != null && !key.isUnbound()) {
                while (key.wasPressed()) tier = VolleyballState.tier(tier,true,i+1,0);
            }
            while (mc.options.hotbarKeys[i].wasPressed()) tier = VolleyballState.tier(tier,true,i+1,0);
        }
        return true;
    }

    public static boolean scroll(double delta) {
        if (delta == 0 || !active()) return false;
        tier = VolleyballState.tier(tier,true,0,delta);
        return true;
    }

    public static boolean attack() {
        if (!active()) return false;
        ModNetworking.sendVolley(tier);
        return true;
    }

    public static boolean hud(MinecraftClient mc, DrawContext ctx, int x) {
        VolleyballEntity ball = VolleyballEntity.nearby(mc.player);
        if (ball == null) return false;
        int y = ctx.getScaledWindowHeight()-70;
        String key = ball.shot()==Shot.TOSS ? "toss" : ball.spikeReady(mc.player) ? "spike" : "ready";
        ctx.drawCenteredTextWithShadow(mc.textRenderer,Text.translatable("volley."+key,tier,Math.round(tier*100F/9),ball.touches()),x,y,0xFFFFFF);
        for (int i=0;i<9;i++) ctx.fill(x-54+i*12,y+12,x-44+i*12,y+16,i<tier ? 0xFFFFCC40 : 0x990B2446);
        return true;
    }

    private static BonePose pose(AbstractClientPlayerEntity p) {
        BonePose pose = EntityAnimCache.sample(p.getId());
        return pose != null && pose.swingActive && pose.sportType>=10 && pose.sportType<16 ? pose : null;
    }

    public static boolean apply(AbstractClientPlayerEntity p, PlayerEntityModel<?> m) {
        BonePose a = pose(p);
        if (a == null) return false;
        m.rightArm.pitch = a.rightArmRotX;
        m.leftArm.pitch = a.leftArmRotX;
        m.rightArm.yaw = a.rightArmRotY;
        m.leftArm.yaw = a.leftArmRotY;
        m.rightArm.roll = a.rightArmRotZ;
        m.leftArm.roll = a.leftArmRotZ;
        m.body.pitch = a.bodyRotX;
        m.body.yaw = a.bodyRotY;
        m.rightLeg.pitch += .19F*a.swingEnvelope;
        m.leftLeg.pitch -= .19F*a.swingEnvelope;
        return true;
    }

    public static boolean first(AbstractClientPlayerEntity p, Hand hand, MatrixStack m, VertexConsumerProvider buffers, int light) {
        BonePose a = pose(p);
        if (a == null || p.isInvisible()) return false;
        if (hand != Hand.MAIN_HAND) return true;
        PlayerEntityRenderer renderer = (PlayerEntityRenderer)MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(p);
        for (int sign=-1;sign<=1;sign+=2) {
            float angle = sign>0 ? a.rightArmRotX : a.leftArmRotX;
            m.push();
            m.translate(sign*(.34-.14*a.swingEnvelope),-.55-.17*angle,-.62);
            if (a.sportType == 14) m.translate(0,.018*Math.sin(16*a.swingProgress)*a.swingEnvelope,0);
            m.multiply(RotationAxis.POSITIVE_X.rotation(-1.25F-angle*.2F));
            m.multiply(RotationAxis.POSITIVE_Y.rotation(-sign*.32F));
            m.scale(.8F,.8F,.8F);
            if (sign>0) renderer.renderRightArm(m,buffers,light,p);
            else renderer.renderLeftArm(m,buffers,light,p);
            m.pop();
        }
        return true;
    }
}
