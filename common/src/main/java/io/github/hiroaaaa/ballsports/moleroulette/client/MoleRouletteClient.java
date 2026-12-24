package io.github.hiroaaaa.ballsports.moleroulette.client;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlock;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteNet;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRoulettePartBlock;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleFlight;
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
import org.lwjgl.glfw.GLFW;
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
 * crosshair hole picking, and direct controls for Mole Roulette.
 */
public final class MoleRouletteClient {
    private static int selection = -1;
    private static int walkedHole = -1;
    private static boolean useHeld;
    private static boolean spectatorCinematic = false;
    private static BlockPos spectatingPos = null;
    private static double spectatorOrbitYaw = 0.0;
    private static int lastReportedAimHole = -1;
    private static final Map<BlockPos, Integer> REPORTED_TAILS = new ConcurrentHashMap<BlockPos, Integer>();

    public static boolean isSpectatorCinematic() {
        return spectatorCinematic;
    }

    public static void setSpectatorCinematic(boolean enabled) {
        spectatorCinematic = enabled;
    }

    public static boolean isSpectating() {
        return spectatingPos != null;
    }

    public static boolean isSpectatingMachine(BlockPos pos) {
        return pos != null && pos.equals(spectatingPos);
    }

    public static double getSpectatorOrbitYaw() {
        return spectatorOrbitYaw;
    }

    public static void onSpectatorOrbitKeys(boolean left, boolean right) {
        if (left && !right) {
            spectatorOrbitYaw -= 2.2;
        } else if (right && !left) {
            spectatorOrbitYaw += 2.2;
        }
    }

    public static void onSpectatorMouseDelta(double deltaX) {
        spectatorOrbitYaw += deltaX * 0.28;
    }

    public static boolean isSpectatingMachineOf(Entity entity) {
        if (spectatingPos == null || entity == null) return false;
        MoleRouletteBlockEntity m = participant(entity);
        return m != null && spectatingPos.equals(m.getPos())
                && m.getClientView() != null && m.getClientView().isSpectator;
    }

    /** Pure client-only glowing outline for concealed basement hider, strictly visible to spectators only. */
    public static boolean shouldShowSpectatorGlow(Entity entity) {
        if (spectatingPos == null || entity == null) return false;
        MoleRouletteBlockEntity m = participant(entity);
        if (m == null || !spectatingPos.equals(m.getPos())) return false;
        MoleViewSnapshot v = m.getClientView();
        return v != null && v.isSpectator && v.viewerSide < 0
                && m.isClientHiderConcealed() && m.getClientHiderEntityId() == entity.getId();
    }

    // Invalidate observations when a pack reload or costume change replaces the model.
    private static final Map<Entity, Boolean> TAILS = new java.util.WeakHashMap<>();
    private static final Map<Entity, java.lang.ref.WeakReference<Object>> MODELS = new java.util.WeakHashMap<>();

    public static boolean needsTailObservation(Entity entity, Object model) {
        if (participant(entity) == null) return false;
        java.lang.ref.WeakReference<Object> previous = MODELS.get(entity);
        return previous == null || previous.get() != model;
    }

    public static void observeTail(Entity entity, Object model, java.util.Collection<String> bones) {
        MODELS.put(entity, new java.lang.ref.WeakReference<>(model));
        TAILS.put(entity, io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAnimHook.hasTailBone(bones));
    }

    private static final Map<BlockPos, MoleRouletteBlockEntity> TRACKED = new ConcurrentHashMap<BlockPos, MoleRouletteBlockEntity>();
    private static BlockPos activePos;
    private static BlockPos aimedPos;
    private static int aimedHole = -1;
    private static MolePhase lastPlayerPhase = MolePhase.WAITING;
    private static MoleRole lastPlayerRole = MoleRole.NONE;
    private static int lastRoundSeen = -1;

    private MoleRouletteClient() {
    }

    public interface Voice {
        boolean play(Entity actor, net.minecraft.sound.SoundEvent sound, float volume);
    }

