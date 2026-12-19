package io.github.hiroaaaa.ballsports.sport.volleyball.client;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballState;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyLayout;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleyballItem;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.input.Input;
import org.lwjgl.glfw.GLFW;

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
            case DIVE_LEFT:
            case DIVE_RIGHT:
                out.rightArmRotX = out.leftArmRotX = -1.64F*env;
                out.rightArmRotY = -.32F*env;
                out.leftArmRotY = .32F*env;
                out.bodyRotX = 1.26F*env;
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

    public static final KeyBinding TOGGLE = new KeyBinding("key.ballsports.dive",GLFW.GLFW_KEY_J,"key.categories.ballsports");
    public static final KeyBinding GLOW = new KeyBinding("key.ballsports.volleyball_glow",GLFW.GLFW_KEY_H,"key.categories.ballsports");
    private static float diveYaw;
    private static int tier = 6, remaining;
    private static boolean jumpHeld, suppressJump, useHeld;

    public static void keyboard(Input input) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (remaining>0) remaining--;
        if (diveYaw!=0 && (remaining<=VolleyballMatchLogic.RECOVERY || !active())) diveYaw = 0;
        boolean edge = input.jumping && !jumpHeld;
        jumpHeld = input.jumping;
        if (!jumpHeld) suppressJump = false;
        if (edge && active() && !mc.player.hasVehicle() && !mc.player.getAbilities().flying) {
            int side = VolleyballMatchLogic.dive(BallSportsClientSettings.diveEnabled(),true,mc.player.isOnGround(),
                    remaining,true,input.pressingLeft,input.pressingRight);
            if (side!=0) {
                suppressJump = true;
                remaining = VolleyballMatchLogic.DIVE + VolleyballMatchLogic.RECOVERY;
                int forward = (input.pressingForward ? 1 : 0)-(input.pressingBack ? 1 : 0);
                diveYaw = VolleyballMatchLogic.diveYaw(side,forward);
                ModNetworking.sendVolley(tier,side>0 ? 2 : 3,forward);
            }
        }
        if (suppressJump && active() && BallSportsClientSettings.diveEnabled()) input.jumping = false;
        else suppressJump = false;
    }

    public static boolean use(MinecraftClient mc) {
        if (mc.player==null || mc.currentScreen!=null) return false;
        if (useHeld) return true;
        if (active()) {
            ModNetworking.sendVolley(tier,1,0);
        } else {
            Hand hand = mc.player.getMainHandStack().getItem() instanceof VolleyballItem ? Hand.MAIN_HAND : Hand.OFF_HAND;
            if (!(mc.player.getStackInHand(hand).getItem() instanceof VolleyballItem)) return false;
            mc.interactionManager.interactItem(mc.player,hand);
        }
        useHeld = true;
        return true;
    }

    public static VolleyLayout layout(MinecraftClient mc) {
        return new VolleyLayout(mc.getWindow().getScaledWidth(),mc.getWindow().getScaledHeight(),
                ScoreboardMatchRegistry.findActiveMatchForParticipant(mc.world,mc.player.getUuid())!=null);
    }

    public static boolean active() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.player != null && mc.currentScreen == null && VolleyballEntity.nearby(mc.player) != null;
    }

    public static boolean keys(MinecraftClient mc) {
        if (!mc.options.useKey.isPressed()) useHeld = false;
        while (GLOW.wasPressed() && mc.player!=null) {
            BallSportsClientSettings.toggleVolleyballGlow();
            mc.player.sendMessage(Text.translatable(BallSportsClientSettings.volleyballGlow() ? "volley.glow.on" : "volley.glow.off"),true);
        }
        while (TOGGLE.wasPressed() && mc.player!=null) {
            BallSportsClientSettings.toggleDive();
            mc.player.sendMessage(Text.translatable(BallSportsClientSettings.diveEnabled() ? "volley.on" : "volley.off"),true);
        }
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
        ModNetworking.sendVolley(tier,0,0);
        return true;
    }

    public static boolean hud(MinecraftClient mc, DrawContext ctx, int x) {
        VolleyballEntity ball = VolleyballEntity.nearby(mc.player);
        int y = layout(mc).power.top;
        if (ball == null) {
            ScoreboardBlockEntity board = ScoreboardMatchRegistry.findActiveMatchForParticipant(mc.world,mc.player.getUuid());
            if (board==null || !board.isVolley()) return false;
            if (board.getPhase()==ScoreboardBlockEntity.PHASE_PLAYING && mc.player.getUuid().equals(board.getCurrentServerUuid())) {
                for (int i=0;i<mc.player.getInventory().size();i++) {
                    if (MatchBallHelper.matchesSession(mc.player.getInventory().getStack(i),board.getPos(),board.getMatchSession())) {
                        ctx.drawCenteredTextWithShadow(mc.textRenderer,Text.translatable("volley.turn"),x,y,0xFFFFCC40);
                        break;
                    }
                }
            }
            return true;
        }
        if (BallSportsClientSettings.diveEnabled()) {
            Text status = remaining==0 ? Text.translatable("volley.dive")
                    : Text.translatable("volley.cooldown",(remaining+1)/2/10.0);
            ctx.drawCenteredTextWithShadow(mc.textRenderer,status,x,y+20,0x91E7FF);
        }
        String key = ball.shot()==Shot.TOSS ? "toss" : ball.spikeReady(mc.player) ? "spike" : "ready";
        ctx.drawCenteredTextWithShadow(mc.textRenderer,Text.translatable("volley."+key,tier,Math.round(tier*100F/9),ball.touches()),x,y,0xFFFFFF);
        for (int i=0;i<9;i++) ctx.fill(x-54+i*12,y+12,x-44+i*12,y+16,i<tier ? 0xFFFFCC40 : 0x990B2446);
        return true;
    }

    private static BonePose pose(AbstractClientPlayerEntity p) {
        BonePose pose = EntityAnimCache.sample(p.getId());
        return pose != null && pose.swingActive && pose.sportType>=10 && pose.sportType<18 ? pose : null;
    }

    public static float cameraYaw() { return diveYaw; }

    public static float dip(float delta) {
        if (diveYaw==0) return 0;
        return VolleyballMatchLogic.diveEnvelope((VolleyballMatchLogic.DIVE+VolleyballMatchLogic.RECOVERY-remaining+delta)
                / VolleyballMatchLogic.DIVE);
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
        if (a.sportType>=16) {
            float e = a.swingEnvelope;
            m.body.roll = (a.sportType==16 ? -.32F : .32F)*e;
            m.head.pivotY = m.body.pivotY = 14*e;
            m.head.pivotZ = m.body.pivotZ = -7*e;
            m.rightArm.pivotY = m.leftArm.pivotY = 2+13*e;
            m.rightArm.pivotZ = m.leftArm.pivotZ = -7*e;
            m.rightLeg.pivotY = m.leftLeg.pivotY = 12+6*e;
            m.rightLeg.pivotZ = m.leftLeg.pivotZ = 4*e;
            m.rightLeg.pitch = m.leftLeg.pitch = 1.25F*e;
        }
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
            if (a.sportType>=16) {
                m.translate(-sign*.08*a.swingEnvelope,0,-.21*a.swingEnvelope);
                m.multiply(RotationAxis.POSITIVE_Z.rotation((a.sportType==16 ? .1F : -.1F)*a.swingEnvelope));
            }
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
