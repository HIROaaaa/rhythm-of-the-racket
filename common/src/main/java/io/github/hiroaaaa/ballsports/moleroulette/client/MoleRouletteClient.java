package io.github.hiroaaaa.ballsports.moleroulette.client;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlock;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteNet;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRoulettePartBlock;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRole;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleViewSnapshot;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side state mirror, packet handling, anti-leak entity concealment lookup,
 * crosshair hole picking, and action screen control for Mole Roulette.
 */
public final class MoleRouletteClient {
    public static KeyBinding keyOpenMenu;

    private static final Map<BlockPos, MoleRouletteBlockEntity> TRACKED = new ConcurrentHashMap<BlockPos, MoleRouletteBlockEntity>();
    private static BlockPos activePos;
    private static BlockPos aimedPos;
    private static int aimedHole = -1;
    private static MolePhase lastPlayerPhase = MolePhase.WAITING;
    private static MoleRole lastPlayerRole = MoleRole.NONE;
    private static int lastRoundSeen = -1;

    private MoleRouletteClient() {
    }

    public static void register() {
        BallSportsServices.client().registerBlockEntityRenderer(
                () -> MoleRoulette.MACHINE_TYPE, MoleRouletteRenderer::new);

        BallSportsServices.client().registerS2C(MoleRouletteNet.S2C_SYNC, buf -> {
            final BlockPos pos = buf.readBlockPos();
            final boolean openScreenHint = buf.readBoolean();
            final MoleGameMode mode = MoleGameMode.byId(buf.readByte());
            final MolePhase phase = MolePhase.byId(buf.readByte());
            final int viewerSide = buf.readByte();
            final MoleRole viewerRole = MoleRole.byId(buf.readByte());
            final int attackerSide = buf.readByte();
            final int roundNumber = buf.readVarInt();
            final int remainingTicks = buf.readVarInt();
            final int[] hp = new int[]{buf.readByte(), buf.readByte()};
            final MoleItemType[][] items = new MoleItemType[2][];
            for (int s = 0; s < 2; s++) {
                int len = Math.max(0, Math.min(MoleRouletteEngine.MAX_ITEMS, buf.readByte()));
                items[s] = new MoleItemType[len];
                for (int i = 0; i < len; i++) {
                    MoleItemType t = MoleItemType.byId(buf.readByte());
                    items[s][i] = t != null ? t : MoleItemType.HEALING_CARROT;
                }
            }
            final boolean[] helmet = new boolean[]{buf.readBoolean(), buf.readBoolean()};
            final boolean heavyMallet = buf.readBoolean();
            final boolean subVisible = buf.readBoolean();
            final boolean subPublic = buf.readBoolean();
            final int blockedHole = buf.readByte();
            final int pendingBlockedHole = buf.readByte();
            final int excludedMask = buf.readByte();
            final int suspiciousMask = buf.readByte();
            final int hiddenHole = buf.readByte();
            final int pendingHideHole = buf.readByte();
            final int attackHole = buf.readByte();
            final int decoyRevealedHole = buf.readByte();
            final int lastDamage = buf.readByte();
            final int lastDamagedSide = buf.readByte();
            final boolean lastSubTrig = buf.readBoolean();
            final boolean lastHelmTrig = buf.readBoolean();
            final int winnerSide = buf.readByte();
            final AnimationVariant animVariant = AnimationVariant.byId(buf.readByte());
            final boolean hiderHidden = buf.readBoolean();
            final int entId0 = buf.readInt();
            final int entId1 = buf.readInt();
            final int hiderEntId = buf.readInt();
            final String name0 = buf.readString(64);
            final String name1 = buf.readString(64);

            final MoleViewSnapshot snap = new MoleViewSnapshot(
                    mode, phase, viewerSide, viewerRole, attackerSide, roundNumber, remainingTicks,
                    hp, items, helmet, heavyMallet, subVisible, subPublic,
                    blockedHole, pendingBlockedHole, excludedMask, suspiciousMask,
                    hiddenHole, pendingHideHole, attackHole, decoyRevealedHole,
                    lastDamage, lastDamagedSide, lastSubTrig, lastHelmTrig,
                    winnerSide, animVariant, hiderHidden,
                    new int[2][MoleRouletteGeometry.HOLE_COUNT],
                    new int[2][MoleRouletteGeometry.HOLE_COUNT],
                    -1, 0, 0
            );

            final MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) {
                    return;
                }
                BlockEntity be = LoadedBlocks.entity(mc.world, pos);
                if (be instanceof MoleRouletteBlockEntity) {
                    MoleRouletteBlockEntity m = (MoleRouletteBlockEntity) be;
                    m.applyClientSync(snap, name0, name1, entId0, entId1, hiderEntId);
                    if (phase.isRunning()) {
                        TRACKED.put(pos, m);
                    } else {
                        TRACKED.remove(pos);
                    }
                    if (viewerSide >= 0 && phase.isRunning()) {
                        activePos = pos;
                    } else if (pos.equals(activePos) && (!phase.isRunning() || viewerSide < 0)) {
                        activePos = null;
                    }
                    handleUiTransitions(mc, m, snap, openScreenHint);
                }
            });
        });

        BallSportsServices.client().registerS2C(MoleRouletteNet.S2C_EVENT, buf -> {
            final BlockPos pos = buf.readBlockPos();
            final int kindOrd = buf.readByte();
            final int side = buf.readByte();
            final int hole = buf.readByte();
            final int amount = buf.readByte();
            final AnimationVariant variant = AnimationVariant.byId(buf.readByte());
            final boolean subTrig = buf.readBoolean();
            final boolean helmTrig = buf.readBoolean();

            final MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) {
                    return;
                }
                MoleRouletteEngine.EventKind[] values = MoleRouletteEngine.EventKind.values();
                if (kindOrd < 0 || kindOrd >= values.length) {
                    return;
                }
                MoleRouletteEngine.EventKind kind = values[kindOrd];
                BlockEntity be = LoadedBlocks.entity(mc.world, pos);
                if (!(be instanceof MoleRouletteBlockEntity)) {
                    return;
                }
                MoleRouletteBlockEntity m = (MoleRouletteBlockEntity) be;
                int yawDeg = MoleRouletteBlock.facingToYawDegrees(m.facing());
                if (kind == MoleRouletteEngine.EventKind.RESOLVE_HIT) {
                    int targetId = side == 0 ? m.getClientSide0EntityId() : m.getClientSide1EntityId();
                    MoleRouletteClientAnimator.triggerResolve(pos, targetId, hole, true, subTrig, variant);
                    if (hole >= 0 && hole < MoleRouletteGeometry.HOLE_COUNT) {
                        double[] off = MoleRouletteGeometry.localToWorldCenterOffset(
                                MoleRouletteGeometry.holeLocalX(hole),
                                MoleRouletteGeometry.holeLocalZ(hole), yawDeg);
                        for (int i = 0; i < 6; i++) {
                            mc.world.addParticle(subTrig ? ParticleTypes.POOF : ParticleTypes.CRIT,
                                    pos.getX() + 0.5 + off[0], pos.getY() + MoleRouletteGeometry.DECK_Y + 0.45,
                                    pos.getZ() + 0.5 + off[1],
                                    (mc.world.random.nextDouble() - 0.5) * 0.2,
                                    0.10,
                                    (mc.world.random.nextDouble() - 0.5) * 0.2);
                        }
                    }
                } else if (kind == MoleRouletteEngine.EventKind.RESOLVE_MISS) {
                    int atkId = side == 0 ? m.getClientSide0EntityId() : m.getClientSide1EntityId();
                    MoleRouletteClientAnimator.triggerResolve(pos, atkId, hole, false, false, variant);
                } else if (kind == MoleRouletteEngine.EventKind.ITEM_DECOY_BELL && hole >= 0) {
                    double[] off = MoleRouletteGeometry.localToWorldCenterOffset(
                            MoleRouletteGeometry.holeLocalX(hole),
                            MoleRouletteGeometry.holeLocalZ(hole), yawDeg);
                    for (int i = 0; i < 8; i++) {
                        mc.world.addParticle(ParticleTypes.NOTE,
                                pos.getX() + 0.5 + off[0] + (mc.world.random.nextDouble() - 0.5) * 0.35,
                                pos.getY() + MoleRouletteGeometry.DECK_Y + 0.55,
                                pos.getZ() + 0.5 + off[1] + (mc.world.random.nextDouble() - 0.5) * 0.35,
                                i / 8.0, 0.0, 0.0);
                    }
                }
            });
        });
    }

    private static void handleUiTransitions(MinecraftClient mc, MoleRouletteBlockEntity m,
                                            MoleViewSnapshot snap, boolean openScreenHint) {
        if (snap.viewerSide < 0) {
            return;
        }
        boolean phaseChanged = (snap.phase != lastPlayerPhase)
                || (snap.viewerRole != lastPlayerRole)
                || (snap.roundNumber != lastRoundSeen);
        lastPlayerPhase = snap.phase;
        lastPlayerRole = snap.viewerRole;
        lastRoundSeen = snap.roundNumber;

        if (snap.phase == MolePhase.HIDE_PHASE && snap.viewerRole == MoleRole.HIDER) {
            if ((phaseChanged || openScreenHint) && !(mc.currentScreen instanceof MoleRouletteActionScreen)) {
                mc.setScreen(new MoleRouletteActionScreen(m.getPos()));
            }
        } else if (snap.phase == MolePhase.ATTACK_PHASE && snap.viewerRole == MoleRole.ATTACKER) {
            if (openScreenHint && !(mc.currentScreen instanceof MoleRouletteActionScreen)) {
                mc.setScreen(new MoleRouletteActionScreen(m.getPos()));
            } else if (phaseChanged && mc.currentScreen instanceof MoleRouletteActionScreen) {
                mc.setScreen(null);
            }
        } else if (snap.phase.isResolve() || snap.phase == MolePhase.MATCH_END || snap.phase == MolePhase.WAITING) {
            if (mc.currentScreen instanceof MoleRouletteActionScreen) {
                mc.setScreen(null);
            }
        }
    }

    public static void tick(MinecraftClient mc) {
        aimedPos = null;
        aimedHole = -1;
        if (mc == null || mc.world == null || mc.player == null) {
            return;
        }
        if (keyOpenMenu != null) {
            while (keyOpenMenu.wasPressed()) {
                MoleRouletteBlockEntity active = getActiveMachine(mc);
                if (active != null && mc.currentScreen == null) {
                    mc.setScreen(new MoleRouletteActionScreen(active.getPos()));
                }
            }
        }
        // Clean stale entries
        TRACKED.entrySet().removeIf(e -> e.getValue() == null || e.getValue().isRemoved()
                || e.getValue().getWorld() != mc.world || !e.getValue().isRunning());

        // Crosshair hole picking against center OR outer-ring part block.
        HitResult hit = mc.crosshairTarget;
        if (!(hit instanceof BlockHitResult)) {
            return;
        }
        BlockHitResult bhr = (BlockHitResult) hit;
        BlockPos bp = bhr.getBlockPos();
        BlockState st = LoadedBlocks.stateOrAir(mc.world, bp);
        BlockPos centerPos = null;
        if (st.isOf(MoleRoulette.MACHINE)) {
            centerPos = bp;
        } else if (st.isOf(MoleRoulette.MACHINE_PART)) {
            centerPos = MoleRoulettePartBlock.centerPosOf(bp, st);
        }
        if (centerPos == null) {
            return;
        }
        BlockEntity be = LoadedBlocks.entity(mc.world, centerPos);
        if (!(be instanceof MoleRouletteBlockEntity)) {
            return;
        }
        MoleRouletteBlockEntity m = (MoleRouletteBlockEntity) be;
        int yawDeg = MoleRouletteBlock.facingToYawDegrees(m.facing());
        Vec3d hp = bhr.getPos();
        double[] local = MoleRouletteGeometry.worldCenterOffsetToLocal(
                hp.x - (centerPos.getX() + 0.5),
                hp.z - (centerPos.getZ() + 0.5),
                yawDeg);
        int hole = MoleRouletteGeometry.pickHoleFromLocal(local[0], local[1]);
        if (hole >= 0) {
            aimedPos = centerPos;
            aimedHole = hole;
        }
    }

    public static boolean isEntityHidden(Entity entity) {
        if (entity == null) {
            return false;
        }
        int id = entity.getId();
        for (MoleRouletteBlockEntity m : TRACKED.values()) {
            if (m != null && !m.isRemoved() && m.isClientHiderConcealed() && m.getClientHiderEntityId() == id) {
                return true;
            }
        }
        return false;
    }

    public static boolean isInActiveMatch(MinecraftClient mc) {
        return getActiveMachine(mc) != null;
    }

    public static MoleRouletteBlockEntity getActiveMachine(MinecraftClient mc) {
        if (mc == null || mc.world == null || activePos == null) {
            return null;
        }
        BlockEntity be = LoadedBlocks.entity(mc.world, activePos);
        if (be instanceof MoleRouletteBlockEntity && ((MoleRouletteBlockEntity) be).isRunning()) {
            return (MoleRouletteBlockEntity) be;
        }
        return null;
    }

    public static MoleRouletteBlockEntity getHudMachine(MinecraftClient mc) {
        MoleRouletteBlockEntity active = getActiveMachine(mc);
        if (active != null) {
            return active;
        }
        if (mc == null || mc.world == null || mc.player == null) {
            return null;
        }
        double bestSq = 14.0 * 14.0;
        MoleRouletteBlockEntity best = null;
        Vec3d pp = mc.player.getPos();
        for (MoleRouletteBlockEntity m : TRACKED.values()) {
            if (m == null || m.isRemoved() || m.getWorld() != mc.world || !m.isRunning()) {
                continue;
            }
            double dSq = Vec3d.ofCenter(m.getPos()).squaredDistanceTo(pp);
            if (dSq <= bestSq) {
                bestSq = dSq;
                best = m;
            }
        }
        return best;
    }

    public static int getAimedHoleFor(BlockPos pos) {
        return aimedPos != null && aimedPos.equals(pos) ? aimedHole : -1;
    }

    public static boolean tryConsumeAttack(MinecraftClient mc) {
        return tryConsumeHoleStrike(mc);
    }

    public static boolean tryConsumeUse(MinecraftClient mc) {
        return tryConsumeHoleStrike(mc);
    }

    private static boolean tryConsumeHoleStrike(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.currentScreen != null) {
            return false;
        }
        MoleRouletteBlockEntity active = getActiveMachine(mc);
        if (active == null || active.getClientView() == null) {
            return false;
        }
        MoleViewSnapshot view = active.getClientView();
        if (view.phase != MolePhase.ATTACK_PHASE || view.viewerRole != MoleRole.ATTACKER) {
            return false;
        }
        if (aimedPos != null && aimedPos.equals(active.getPos()) && aimedHole >= 0) {
            if (!view.isHoleBlocked(aimedHole)) {
                sendAttackHole(active.getPos(), aimedHole);
                mc.player.swingHand(Hand.MAIN_HAND);
                return true;
            }
        }
        return false;
    }

    public static void sendSelectHide(BlockPos pos, int hole) {
        sendAction(pos, MoleRouletteNet.ACTION_SELECT_HIDE, hole, -1);
    }

    public static void sendConfirmHide(BlockPos pos, int hole) {
        sendAction(pos, MoleRouletteNet.ACTION_CONFIRM_HIDE, hole, -1);
    }

    public static void sendAttackHole(BlockPos pos, int hole) {
        sendAction(pos, MoleRouletteNet.ACTION_ATTACK_HOLE, hole, -1);
    }

    public static void sendUseItem(BlockPos pos, int slot, int targetHole) {
        sendAction(pos, MoleRouletteNet.ACTION_USE_ITEM, slot, targetHole);
    }

    public static void sendLeave(BlockPos pos) {
        sendAction(pos, MoleRouletteNet.ACTION_LEAVE, -1, -1);
    }

    private static void sendAction(BlockPos pos, byte action, int arg0, int arg1) {
        BallSportsServices.PLATFORM.sendToServer(MoleRouletteNet.C2S_ACTION, buf -> {
            buf.writeBlockPos(pos);
            buf.writeByte(action);
            buf.writeByte(arg0);
            buf.writeByte(arg1);
        });
    }

    public static void reset() {
        TRACKED.clear();
        activePos = null;
        aimedPos = null;
        aimedHole = -1;
        lastPlayerPhase = MolePhase.WAITING;
        lastPlayerRole = MoleRole.NONE;
        lastRoundSeen = -1;
        MoleRouletteClientAnimator.clear();
    }
}