    public static Voice voice = (actor,sound,volume) -> false;
    private static final java.util.List<java.util.function.BooleanSupplier> itemSounds = new java.util.ArrayList<>();

    private static void play(MinecraftClient mc, Vec3d at, int actor, MoleRouletteSfx.Cue cue) {
        net.minecraft.util.Identifier key = net.minecraft.util.Identifier.tryParse(cue.sound);
        if (key == null) return;
        if ("touhou_little_maid".equals(key.getNamespace())) {
            Entity entity = actor >= 0 ? mc.world.getEntityById(actor) : null;
            if (entity != null && entity.isSilent()) return;
            net.minecraft.sound.SoundEvent sound = net.minecraft.registry.Registries.SOUND_EVENT.containsId(key)
                    ? net.minecraft.registry.Registries.SOUND_EVENT.get(key) : null;
            if (sound != null && voice.play(entity, sound, cue.volume)) return;
            // Quiet comedy fallback when TLM is absent or cannot supply a voice pack entry.
            float pitch = key.getPath().endsWith("hurt") ? 1.25F : 1.48F;
            mc.world.playSound(at.x, at.y, at.z, net.minecraft.sound.SoundEvents.ENTITY_RABBIT_HURT,
                    net.minecraft.sound.SoundCategory.BLOCKS, Math.min(0.28F, cue.volume * 0.5F), pitch, false);
            return;
        }
        if (!net.minecraft.registry.Registries.SOUND_EVENT.containsId(key)) return;
        net.minecraft.sound.SoundEvent sound = net.minecraft.registry.Registries.SOUND_EVENT.get(key);
        if (sound == null) return;
        mc.world.playSound(at.x, at.y, at.z, sound, net.minecraft.sound.SoundCategory.BLOCKS,
                cue.volume, cue.pitch, false);
    }

    private static Vec3d cuePosition(BlockPos pos, int hole, int facing) {
        double[] h = hole < 0 ? new double[2] : MoleRouletteGeometry.holeOffset(hole,facing);
        return Vec3d.ofBottomCenter(pos).add(h[0],3.25,h[1]);
    }

