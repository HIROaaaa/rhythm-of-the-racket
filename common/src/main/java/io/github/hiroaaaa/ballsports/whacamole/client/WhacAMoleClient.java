package io.github.hiroaaaa.ballsports.whacamole.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMole;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMoleMachineBlock;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMoleMachineBlockEntity;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMoleNet;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleEngine;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleGeometry;
import io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.state.property.Properties;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Client bootstrap for Whac-A-Mole networking, BER registration, aim ring lookup,
 * and client-side particle/animation triggers.
 */
public final class WhacAMoleClient {
    private static final java.util.Set<BlockPos> TRACKED_RUNNING =
            java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<BlockPos, Boolean>());
    private static BlockPos aimedPos;
    private static int aimedHole = -1;

    private WhacAMoleClient() {
    }

    public static void register() {
        BallSportsServices.client().registerBlockEntityRenderer(
                () -> WhacAMole.MACHINE_TYPE, WhacAMoleMachineRenderer::new);

        BallSportsServices.client().registerS2C(WhacAMoleNet.S2C_SYNC, buf -> {
            final BlockPos pos = buf.readBlockPos();
            final boolean running = buf.readBoolean();
            final int modeId = buf.readByte();
            final int phaseId = buf.readByte();
            final int remTicks = buf.readVarInt();
            final int scoreA = buf.readVarInt();
            final int scoreB = buf.readVarInt();
            final int combo = buf.readVarInt();
            final int maxCombo = buf.readVarInt();
            final int resTicks = buf.readVarInt();
            final boolean fever = buf.readBoolean();
            final int maidEntId = buf.readInt();
            final int maidActId = buf.readByte();
            final int maidHole = buf.readByte();
            final int[] stages = new int[WhacAMoleEngine.GRID_SIZE];
            final int[] types = new int[WhacAMoleEngine.GRID_SIZE];
            final boolean[] helmets = new boolean[WhacAMoleEngine.GRID_SIZE];
            final int[] stateTicks = new int[WhacAMoleEngine.GRID_SIZE];
            final int[] stayTicks = new int[WhacAMoleEngine.GRID_SIZE];
            final int[] flyTicks = new int[WhacAMoleEngine.GRID_SIZE];
            for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
                stages[i] = buf.readByte();
                types[i] = buf.readByte();
                helmets[i] = buf.readBoolean();
                stateTicks[i] = buf.readByte();
                stayTicks[i] = buf.readByte();
                flyTicks[i] = buf.readByte();
            }
            final MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) {
                    return;
                }
                if (running) {
                    TRACKED_RUNNING.add(pos.toImmutable());
                } else {
                    TRACKED_RUNNING.remove(pos);
                }
                BlockEntity be = LoadedBlocks.entity(mc.world, pos);
                if (be instanceof WhacAMoleMachineBlockEntity) {
                    ((WhacAMoleMachineBlockEntity) be).applyClientSync(
                            running, modeId, phaseId, remTicks, scoreA, scoreB,
                            combo, maxCombo, resTicks, fever, maidEntId, maidActId, maidHole,
                            stages, types, helmets, stateTicks, stayTicks, flyTicks);
                }
            });
        });

        BallSportsServices.client().registerS2C(WhacAMoleNet.S2C_HIT_FX, buf -> {
            final BlockPos pos = buf.readBlockPos();
            final int hole = buf.readByte();
            final int outcomeOrd = buf.readByte();
            buf.readVarInt(); // delta
            buf.readVarInt(); // combo
            final int attackerId = buf.readInt();
            final MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) {
                    return;
                }
                Entity attacker = mc.world.getEntityById(attackerId);
                if (attacker != null) {
                    WhacAMoleClientAnimator.triggerPlayerSwing(attacker.getUuid());
                }
                if (outcomeOrd == WhacAMoleEngine.HitOutcome.HIT_BOMB.ordinal() && attacker != null) {
                    for (int i = 0; i < 6; i++) {
                        double a = (Math.PI * 2.0 * i) / 6.0;
                        mc.world.addParticle(ParticleTypes.SMOKE,
                                attacker.getX() + Math.cos(a) * 0.35,
                                attacker.getY() + attacker.getHeight() + 0.15,
                                attacker.getZ() + Math.sin(a) * 0.35,
                                0.0, 0.03, 0.0);
                    }
                }
                if (mc.player != null && attackerId == mc.player.getId()
                        && outcomeOrd != WhacAMoleEngine.HitOutcome.MISS.ordinal()) {
                    BlockEntity be = LoadedBlocks.entity(mc.world, pos);
                    if (be instanceof WhacAMoleMachineBlockEntity && hole >= 0 && hole < 9) {
                        WhacAMoleMachineBlockEntity m = (WhacAMoleMachineBlockEntity) be;
                        double[] off = WhacAMoleGeometry.localToWorldOffset(
                                WhacAMoleGeometry.holeLocalX(hole),
                                WhacAMoleGeometry.holeLocalZ(hole),
                                WhacAMoleMachineBlock.facingToYawDegrees(m.facing()));
                        mc.world.addParticle(ParticleTypes.CRIT,
                                pos.getX() + off[0], pos.getY() + WhacAMoleGeometry.DECK_Y + 0.25,
                                pos.getZ() + off[1], 0.0, 0.12, 0.0);
                    }
                }
            });
        });

        BallSportsServices.client().registerS2C(WhacAMoleNet.S2C_MAID_POSE, buf -> {
            final int entId = buf.readInt();
            final int actId = buf.readByte();
            final int targetHole = buf.readByte();
            final int durTicks = buf.readVarInt();
            final BlockPos machinePos = buf.readBlockPos();
            final MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) {
                    return;
                }
                WhacAMoleClientAnimator.applyMaidPacket(entId, actId, targetHole, durTicks, machinePos);
            });
        });
    }

    public static void tick(MinecraftClient mc) {
        aimedPos = null;
        aimedHole = -1;
        if (mc == null || mc.world == null || mc.player == null) {
            return;
        }
        boolean holdingHammer = ToyHammerItem.isToyHammer(mc.player.getMainHandStack())
                || ToyHammerItem.isToyHammer(mc.player.getOffHandStack());
        HitResult hit = mc.crosshairTarget;
        if (!(hit instanceof BlockHitResult)) {
            return;
        }
        BlockHitResult bhr = (BlockHitResult) hit;
        BlockPos bp = bhr.getBlockPos();
        if (!LoadedBlocks.stateOrAir(mc.world, bp).isOf(WhacAMole.MACHINE)) {
            return;
        }
        BlockEntity be = LoadedBlocks.entity(mc.world, bp);
        if (!(be instanceof WhacAMoleMachineBlockEntity)) {
            return;
        }
        WhacAMoleMachineBlockEntity machine = (WhacAMoleMachineBlockEntity) be;
        if (!holdingHammer && !machine.isRunning()) {
            return;
        }
        int yawDeg = WhacAMoleMachineBlock.facingToYawDegrees(
                LoadedBlocks.stateOrAir(mc.world, bp).get(Properties.HORIZONTAL_FACING));
        Vec3d hp = bhr.getPos();
        double[] local = WhacAMoleGeometry.worldOffsetToLocal(hp.x - bp.getX(), hp.z - bp.getZ(), yawDeg);
        int hole = WhacAMoleGeometry.pickHoleFromLocal(local[0], local[1]);
        if (hole < 0) {
            hole = WhacAMoleGeometry.nearestHoleInDeck(local[0], local[1]);
        }
        if (hole >= 0) {
            aimedPos = bp;
            aimedHole = hole;
        }
    }

    public static int getAimedHoleFor(BlockPos pos) {
        if (aimedPos != null && aimedPos.equals(pos)) {
            return aimedHole;
        }
        return -1;
    }

    /** True while actively playing or holding a toy hammer next to a running Whac-A-Mole machine. */
    public static boolean isPlaying(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null || TRACKED_RUNNING.isEmpty()) {
            return false;
        }
        if (aimedPos != null && isRunningLoaded(mc, aimedPos)) {
            return true;
        }
        boolean holdingHammer = ToyHammerItem.isToyHammer(mc.player.getMainHandStack())
                || ToyHammerItem.isToyHammer(mc.player.getOffHandStack());
        if (!holdingHammer) {
            return false;
        }
        double maxDistSq = 6.5D * 6.5D;
        Vec3d pp = mc.player.getPos();
        for (BlockPos pos : TRACKED_RUNNING) {
            if (!isRunningLoaded(mc, pos)) {
                TRACKED_RUNNING.remove(pos);
                continue;
            }
            if (Vec3d.ofCenter(pos).squaredDistanceTo(pp) <= maxDistSq) {
                return true;
            }
        }
        return false;
    }

    private static boolean isRunningLoaded(MinecraftClient mc, BlockPos pos) {
        if (mc.world == null || !mc.world.isChunkLoaded(pos)) {
            return false;
        }
        BlockEntity be = LoadedBlocks.entity(mc.world, pos);
        return be instanceof WhacAMoleMachineBlockEntity && !be.isRemoved()
                && ((WhacAMoleMachineBlockEntity) be).isRunning();
    }

    public static void reset() {
        TRACKED_RUNNING.clear();
        aimedPos = null;
        aimedHole = -1;
        WhacAMoleClientAnimator.clear();
    }
}
