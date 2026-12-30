package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.BoardMotion;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardRules;
import io.github.hiroaaaa.ballsports.card.CardRound;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.core.client.TableRenderCulling;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;
import static io.github.hiroaaaa.ballsports.card.CardLayout.*;
import static io.github.hiroaaaa.ballsports.card.CardDisplay.*;

public class CardTableRenderer implements BlockEntityRenderer<CardTableBlockEntity> {
    private static final int WALNUT = 0x87452d, BRASS = 0xe9b964, LEATHER = 0x492324;
    public CardTableRenderer(BlockEntityRendererFactory.Context context) {}
    @Override public boolean rendersOutsideBoundingBox(CardTableBlockEntity table) { return false; }
    @Override public int getRenderDistance() { return 96; }

    private static void fly(Mesh m,MatrixStack matrices,CardRules.Game game,int card,double angle,
                            double radius,double hand,double x,double z,double y,double yaw,double scale,boolean maid) {
        double localX=x*Math.cos(angle)+z*Math.sin(angle);
        double localZ=-x*Math.sin(angle)+z*Math.cos(angle);
        matrices.push();
        matrices.translate(mix(localX,.21,hand),mix(y,maid?1.14:1.29,hand)+.24*Math.sin(Math.PI*hand),
                mix(localZ,-radius-.105,hand));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)mixAngle(yaw+angle,0.0D,hand)));
        matrices.multiply(RotationAxis.POSITIVE_X.rotation((float)(hand*FAN_PITCH)));
        float size=(float)mix(scale,.65,hand);
        matrices.scale(size,1,size);
        m.card(game,card,0,0,0);
        matrices.pop();
    }

    @Override public void render(CardTableBlockEntity table, float delta, MatrixStack matrices,
                                 VertexConsumerProvider buffers, int light, int overlay) {
        net.minecraft.client.MinecraftClient mc=net.minecraft.client.MinecraftClient.getInstance();
        int localSeat=mc.player==null?-1:table.seat(mc.player.getUuid());
        boolean participant=localSeat>=0;
        boolean boardMode=table.board() || table.swapping;
        TableRenderCulling.TableKind cullKind=boardMode?TableRenderCulling.TableKind.BOARD_GAME:TableRenderCulling.TableKind.CARD;
        boolean showOverlay=TableRenderCulling.shouldRenderOverlay(table.getPos(),cullKind,participant);
        boolean showDetail=TableRenderCulling.shouldRenderDetail(table.getPos(),cullKind,participant);
        matrices.push();
        if (showOverlay) {
            io.github.hiroaaaa.ballsports.core.client.TablePauseLabel.draw(table.pause.waiting(), matrices, buffers);
        }
        matrices.translate(.5, 0, .5);
        Direction front = table.getCachedState().get(Properties.HORIZONTAL_FACING);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) -Math.atan2(front.getOffsetX(), -front.getOffsetZ())));
        Mesh m = new Mesh(matrices, buffers, light);
        CardLayout from = table.fromPreset(), to = table.rules.layout();
        int before = table.fromSeatCount(), after = table.rules.seats();
        double t = table.progress(delta);
        int felt = blend(from.felt, to.felt, t);
        int trim = blend(from == OVAL ? 0xc4e7ef : BRASS, to == OVAL ? 0xc4e7ef : BRASS, t);
        m.texture("walnut");
        m.box(0,0,0,.84,.13,.84,LEATHER);
        m.box(0,.13,0,.76,.04,.76,trim);
        m.box(0,.17,0,.66,.5,.66,WALNUT);
        m.box(0,.67,0,.84,.1,.84,LEATHER,false);
        for (int i=0; i<64; i++) {
            double a=i*Math.PI/32, b=(i+1)*Math.PI/32;
            double r=mix(from.radius(a),to.radius(a),t), s=mix(from.radius(b),to.radius(b),t);
            m.band(a,b,r,s,0,0,.77,.81,LEATHER);
            m.band(a,b,r,s,0,0,.81,.825,trim);
            m.band(a,b,r,s,0,0,.825,.94,WALNUT);
            m.band(a,b,r,s,0,0,.94,.96,trim);
            m.band(a,b,r,s,0,.09,.96,.985,WALNUT);
            m.band(a,b,r*.986,s*.986,0,.052,.985,1,i%16==7 || i%16==8?trim:LEATHER);
            m.band(a,b,r,s,.09,.113,.96,.96,trim);
            m.band(a,b,r,s,.113,.19,.96,.96,felt);
            m.band(a,b,r,s,.19,.201,.96,.96,trim);
            m.band(a,b,r,s,0,1,.77,.77,LEATHER);
        }
        m.texture("damask");
        for (int i=0;i<64;i++) {
            double a=i*Math.PI/32,b=(i+1)*Math.PI/32;
            m.band(a,b,mix(from.radius(a),to.radius(a),t),mix(from.radius(b),to.radius(b),t),.201,1,.96,.96,felt);
        }
        m.texture("walnut");
        double shoe = mix(from == DEALER ? 1 : 0, to == DEALER ? 1 : 0, t);
        if (shoe > .01) {
            m.box(.52,.961,-.22,.29,.17*shoe,.36,LEATHER);
            m.box(.52,.961+.17*shoe,-.22,.21,.02*shoe,.28,BRASS);
            for (int side=-1;side<=1;side+=2)
                m.box(.52+side*.13,.961+.17*shoe,-.22,.026,.02*shoe,.36,WALNUT);
        }
        CardRound.View view=table.display();
        CardRound.View watch=mc.player==null?null:table.spectatorView(mc.player.getUuid());
        CardRules.Game game=table.rules.game();
        double viewerAngle;
        if (io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera.isTopDownOrBlending()) {
            viewerAngle=Math.toRadians(mc.gameRenderer.getCamera().getYaw())
                    -Math.atan2(front.getOffsetX(),-front.getOffsetZ());
        } else if (localSeat>=0) {
            viewerAngle=from.seatAngle(to,localSeat,before,after,t);
        } else {
            net.minecraft.util.math.Vec3d camPos=mc.gameRenderer!=null && mc.gameRenderer.getCamera()!=null
                    ?mc.gameRenderer.getCamera().getPos()
                    :(mc.player!=null?mc.player.getCameraPosVec(delta):null);
            if (camPos!=null) {
                double dx=camPos.x-(table.getPos().getX()+0.5D);
                double dz=camPos.z-(table.getPos().getZ()+0.5D);
                double facingRad=Math.atan2(front.getOffsetX(),-front.getOffsetZ());
                viewerAngle=viewerAngleFromCameraOffset(dx,dz,0.0D)-facingRad;
            } else {
                viewerAngle=Math.PI;
            }
        }
        int remaining=view==null?54:view.remaining;
        boolean landlord=game==CardRules.Game.DOU_DIZHU;
        double age=table.pickupAge(delta);
        boolean reveal=landlord && view!=null && view.phase==CardRound.Phase.TRICK
                && view.board.length==0 && table.pickups(view.button)>0 && age>=0 && age<23;
        boolean auction=landlord && view!=null && view.phase==CardRound.Phase.AUCTION;
        int bottomCount=auction?remaining:reveal?view.bottom.length:0;
        boolean deck=remaining>0 && (!landlord || view==null);
        CenterTableLayout centerLayout=layoutCenter(game,to,viewerAngle,deck,view==null?0:view.board.length,bottomCount);
        boolean flyingBoard=false;
        for (int i=0; i<Math.max(before,after); i++) {
            double scale = seatScale(i,before,after,t);
            if (scale <= .001) continue;
            double angle = from.seatAngle(to,i,before,after,t);
            double radius = mix(from.radius(angle),to.radius(angle),t);
            matrices.push();
            matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)-angle));
            m.texture("grain");
            double tray = (i < before && from == OVAL ? smooth(1-t*4) : 0)
                    + (i < after && to == OVAL ? smooth((t-.75)*4) : 0);
            double ring = i == 0 ? 0 : (i < before && from == DEALER ? smooth(1-t*4) : 0)
                    + (i < after && to == DEALER ? smooth((t-.75)*4) : 0);
            if (showDetail && tray > .01 && view==null) {
                m.box(0,.961,-radius+.31,.37,.045*tray,.15,LEATHER);
                for (int j=-1;j<=1;j++) m.box(j*.11,.961+.045*tray,-radius+.31,.086,.047*tray,.10,
                        j<0 ? 0xcb4540 : j==0 ? BRASS : 0x489bb1);
            }
            if (showOverlay && ring > .01) for (int j=0;j<24;j++) {
                m.arc(j*Math.PI/12,(j+1)*Math.PI/12,.145*ring,.127*ring,-radius+.39,trim);
            }
            if (showDetail && view!=null && i<view.hands.length && t==1) {
                double z=-radius+(to==DEALER && i==0?.18:.32);
                if (showOverlay && i==view.turn) {
                    double pulse=.5+.5*Math.sin((table.getWorld().getTime()+delta)*.2);
                    m.box(0,.964,z,.51,.002,.275,blend(BRASS,0xfff4b8,pulse));
                    m.box(0,.967,z,.49,.001,.255,felt);
                }
                int chips=view.paid[i];
                if (chips==0 && (game==CardRules.Game.UNO || game==CardRules.Game.DOU_DIZHU))
                    chips=Math.max(1,view.price);
                for (int j=0;j<Math.min(14,chips);j++) {
                    m.chip(chipX(to,i),.966+j*.016,chipZ(to,i,radius),j%3==2?BRASS:i%2==0?0xb73b40:0x4f9ac9);
                }
                int[] hand=watch==null?view.hands[i]:watch.hands[i];
                boolean owner=mc.player!=null && mc.player.getUuid().equals(table.occupant(i));
                boolean local=owner && mc.options.getPerspective().isFirstPerson();
                if (!local && table.hasSeatParticipant(i)) {
                    int count=Math.min(20,hand.length);
                    double swing=table.gesture(i,delta,false)*.028;
                    for (int j=0;j<count;j++) {
                        double f=(j-(count-1)*.5)/Math.max(4,count-1);
                        matrices.push();
                        matrices.translate(.21+f*.32,(table.aiSeat(i)?1.14:1.29)-f*f*.11
                                +.008*Math.sin((table.getWorld().getTime()+delta)*.11)+swing+lift(table.thinking(i,delta),j,count),
                                -radius-.105+j*.002);
                        matrices.multiply(RotationAxis.POSITIVE_X.rotation(FAN_PITCH));
                        matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)(-f*.65)));
                        int own=owner && !table.waitingForHand() && table.hand().hands[i].length==hand.length
                                ?table.hand().hands[i][j]:CardRound.BACK;
                        m.texture(CardFaces.path(game,fanSide(hand[j],own,true)));
                        m.top(0,.0004,0,HAND_W,HAND_H,0xffffff);
                        matrices.multiply(RotationAxis.POSITIVE_Z.rotation((float)Math.PI));
                        m.texture(CardFaces.path(game,fanSide(hand[j],own,false)));
                        m.top(0,.0004,0,HAND_W,HAND_H,0xffffff);
                        matrices.pop();
                    }
                }
                double flight=table.flight(i,delta);
                if (flight>0) {
                    boolean played=(view.lastAction==CardRound.Action.PLAY || view.lastAction==CardRound.Action.JUMP) && view.board.length>0;
                    flyingBoard|=played;
                    int count=played?view.board.length:1;
                    for (int j=0;j<count;j++) {
                        CardSlot slot=played && game==CardRules.Game.UNO?centerLayout.unoEndpoint(false,remaining)
                                :played && j<centerLayout.boardSlots.size()?centerLayout.boardSlots.get(j):null;
                        fly(m,matrices,game,played?view.board[j]:-1,angle,radius,flight,
                                slot==null?boardX(game,j,count):slot.x,slot==null?0:slot.z,
                                .975+(slot==null?j*.003:slot.yOffset),slot==null?cardYawForViewer(viewerAngle):slot.yawRad,
                                slot==null?1:slot.scale,table.aiSeat(i));
                    }
                }
                if (game==CardRules.Game.UNO && age>=0 && age<15) {
                    int count=table.pickups(i);
                    CardSlot deckSlot=centerLayout.unoEndpoint(true,remaining);
                    for (int j=0;j<count;j++) {
                        double elapsed=age-j*6.0/Math.max(1,count);
                        if (elapsed<0 || elapsed>=9) continue;
                        fly(m,matrices,game,-1,angle,radius,handWeight(true,elapsed),
                                deckSlot.x,deckSlot.z,.975+deckSlot.yOffset,
                                deckSlot.yawRad,deckSlot.scale,table.aiSeat(i));
                    }
                }
                if (reveal && age>=14 && view.flags[i]==1) {
                    for (int j=0;j<centerLayout.bottomSlots.size();j++) {
                        int target=after==6 && view.flags[(view.button+3)%6]==1 && j%2==1
                                ?(view.button+3)%6:view.button;
                        if (i!=target) continue;
                        CardSlot slot=centerLayout.bottomSlots.get(j);
                        fly(m,matrices,game,view.bottom[j],angle,radius,handWeight(true,age-14),
                                slot.x,slot.z,.97+slot.yOffset,slot.yawRad,STACK_W/WIDTH,table.aiSeat(i));
                    }
                }
                m.texture("grain");
            } else if (showDetail && table.folios != null && table.foliosPublic != null
                    && !table.foliosPublic.selecting && i < 4 && t == 1) {
                io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot.PublicView pub = table.foliosPublic;
                io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot.PublicSeat ps = pub.seats[i];
                boolean owner = mc.player != null && mc.player.getUuid().equals(table.occupant(i));
                boolean local = owner && mc.options.getPerspective().isFirstPerson();
                if (!local && ps.alive && ps.handCount > 0 && table.hasSeatParticipant(i)) {
                    int count = Math.min(16, ps.handCount);
                    double swing = table.gesture(i, delta, false) * .028;
                    net.minecraft.util.Identifier backTex = FolioCardTextures.back();
                    for (int j = 0; j < count; j++) {
                        double f = (j - (count - 1) * .5) / Math.max(4, count - 1);
                        matrices.push();
                        matrices.translate(.21 + f * .32, (table.aiSeat(i) ? 1.14 : 1.29) - f * f * .11
                                + .008 * Math.sin((table.getWorld().getTime() + delta) * .11) + swing
                                + lift(table.thinking(i, delta), j, count),
                                -radius - .105 + j * .002);
                        matrices.multiply(RotationAxis.POSITIVE_X.rotation(FAN_PITCH));
                        matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) (-f * .65)));
                        m.textureId(backTex);
                        m.top(0, .0004, 0, HAND_W, HAND_H, 0xffffff);
                        matrices.multiply(RotationAxis.POSITIVE_Z.rotation((float) Math.PI));
                        m.textureId(backTex);
                        m.top(0, .0004, 0, HAND_W, HAND_H, 0xffffff);
                        matrices.pop();
                    }
                }
                double flight = table.flight(i, delta);
                if (flight > 0 && pub.lastDiscardKind >= 0) {
                    net.minecraft.util.Identifier faceTex = FolioCardTextures.face(pub.lastDiscardKind, pub.lastDiscardOre);
                    double localX = 0.16 * Math.cos(angle);
                    double localZ = -0.16 * Math.sin(angle);
                    matrices.push();
                    matrices.translate(mix(localX, .21, flight),
                            mix(1.01, table.aiSeat(i) ? 1.14 : 1.29, flight) + .24 * Math.sin(Math.PI * flight),
                            mix(localZ, -radius - .105, flight));
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) mixAngle(angle, 0.0D, flight)));
                    matrices.multiply(RotationAxis.POSITIVE_X.rotation((float) (flight * FAN_PITCH)));
                    float sz = (float) mix(1.0, .65, flight);
                    matrices.scale(sz, 1, sz);
                    m.textureId(faceTex);
                    m.top(0, .0005, 0, WIDTH, DEPTH, 0xffffff);
                    matrices.pop();
                }
                m.texture("grain");
            }
            matrices.translate(0,0,-from.seatRadius(to,angle,t));
            matrices.scale((float)scale,(float)scale,(float)scale);
            CardLayout.chair((x,y,z,w,h,depth,material)->{
                m.texture(material==2?"damask":"walnut");
                m.box(x,y,z,w,h,depth,material==2?felt:material==1?trim:WALNUT);
            });
            matrices.pop();
        }
        if (table.board() || table.swapping && t<1) {
            boolean old=table.swapping && t<.5;
            double size=table.swapping?BoardMotion.ease(Math.abs(2*t-1)*1.55):1;
            matrices.push();
            double lift=BoardMotion.arc(size);
            matrices.translate((old?-1:1)*.32*lift,BoardMotion.SURFACE+.13*lift,0);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)((old?-1:1)*lift*.24)));
            matrices.scale((float)size,(float)size,(float)size);
            matrices.translate(0,-.985,0);
            if (size>.001) {
                if ((old?table.oldParty:table.party)!=null || (old?table.oldMono:table.mono)!=null)
                    matrices.scale((float)BoardMotion.SCALE,1,(float)BoardMotion.SCALE);
                m.texture("walnut");
                m.box(0,.933,0,2.012,.05,2.012,BRASS);
                if ((old?table.oldParty:table.party)!=null) PartyRenderer.render(table,m,delta,old?table.oldParty:table.party,showDetail,showOverlay);
                else if ((old?table.oldAir:table.air)!=null) AirRenderer.render(table,m,delta,old?table.oldAir:table.air,showDetail,showOverlay);
                else if ((old?table.oldMono:table.mono)!=null)
                    EstateRenderer.render(table,m,delta,old?table.oldMono:table.mono,showDetail,showOverlay);
                else if ((old?table.oldFolios:table.folios)!=null)
                    FolioTableRenderer.render(table,m,delta,old?null:table.foliosPublic,showDetail,showOverlay);
                else {
                    m.texture("damask");
                    m.top(0,.985,0,2,2,felt);
                    if (showDetail) {
                        m.texture("grain");
                        m.box(0,.986,0,STACK_W,.07,STACK_D,0xffefd6);
                    }
                }
            }
            matrices.pop();
            matrices.pop();
            return;
        }
        if (!showDetail) {
            matrices.pop();
            return;
        }
        if (view!=null && t==1) {
            for (int i=0;i<Math.min(after,view.hands.length);i++) {
                int[] hand=watch==null?view.hands[i]:watch.hands[i];
                if (to==DEALER) {
                    if (hand.length>0) {
                        SeatCardGroup group=layoutSeatCards(to,i,after,viewerAngle,centerLayout,hand.length,true);
                        for (int j=0;j<group.cards.size();j++) {
                            CardSlot slot=group.cards.get(j);
                            int cardId=hand[hand.length-1-j];
                            matrices.push();
                            matrices.translate(slot.x,.975+slot.yOffset,slot.z);
                            matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)slot.yawRad));
                            matrices.scale((float)slot.scale,1f,(float)slot.scale);
                            m.card(game,cardId,0,0,0);
                            matrices.pop();
                        }
                    }
                } else {
                    boolean showFlatHand=hand.length>0 && (watch!=null
                            || (view.phase==CardRound.Phase.RESULT
                            && (game==CardRules.Game.TEXAS_HOLDEM || game==CardRules.Game.ZHA_JIN_HUA)
                            && hand[0]>=0));
                    if (showFlatHand) {
                        SeatCardGroup handGroup=layoutSeatCards(to,i,after,viewerAngle,centerLayout,hand.length,false);
                        for (int j=0;j<handGroup.cards.size();j++) {
                            CardSlot slot=handGroup.cards.get(j);
                            matrices.push();
                            matrices.translate(slot.x,.978+slot.yOffset,slot.z);
                            matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)slot.yawRad));
                            matrices.scale((float)slot.scale,1f,(float)slot.scale);
                            m.card(game,hand[j],0,0,0);
                            matrices.pop();
                        }
                    }
                }
            }
        }
        m.texture("grain");
        if (centerLayout.hasDeck) {
            double h=.005+Math.min(.18,remaining*.0013),y=to==DEALER?.961+.19*shoe+.004:.964;
            double dw=to==DEALER?.20:STACK_W,dd=to==DEALER?.27:STACK_D;
            matrices.push();
            matrices.translate(centerLayout.deckX,y,centerLayout.deckZ);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)centerLayout.deckYawRad));
            m.box(0,0,0,dw,h,dd,0xffefd6);
            m.texture(CardFaces.path(game,-1));
            m.top(0,h+.002,0,dw,dd,0xffffff);
            matrices.pop();
        }
        if (view!=null) {
            boolean texas=game==CardRules.Game.TEXAS_HOLDEM;
            int[] row=view.board;
            if (showOverlay && texas) {
                m.texture("grain");
                for (CardSlot slot:centerLayout.boardSlots) {
                    matrices.push();
                    matrices.translate(slot.x,.963,slot.z);
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)slot.yawRad));
                    matrices.scale((float)slot.scale,1f,(float)slot.scale);
                    m.top(0,0,0,WIDTH*1.04,DEPTH*1.04,BRASS);
                    m.top(0,.002,0,WIDTH,DEPTH,felt);
                    matrices.pop();
                }
            }
            if (!flyingBoard && (game==CardRules.Game.UNO || texas || landlord)) {
                for (int j=0;j<Math.min(row.length,centerLayout.boardSlots.size());j++) {
                    CardSlot slot=centerLayout.boardSlots.get(j);
                    matrices.push();
                    matrices.translate(slot.x,.975+slot.yOffset,slot.z);
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)slot.yawRad));
                    matrices.scale((float)slot.scale,1f,(float)slot.scale);
                    m.card(game,row[j],0,0,0);
                    matrices.pop();
                }
            }
            for (int j=0;(auction || age<14) && j<centerLayout.bottomSlots.size();j++) {
                CardSlot slot=centerLayout.bottomSlots.get(j);
                matrices.push();
                matrices.translate(slot.x,.97+slot.yOffset,slot.z);
                matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)slot.yawRad));
                m.texture(CardFaces.path(game,auction?-1:view.bottom[j]));
                m.top(0,0,0,STACK_W,STACK_D,0xffffff);
                matrices.pop();
            }
        }
        matrices.pop();
    }

    private static double mixAngle(double a,double b,double t) {
        double diff=(b-a)%(2.0D*Math.PI);
        if (diff>Math.PI) diff-=2.0D*Math.PI;
        if (diff<-Math.PI) diff+=2.0D*Math.PI;
        return a+diff*t;
    }

    private static int blend(int a,int b,double t) {
        int c=0;
        for (int shift=0;shift<24;shift+=8) c |= (int)mix(a>>shift&255,b>>shift&255,t)<<shift;
        return c;
    }

    static final class Mesh {
        final MatrixStack matrices;
        final VertexConsumerProvider buffers;
        final int light;
        VertexConsumer out;

        Mesh(MatrixStack matrices, VertexConsumerProvider buffers, int light) {
            this.matrices=matrices;
            this.buffers=buffers;
            this.light=light;
        }

        private static final java.util.Map<String, net.minecraft.util.Identifier> TEXTURES = new java.util.HashMap<>();
        String current;
        void texture(String path) {
            if (path.equals(current)) return;
            current=path;
            net.minecraft.util.Identifier id=TEXTURES.computeIfAbsent(path, key -> BallSportsMod.id("textures/card/"+key+".png"));
            out=buffers.getBuffer(path.equals("estate/lien")?RenderLayer.getEntityTranslucent(id):path.startsWith("poker/") || path.startsWith("uno/")
                    ?RenderLayer.getEntityCutout(id):RenderLayer.getEntityCutoutNoCull(id));
        }

        void textureId(net.minecraft.util.Identifier id) {
            String key = id.toString();
            if (key.equals(current)) return;
            current = key;
            out = buffers.getBuffer(RenderLayer.getEntityCutout(id));
        }

        void point(double x,double y,double z,int c,float u,float v,float nx,float ny,float nz) {
            MatrixStack.Entry entry=matrices.peek();
            // Sampled light of the table position only: a packed full-bright value washes the
            // faces out under Iris/Oculus and hides day-night and torch lighting.
            out.vertex(entry.getPositionMatrix(),(float)x,(float)y,(float)z).color(c>>16&255,c>>8&255,c&255,255)
                    .texture(u,v).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry,nx,ny,nz);
        }

        void band(double a,double b,double r,double s,double inner,double outer,double y,double h,int c) {
            double x=Math.sin(a)*r,z=-Math.cos(a)*r,u=Math.sin(b)*s,v=-Math.cos(b)*s;
            if (y!=h) {
                wall(x,z,u,v,y,h,c);
                if (outer>0) wall(u*(1-outer),v*(1-outer),x*(1-outer),z*(1-outer),y,h,c);
            }
            if (inner!=outer) {
                surface(x*(1-inner),h,z*(1-inner),c);
                surface(x*(1-outer),h,z*(1-outer),c);
                surface(u*(1-outer),h,v*(1-outer),c);
                surface(u*(1-inner),h,v*(1-inner),c);
            }
        }

        void surface(double x,double y,double z,int c) {
            point(x,y,z,c,(float)(.5+x/3),(float)(.5+z/3),0,y==.77?-1:1,0);
        }

        void chip(double x,double y,double z,int tint) {
            for (int k=0;k<12;k++) {
                double a=k*Math.PI/6,b=(k+1)*Math.PI/6;
                double l=x+.045*Math.sin(a),r=x+.045*Math.sin(b);
                double f=z+.045*Math.cos(a),g=z+.045*Math.cos(b);
                wall(l,f,r,g,y,y+.015,k%3==0?0xffefce:tint);
                surface(l,y+.015,f,tint);
                surface(r,y+.015,g,tint);
                surface(x,y+.015,z,tint);
                surface(x,y+.015,z,tint);
            }
        }

        void arc(double a,double b,double r,double s,double z,int c) {
            surface(Math.sin(a)*r,.963,z+Math.cos(a)*r,c);
            surface(Math.sin(b)*r,.963,z+Math.cos(b)*r,c);
            surface(Math.sin(b)*s,.963,z+Math.cos(b)*s,c);
            surface(Math.sin(a)*s,.963,z+Math.cos(a)*s,c);
        }

        void wall(double x,double z,double u,double v,double bottom,double top,int c) {
            double len=Math.hypot(u-x,v-z);
            float nx=(float)((v-z)/len), nz=(float)((x-u)/len);
            point(x,bottom,z,c,0,1,nx,0,nz);
            point(x,top,z,c,0,0,nx,0,nz);
            point(u,top,v,c,1,0,nx,0,nz);
            point(u,bottom,v,c,1,1,nx,0,nz);
        }

        void card(CardRules.Game game,int id,double x,double y,double z) {
            texture("grain");
            top(x,y-.001,z,WIDTH+.008,DEPTH+.008,0x28181a);
            texture(CardFaces.path(game,id));
            top(x,y,z,WIDTH,DEPTH,0xffffff);
        }

        void top(double x,double y,double z,double w,double d,int c) {
            point(x-w/2,y,z-d/2,c,0,0,0,1,0);
            point(x-w/2,y,z+d/2,c,0,1,0,1,0);
            point(x+w/2,y,z+d/2,c,1,1,0,1,0);
            point(x+w/2,y,z-d/2,c,1,0,0,1,0);
        }

        void box(double x,double y,double z,double w,double h,double d,int c) {
            box(x,y,z,w,h,d,c,true);
        }

        void box(double x,double y,double z,double w,double h,double d,int c,boolean drawTop) {
            if (drawTop) top(x,y+h,z,w,d,c);
            double l=x-w/2,r=x+w/2,f=z-d/2,b=z+d/2;
            wall(l,f,r,f,y,y+h,c);
            wall(r,f,r,b,y,y+h,c);
            wall(r,b,l,b,y,y+h,c);
            wall(l,b,l,f,y,y+h,c);
        }
    }
}