    public static void register() {
        io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.clientHidden = MoleRouletteClient::isEntityHidden;
        io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.clientPerforming =
                entity -> participant(entity) != null;
        BallSportsServices.client().registerBlockEntityRenderer(
                () -> MoleRoulette.MACHINE_TYPE, MoleRouletteRenderer::new);

        BallSportsServices.client().registerS2C(MoleRouletteNet.S2C_SYNC, buf -> {
            final BlockPos pos = buf.readBlockPos();
            final boolean faceIntoWall = buf.readBoolean();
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
                int len = Math.max(0, Math.min(MoleRouletteEngine.MAX_HELD_ITEMS, buf.readByte()));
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
            final float windup = buf.readFloat();
            final MoleAiDifficulty aiDifficulty = MoleAiDifficulty.byId(buf.readByte());
            final MoleFlight flight = MoleRouletteNet.readFlight(buf, faceIntoWall);
            final MoleAiDifficulty diff0 = buf.readableBytes() >= 2 ? MoleAiDifficulty.byId(buf.readByte()) : aiDifficulty;
            final MoleAiDifficulty diff1 = buf.readableBytes() >= 1 ? MoleAiDifficulty.byId(buf.readByte()) : aiDifficulty;
            final int[] preHp = buf.readableBytes() >= 2 ? new int[]{buf.readByte(), buf.readByte()} : new int[]{hp[0], hp[1]};
            final int hpRevealTick = buf.readableBytes() >= 1 ? buf.readVarInt() : 0;
            final int maxHp = buf.readableBytes() >= 1 ? buf.readByte() : MoleRouletteEngine.DEFAULT_MAX_HP;
            final int supplyCount = buf.readableBytes() >= 1 ? buf.readByte() : MoleRouletteEngine.DEFAULT_SUPPLY_COUNT;
            final boolean isSpec = buf.readableBytes() >= 1 && buf.readBoolean();
            final int attackerAimHole = buf.readableBytes() >= 1 ? buf.readByte() : -1;
            final boolean hiderLocked = buf.readableBytes() >= 1 && buf.readBoolean();
            final int decoyHoleVisible = buf.readableBytes() >= 1 ? buf.readByte() : decoyRevealedHole;
            final boolean thornVisible = buf.readableBytes() >= 1 && buf.readBoolean();
            final boolean lastThornTrig = buf.readableBytes() >= 1 && buf.readBoolean();
            final boolean attackerDiceBonus = buf.readableBytes() >= 1 && buf.readBoolean();
            final boolean attackerTailSlam = buf.readableBytes() >= 1 && buf.readBoolean();
            final int resolveElapsed = buf.readableBytes() >= 1 ? buf.readVarInt() : 0;

            final MoleViewSnapshot snap = new MoleViewSnapshot(
                    mode, phase, viewerSide, viewerRole, attackerSide, roundNumber, remainingTicks,
                    hp, items, helmet, heavyMallet, subVisible, subPublic,
                    blockedHole, pendingBlockedHole, excludedMask, suspiciousMask,
                    hiddenHole, pendingHideHole, attackHole, decoyRevealedHole,
                    lastDamage, lastDamagedSide, lastSubTrig, lastHelmTrig,
                    winnerSide, animVariant, hiderHidden,
                    new int[2][MoleRouletteGeometry.HOLE_COUNT],
                    new int[2][MoleRouletteGeometry.HOLE_COUNT],
                    -1, 0, 0, aiDifficulty, faceIntoWall,
                    preHp, hpRevealTick, maxHp, supplyCount,
                    isSpec, attackerAimHole, hiderLocked, decoyHoleVisible,
                    thornVisible, lastThornTrig, attackerDiceBonus, attackerTailSlam, resolveElapsed
            );

            final MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) {
                    return;
                }
                BlockEntity be = LoadedBlocks.entity(mc.world, pos);
                if (be instanceof MoleRouletteBlockEntity) {
                    MoleRouletteBlockEntity m = (MoleRouletteBlockEntity) be;
                    MoleRouletteBlockEntity old = TRACKED.get(pos);
                    if (old != null) unindex(old);
                    m.applyClientSync(snap, name0, name1, entId0, entId1, hiderEntId, diff0, diff1);
                    if (phase.isResolve() || phase == MolePhase.MATCH_END) {
                        boolean victim0 = phase == MolePhase.MATCH_END ? winnerSide == 1 : lastDamagedSide == 0;
                        MoleRouletteClientAnimator.triggerResolve(pos, victim0 ? entId1 : entId0, victim0 ? entId0 : entId1,
                                attackHole, hiddenHole, MoleRouletteBlock.facingToYawDegrees(m.facing()), roundNumber,
                                phase == MolePhase.RESOLVE_HIT, lastSubTrig, animVariant,
                                hp[0] == 0 || hp[1] == 0, remainingTicks, flight, windup, heavyMallet,
                                phase == MolePhase.MATCH_END, lastHelmTrig, attackerTailSlam);
                    } else {
                        if (MoleRouletteClientAnimator.getMachineAnim(pos) != null) MoleRouletteClientAnimator.stop(pos);
                    }
                    if (phase.isRunning()) {
                        TRACKED.put(pos, m);
                        if (entId0 >= 0) PLAYERS.put(entId0, m);
                        if (entId1 >= 0) PLAYERS.put(entId1, m);
                        if (phase == MolePhase.SUPPLY) {
                            REPORTED_TAILS.remove(pos);
                        }
                    } else {
                        TRACKED.remove(pos);
                        REPORTED_TAILS.remove(pos);
                    }
                    if (viewerSide >= 0 && phase.isRunning()) {
                        activePos = pos;
                        if (pos.equals(spectatingPos)) spectatingPos = null;
                    } else if (pos.equals(activePos) && (!phase.isRunning() || viewerSide < 0)) {
                        activePos = null;
                    }
                    if (isSpec && viewerSide < 0 && phase.isRunning()) {
                        if (!pos.equals(spectatingPos)) {
                            spectatorOrbitYaw = 0.0;
                        }
                        spectatingPos = pos;
                    } else if (pos.equals(spectatingPos) && (!isSpec || !phase.isRunning())) {
                        spectatingPos = null;
                    }
                    if (viewerSide >= 0) {
                        updateTurn(snap);
                        if (phase == MolePhase.HIDE_PHASE && selection >= 0 && snap.isHoleBlocked(selection)) {
                            for (int step = 1; step < MoleRouletteGeometry.HOLE_COUNT; step++) {
                                int alt = (selection + step) % MoleRouletteGeometry.HOLE_COUNT;
                                if (!snap.isHoleBlocked(alt)) {
                                    selection = alt;
                                    sendSelectHide(pos, alt);
                                    break;
                                }
                            }
                        }
                    }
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
                MoleRouletteSfx item = new MoleRouletteSfx(kind);
                long started = mc.world.getTime();
                Vec3d source = cuePosition(pos,hole,yawDeg);
                itemSounds.add(() -> m.isRemoved() || m.getWorld() != mc.world
                        || item.advance((int)(mc.world.getTime()-started),cue -> play(mc,source,-1,cue)));
                if (kind == MoleRouletteEngine.EventKind.ITEM_DECOY_BELL && hole >= 0) {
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

        BallSportsServices.client().registerS2C(MoleRouletteNet.S2C_SETTINGS, buf -> {
            final BlockPos pos = buf.readBlockPos();
            final boolean openScreen = buf.readBoolean();
            final MoleGameMode mode = MoleGameMode.byId(buf.readByte());
            final MolePhase phase = MolePhase.byId(buf.readByte());
            final int roundNumber = buf.readVarInt();
            final int hp0 = buf.readByte();
            final int hp1 = buf.readByte();
            final MoleAiDifficulty diff0 = MoleAiDifficulty.byId(buf.readByte());
            final MoleAiDifficulty diff1 = MoleAiDifficulty.byId(buf.readByte());
            final String s0Name = buf.readString(64);
            final String s1Name = buf.readString(64);
            final byte s0Kind = buf.readByte();
            final byte s1Kind = buf.readByte();
            final java.util.UUID s0Uuid = buf.readBoolean() ? buf.readUuid() : null;
            final java.util.UUID s1Uuid = buf.readBoolean() ? buf.readUuid() : null;
            final boolean canForceEnd = buf.readBoolean();
            final boolean canEditMode = buf.readBoolean();
            final boolean canEditDifficulty = buf.readBoolean();
            final boolean canManageSeats = buf.readBoolean();
            final boolean canStart = buf.readBoolean();
            final int count = Math.max(0, Math.min(64, buf.readVarInt()));
            final java.util.List<MoleRouletteSettingsScreen.MaidOption> maids =
                    new java.util.ArrayList<MoleRouletteSettingsScreen.MaidOption>(count);
            for (int i = 0; i < count; i++) {
                maids.add(new MoleRouletteSettingsScreen.MaidOption(
                        buf.readUuid(), buf.readString(64), buf.readBoolean()));
            }
            final int maxHp = buf.readableBytes() >= 1 ? buf.readByte() : MoleRouletteEngine.DEFAULT_MAX_HP;
            final int supplyCount = buf.readableBytes() >= 1 ? buf.readByte() : MoleRouletteEngine.DEFAULT_SUPPLY_COUNT;
            final MoleRouletteSettingsScreen.SettingsSnapshot snap =
                    new MoleRouletteSettingsScreen.SettingsSnapshot(
                            pos, mode, phase, roundNumber, hp0, hp1, diff0, diff1,
                            s0Name, s1Name, s0Kind, s1Kind, s0Uuid, s1Uuid,
                            canForceEnd, canEditMode, canEditDifficulty, canManageSeats, canStart, maids,
                            maxHp, supplyCount);
            final MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.currentScreen instanceof MoleRouletteSettingsScreen) {
                    MoleRouletteSettingsScreen sc = (MoleRouletteSettingsScreen) mc.currentScreen;
                    if (sc.matchesPos(pos)) {
                        sc.applySnapshot(snap);
                        return;
                    }
                }
                if (openScreen) {
                    mc.setScreen(new MoleRouletteSettingsScreen(snap));
                }
            });
        });
    }

    private static void updateTurn(MoleViewSnapshot v) {
        if (v.phase == lastPlayerPhase && v.viewerRole == lastPlayerRole && v.roundNumber == lastRoundSeen) return;
        lastPlayerPhase = v.phase;
        lastPlayerRole = v.viewerRole;
        lastRoundSeen = v.roundNumber;
        selection = -1;
        if (v.phase == MolePhase.HIDE_PHASE && v.viewerRole == MoleRole.HIDER) {
            walkedHole = -1;
            selection = v.pendingHideHole;
        }
    }

    public static boolean onKey(MinecraftClient mc, int key, int action) {
        MoleRouletteBlockEntity m = getActiveMachine(mc);
        if (mc.currentScreen != null || m == null) return false;
        MoleViewSnapshot v = m.getClientView();
        boolean press = action == GLFW.GLFW_PRESS;
        if (key == GLFW.GLFW_KEY_ENTER && mc.options.sneakKey.isPressed()) {
            if (press) sendLeave(m.getPos());
            return true;
        }
        boolean hide = v.viewerRole == MoleRole.HIDER && v.phase == MolePhase.HIDE_PHASE;
        if (!hide && !(v.viewerRole == MoleRole.ATTACKER && v.phase == MolePhase.ATTACK_PHASE)) return false;
        int hole = key - GLFW.GLFW_KEY_1;
        if (hide && hole >= 0 && hole < 3) {
            if (press && !v.isHoleBlocked(hole)) {
                selection = hole;
                sendSelectHide(m.getPos(), hole);
            }
        }
        // Observe shortcuts without swallowing vanilla jump or remapped movement keys.
        if (hide && key == GLFW.GLFW_KEY_SPACE && press && selection >= 0) sendConfirmHide(m.getPos(), selection);
        return false;
    }

    public static MoleRouletteBlockEntity getCameraMachine(MinecraftClient mc) {
        MoleRouletteBlockEntity active = getActiveMachine(mc);
        if (active != null) {
            return active;
        }
        if (spectatingPos != null && mc != null && mc.world != null) {
            BlockEntity be = LoadedBlocks.entity(mc.world, spectatingPos);
            if (be instanceof MoleRouletteBlockEntity && !be.isRemoved() && ((MoleRouletteBlockEntity) be).isRunning()) {
                return (MoleRouletteBlockEntity) be;
            }
            spectatingPos = null;
        }
        if (spectatorCinematic) {
            return getHudMachine(mc);
        }
        return null;
    }

    public static boolean freeMovement(MinecraftClient mc) {
        MoleRouletteBlockEntity active = getActiveMachine(mc);
        return active != null && active.getClientView() != null && active.getClientView().phase.isHiderConcealed();
    }

    public static boolean externalCamera() {
        if (spectatingPos != null) {
            return true;
        }
        if (!MoleRouletteClientAnimator.hasActiveMatch()) return false;
        MoleRouletteBlockEntity m = getCameraMachine(MinecraftClient.getInstance());
        return m != null && m.getClientView() != null
                && m.getClientView().phase.usesCinematicCamera()
                && MoleRouletteClientAnimator.getMachineAnim(m.getPos()) != null;
    }

    public static void tick(MinecraftClient mc) {
        aimedPos = null;
        aimedHole = -1;
        if (mc == null || mc.world == null || mc.player == null) {
            return;
        }
        if (!mc.options.useKey.isPressed()) useHeld = false;
        // Shift exits Spectator Mode cleanly (checked directly on sneakKey since KeyboardInput zeroes input.sneaking).
        if (spectatingPos != null) {
            BlockEntity sbe = LoadedBlocks.entity(mc.world, spectatingPos);
            boolean valid = sbe instanceof MoleRouletteBlockEntity && !sbe.isRemoved()
                    && ((MoleRouletteBlockEntity) sbe).isRunning()
                    && mc.player.squaredDistanceTo(Vec3d.ofCenter(spectatingPos)) <= MoleRouletteBlockEntity.SPECTATOR_MAX_DIST_SQ;
            if (!valid || (mc.currentScreen == null && mc.options.sneakKey.isPressed())) {
                BlockPos leave = spectatingPos;
                spectatingPos = null;
                sendAction(leave, MoleRouletteNet.ACTION_LEAVE_SPECTATE, 0, 0);
            }
        }
        // Clean stale entries
        TRACKED.entrySet().removeIf(e -> {
            MoleRouletteBlockEntity machine = e.getValue();
            if (!machine.isRemoved() && machine.getWorld() == mc.world && machine.isRunning()) return false;
            unindex(machine);
            MoleRouletteClientAnimator.stop(e.getKey());
            if (e.getKey().equals(activePos)) activePos = null;
            if (e.getKey().equals(spectatingPos)) spectatingPos = null;
            return true;
        });

        itemSounds.removeIf(java.util.function.BooleanSupplier::getAsBoolean);
        for (BlockPos pos : TRACKED.keySet()) {
            MoleRouletteClientAnimator.ResolveAnim anim = MoleRouletteClientAnimator.getMachineAnim(pos);
            if (anim == null) continue;
            anim.sfx.advance((int)anim.tick(),cue -> {
                Vec3d at = cuePosition(pos,anim.finale ? -1 : anim.resolveTargetHole,anim.facing);
                if (anim.flight != null && cue.tick >= anim.flight.impact) {
                    double[] p = anim.flight.at(cue.tick);
                    at = Vec3d.ofBottomCenter(pos).add(p[0],p[1]+.5,p[2]);
                } else if (anim.isTailPull() && cue.tick >= io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.SPIN) {
                    double[] p = MoleRouletteGeometry.foxPullPos(anim.resolveTargetHole, anim.facing, cue.tick);
                    at = Vec3d.ofBottomCenter(pos).add(p[0], p[1] + .5, p[2]);
                } else if (anim.flight != null && !anim.isHit && cue.tick >= io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.EMERGE)
                    at = cuePosition(pos,anim.resolveRealHole,anim.facing);
                play(mc,at,anim.entityId,cue);
            });
        }
        // Report real tail-bone presence independently for BOTH sides (supports PvM and dual-Wine-Fox MvM!).
        for (Map.Entry<BlockPos, MoleRouletteBlockEntity> entry : TRACKED.entrySet()) {
            BlockPos mPos = entry.getKey();
            MoleRouletteBlockEntity machine = entry.getValue();
            if (machine == null || machine.getClientView() == null || !machine.getClientView().phase.isHiderConcealed()) {
                continue;
            }
            if (mc.player.squaredDistanceTo(Vec3d.ofCenter(mPos)) > 64.0) {
                continue;
            }
            int mask = REPORTED_TAILS.getOrDefault(mPos, 0);
            for (int side = 0; side <= 1; side++) {
                int bit = 1 << side;
                int entityId = side == 0 ? machine.getClientSide0EntityId() : machine.getClientSide1EntityId();
                if ((mask & bit) != 0 || entityId < 0) continue;
                Entity ent = mc.world.getEntityById(entityId);
                Boolean hasTail = ent != null ? TAILS.get(ent) : null;
                if (hasTail != null) {
                    mask |= bit;
                    REPORTED_TAILS.put(mPos, mask);
                    sendAction(mPos, MoleRouletteNet.ACTION_TAIL, side, hasTail ? 1 : 0);
                }
            }
        }
        MoleRouletteBlockEntity active = getActiveMachine(mc);
        if (active != null && active.getClientView().viewerRole == MoleRole.HIDER) {
            MoleViewSnapshot v = active.getClientView();
            if (v.phase == MolePhase.HIDE_PHASE) {
                Vec3d offset = mc.player.getPos().subtract(Vec3d.ofCenter(active.getPos()));
                double[] local = MoleRouletteGeometry.worldCenterOffsetToLocal(offset.x, offset.z,
                        MoleRouletteBlock.facingToYawDegrees(active.facing()));
                int h = MoleRouletteGeometry.pickHoleFromLocal(local[0], local[1]);
                if (h != walkedHole && h >= 0 && !v.isHoleBlocked(h)) {
                    selection = h;
                    sendSelectHide(active.getPos(), h);
                }
                walkedHole = h;
            }
            return;
        }
        if (active != null) {
            if (active.getClientView().phase == MolePhase.ATTACK_PHASE) {
                aimedPos = active.getPos();
                aimedHole = MoleRouletteBlock.aimedHole(mc.player, active, false);
                if (aimedHole != lastReportedAimHole) {
                    lastReportedAimHole = aimedHole;
                    sendAction(active.getPos(), MoleRouletteNet.ACTION_AIM_HOLE, aimedHole, 0);
                }
            } else {
                lastReportedAimHole = -1;
            }
            return;
        }
        lastReportedAimHole = -1;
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
        int hole = MoleRouletteBlock.aimedHole(mc.player, m, false);
        if (hole >= 0) {
            aimedPos = centerPos;
            aimedHole = hole;
        }
    }

    private static final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<MoleRouletteBlockEntity> PLAYERS =
            new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();

    private static MoleRouletteBlockEntity participant(Entity entity) {
        if (PLAYERS.isEmpty() || entity == null) return null;
        MoleRouletteBlockEntity m = PLAYERS.get(entity.getId());
        return m != null && !m.isRemoved() && m.getWorld() == entity.getWorld() && m.isRunning() ? m : null;
    }

    private static void unindex(MoleRouletteBlockEntity m) {
        PLAYERS.remove(m.getClientSide0EntityId(), m);
        PLAYERS.remove(m.getClientSide1EntityId(), m);
    }

    public static boolean isEntityHidden(Entity entity) {
        MoleRouletteBlockEntity m = participant(entity);
        return m != null && m.isClientHiderConcealed() && m.getClientHiderEntityId() == entity.getId();
    }

    public static boolean isTrackedParticipant(Entity entity) {
        return participant(entity) != null;
    }

    public static boolean isInActiveMatch(MinecraftClient mc) {
        return getActiveMachine(mc) != null;
    }

    public static MoleRouletteBlockEntity getActiveMachine(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null || activePos == null) {
            return null;
        }
        BlockEntity be = LoadedBlocks.entity(mc.world, activePos);
        if (be instanceof MoleRouletteBlockEntity && !be.isRemoved() && ((MoleRouletteBlockEntity) be).isRunning()) {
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
        if (pos.equals(activePos) && selection >= 0) return selection;
        return aimedPos != null && aimedPos.equals(pos) ? aimedHole : -1;
    }

    public static boolean tryConsumeAttack(MinecraftClient mc) {
        return tryConsumeHoleStrike(mc);
    }

    private static BlockPos aimedMachineCenter(MinecraftClient mc) {
        if (mc == null || mc.world == null || !(mc.crosshairTarget instanceof BlockHitResult)) {
            return null;
        }
        BlockPos bp = ((BlockHitResult) mc.crosshairTarget).getBlockPos();
        BlockState st = LoadedBlocks.stateOrAir(mc.world, bp);
        if (st.isOf(MoleRoulette.MACHINE)) {
            return bp;
        }
        if (st.isOf(MoleRoulette.MACHINE_PART)) {
            return MoleRoulettePartBlock.centerPosOf(bp, st);
        }
        return null;
    }

    public static boolean tryConsumeUse(MinecraftClient mc) {
        // Priority 1: Shift + right-click on any of the 27 machine blocks (or active cinematic view)
        // ALWAYS opens the settings screen and NEVER uses or discards a held roulette prop!
        if (mc != null && mc.player != null && mc.currentScreen == null && mc.player.isSneaking()) {
            BlockPos hitMachine = aimedMachineCenter(mc);
            if (hitMachine == null && externalCamera()) {
                MoleRouletteBlockEntity camMachine = getCameraMachine(mc);
                if (camMachine != null) {
                    hitMachine = camMachine.getPos();
                }
            }
            if (hitMachine != null) {
                if (!useHeld) {
                    useHeld = true;
                    sendAction(hitMachine, MoleRouletteNet.ACTION_REQUEST_SETTINGS, 0, 0);
                }
                return true;
            }
        }
        if (externalCamera()) return true;
        if (isInActiveMatch(mc) && mc.currentScreen == null) {
            if (useHeld) return true;
            useHeld = true;
            if (io.github.hiroaaaa.ballsports.moleroulette.MoleHotbar.marked(mc.player.getMainHandStack())) {
                MoleRouletteBlockEntity active = getActiveMachine(mc);
                MoleViewSnapshot v = active.getClientView();
                int slot = mc.player.getInventory().selectedSlot;
                // doItemUse is cancelled before vanilla synchronizes a just-scrolled slot.
                mc.player.networkHandler.getConnection().send(new net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket(slot));
                if (v.phase == MolePhase.DISCARD_OVERFLOW) {
                    sendAction(active.getPos(), MoleRouletteNet.ACTION_DISCARD, slot, -1);
                } else {
                    boolean below = v.viewerRole == MoleRole.HIDER;
                    int target = MoleRouletteBlock.aimedHole(mc.player, active, below);
                    if (below && target < 0) {
                        Vec3d offset = mc.player.getPos().subtract(Vec3d.ofCenter(active.getPos()));
                        double[] local = MoleRouletteGeometry.worldCenterOffsetToLocal(offset.x, offset.z,
                                MoleRouletteBlock.facingToYawDegrees(active.facing()));
                        target = MoleRouletteGeometry.pickHoleFromLocal(local[0], local[1]);
                    }
                    sendUseItem(active.getPos(), slot, target);
                }
                return true;
            }
        }
        MoleRouletteBlockEntity m = getActiveMachine(mc);
        if (m != null && mc.currentScreen == null && m.getClientView().viewerRole == MoleRole.HIDER) {
            if (selection >= 0 && m.getClientView().phase == MolePhase.HIDE_PHASE) sendConfirmHide(m.getPos(), selection);
            return true;
        }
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
        if (view.phase != MolePhase.ATTACK_PHASE || view.viewerRole != MoleRole.ATTACKER) return true;
        tick(mc);
        if (aimedPos != null && aimedPos.equals(active.getPos()) && aimedHole >= 0) {
            if (!view.isHoleBlocked(aimedHole)) {
                sendAttackHole(active.getPos(), aimedHole);
                mc.player.swingHand(Hand.MAIN_HAND);
                return true;
            }
        }
        return true;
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
        if (pos.equals(activePos)) activePos = null;
        MoleRouletteClientAnimator.stop(pos);
        sendAction(pos, MoleRouletteNet.ACTION_LEAVE, -1, -1);
    }

    public static void sendSettingsAction(BlockPos pos, byte op, int arg0, int arg1, java.util.UUID targetUuid) {
        BallSportsServices.PLATFORM.sendToServer(MoleRouletteNet.C2S_SETTINGS, buf -> {
            buf.writeBlockPos(pos);
            buf.writeByte(op);
            buf.writeByte(arg0);
            buf.writeByte(arg1);
            buf.writeBoolean(targetUuid != null);
            if (targetUuid != null) {
                buf.writeUuid(targetUuid);
            }
        });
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
        selection = -1;
        useHeld = false;
        itemSounds.clear();
        TRACKED.clear();
        PLAYERS.clear();
        REPORTED_TAILS.clear();
        TAILS.clear();
        MODELS.clear();
        activePos = null;
        spectatingPos = null;
        spectatorOrbitYaw = 0.0;
        lastReportedAimHole = -1;
        aimedPos = null;
        aimedHole = -1;
        lastPlayerPhase = MolePhase.WAITING;
        lastPlayerRole = MoleRole.NONE;
        lastRoundSeen = -1;
        MoleRouletteClientAnimator.clear();
    }
}
