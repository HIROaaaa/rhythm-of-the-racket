package io.github.hiroaaaa.ballsports.compat.maid.moleroulette;

import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.IChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.network.NetworkHandler;
import com.github.tartaricacid.touhoulittlemaid.network.message.PlayMaidSoundPackage;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAiPlanner;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAnimHook;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidPersonality;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleViewSnapshot;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleVoice;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Touhou Little Maid bridge for Mole Roulette (NeoForge 1.21.1).
 * Soft-dependency safe: only loaded when touhou_little_maid is present.
 */
public final class MaidMoleRouletteCompat {
    private static final Map<UUID, MoleMaidAiPlanner> PLANNERS = new ConcurrentHashMap<UUID, MoleMaidAiPlanner>();
    private static boolean registered = false;

    private MaidMoleRouletteCompat() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        io.github.hiroaaaa.ballsports.core.platform.BallSportsServices.PLATFORM.registerServerStopping(server -> PLANNERS.clear());
        MoleVoice.registerBridge(new MoleVoice.NativeVoiceBridge() {
            @Override
            public boolean play(ServerWorld world, Entity maid, SoundEvent sound, String bubbleKey,
                                int durationTicks, int priority, int radius, boolean allowConcealedSilent) {
                return playMoleVoice(world, maid, sound, bubbleKey, durationTicks, priority, radius, allowConcealedSilent, null);
            }

            @Override
            public boolean playForRecipients(ServerWorld world, Entity maid, SoundEvent sound, String bubbleKey,
                                             int durationTicks, int priority, int radius,
                                             boolean allowConcealedSilent, java.util.Set<UUID> allowedRecipients) {
                return playMoleVoice(world, maid, sound, bubbleKey, durationTicks, priority, radius,
                        allowConcealedSilent, allowedRecipients);
            }
        });

        NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, event -> {
            if (MoleRouletteServer.isProtected(event.getEntity().getUuid())) {
                event.setCanceled(true);
            }
        });

        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.EntityInteract.class, event -> {
            if (MoleRouletteServer.concealed(event.getTarget())) {
                event.setCanceled(true);
                return;
            }
            if (event.getLevel().isClient() || !(event.getEntity() instanceof ServerPlayerEntity)) {
                return;
            }
            if (!(event.getTarget() instanceof EntityMaid)) {
                return;
            }
            ServerPlayerEntity player = (ServerPlayerEntity) event.getEntity();
            if (!player.getMainHandStack().isOf(MoleRoulette.MACHINE_ITEM)) {
                return;
            }
            EntityMaid maid = (EntityMaid) event.getTarget();
            if (!isEligibleMaid(maid, player)) {
                return;
            }
            ServerWorld sw = (ServerWorld) event.getLevel();
            MoleRouletteBlockEntity machine = MoleRouletteServer.findNearbyWaitingMachine(sw, maid.getBlockPos(), 16.0);
            if (machine != null && machine.startWithMaid(player, maid)) {
                event.setCanceled(true);
            }
        });

        MoleRouletteServer.maidBridge = new MoleRouletteServer.MaidBridge() {
            @Override
            public Entity findAvailableMaid(ServerWorld world, BlockPos machinePos, ServerPlayerEntity requester) {
                List<EntityMaid> found = findEligibleMaids(world, machinePos, requester);
                return found.isEmpty() ? null : found.get(0);
            }

            @Override
            public List<MoleRouletteServer.NearbyMaidEntry> listAvailableMaids(ServerWorld world, BlockPos machinePos,
                                                                                ServerPlayerEntity requester) {
                List<EntityMaid> found = findEligibleMaids(world, machinePos, requester);
                List<MoleRouletteServer.NearbyMaidEntry> out = new java.util.ArrayList<MoleRouletteServer.NearbyMaidEntry>(found.size());
                for (EntityMaid m : found) {
                    if (out.size() >= 64) {
                        break;
                    }
                    String modelId = effectiveModelId(m);
                    out.add(new MoleRouletteServer.NearbyMaidEntry(
                            m.getUuid(),
                            m.getDisplayName().getString(),
                            !m.isYsmModel() && MoleMaidAnimHook.isWineFoxModel(modelId)));
                }
                return out;
            }

            @Override
            public boolean hasNearbyWrongTaskMaid(ServerWorld world, BlockPos machinePos, ServerPlayerEntity requester) {
                if (world == null || machinePos == null) {
                    return false;
                }
                Vec3d center = Vec3d.ofCenter(machinePos);
                Box box = new Box(center.x - 16.0, center.y - 8.0, center.z - 16.0,
                        center.x + 16.0, center.y + 8.0, center.z + 16.0);
                return !LoadedArea.entities(world, EntityMaid.class, box, m ->
                        m != null && !m.isRemoved() && m.isAlive() && m.isTamed()
                                && !m.hasVehicle() && !MaidSportsMovement.hasSportsTask(m)
                                && (requester == null || requester.isCreative() || requester.hasPermissionLevel(2)
                                || requester.getUuid().equals(m.getOwnerUuid()))).isEmpty();
            }

            @Override
            public boolean isMaidEntity(Entity entity) {
                return entity instanceof EntityMaid;
            }

            @Override
            public boolean isMaidValidForGame(Entity maid) {
                return maid instanceof EntityMaid && !maid.isRemoved() && maid.isAlive() && !maid.hasVehicle()
                        && MaidSportsMovement.hasSportsTask((EntityMaid) maid);
            }

            @Override
            public boolean canSelectMaid(ServerWorld world, BlockPos machinePos, Entity maid, ServerPlayerEntity requester) {
                return world != null && machinePos != null && maid instanceof EntityMaid
                        && maid.getWorld() == world
                        && maid.squaredDistanceTo(Vec3d.ofCenter(machinePos)) <= 256.0
                        && isEligibleMaid((EntityMaid) maid, requester);
            }

            @Override
            public void onMaidPrepare(Entity maid, Vec3d standPos) {
                if (!(maid instanceof EntityMaid)) {
                    return;
                }
                EntityMaid m = (EntityMaid) maid;
                if (m.isMaidInSittingPose()) {
                    m.setInSittingPose(false);
                }
                m.getNavigation().stop();
                m.getBrain().forget(net.minecraft.entity.ai.brain.MemoryModuleType.WALK_TARGET);
                m.getBrain().forget(net.minecraft.entity.ai.brain.MemoryModuleType.LOOK_TARGET);
                MaidSportsMovement.playing(m);
            }

            @Override
            public void onMaidRelease(Entity maid) {
                if (!(maid instanceof EntityMaid)) {
                    return;
                }
                EntityMaid m = (EntityMaid) maid;
                m.getNavigation().stop();
                m.getBrain().forget(net.minecraft.entity.ai.brain.MemoryModuleType.WALK_TARGET);
                m.getBrain().forget(net.minecraft.entity.ai.brain.MemoryModuleType.LOOK_TARGET);
                MaidSportsMovement.release(m);
            }

            @Override
            public void onMaidSwingArm(Entity maid) {
                if (maid instanceof EntityMaid && maid.isAlive()) {
                    ((EntityMaid) maid).swingHand(Hand.MAIN_HAND);
                }
            }

            @Override
            public boolean needsView(UUID id, int round, MolePhase phase, long worldTime) {
                return plannerFor(id).needsView(round, phase, worldTime);
            }

            @Override
            public MoleRouletteServer.MaidDecision planNextMove(Entity maid, MoleViewSnapshot maidView, long worldTime) {
                return planNextMove(maid, maidView, maidView != null ? maidView.aiDifficulty : MoleAiDifficulty.NORMAL, worldTime);
            }

            @Override
            public MoleRouletteServer.MaidDecision planNextMove(Entity maid, MoleViewSnapshot maidView,
                                                                MoleAiDifficulty difficulty, long worldTime) {
                if (!(maid instanceof EntityMaid)) {
                    return MoleRouletteServer.MaidDecision.waitNow();
                }
                EntityMaid m = (EntityMaid) maid;
                MoleMaidAiPlanner planner = plannerFor(m.getUuid());
                MoleMaidAiPlanner.PlanAction act = planner.plan(maidView, difficulty, worldTime, effectiveModelId(m));
                switch (act.kind) {
                    case USE_ITEM:
                        return MoleRouletteServer.MaidDecision.useItem(act.slot, act.targetHole);
                    case CONFIRM_HIDE:
                        return MoleRouletteServer.MaidDecision.hideIn(act.targetHole);
                    case ATTACK_HOLE:
                        return MoleRouletteServer.MaidDecision.attack(act.targetHole, act.variant);
                    default:
                        return MoleRouletteServer.MaidDecision.waitNow();
                }
            }

            @Override
            public AnimationVariant resolveAnimationVariant(Entity maid, boolean isHit, boolean substituteTriggered) {
                if (!(maid instanceof EntityMaid)) {
                    return MoleMaidAnimHook.selectVariant("", isHit, substituteTriggered, false);
                }
                EntityMaid m = (EntityMaid) maid;
                boolean ysm = m.isYsmModel();
                return MoleMaidAnimHook.selectVariant(effectiveModelId(m), isHit, substituteTriggered, !ysm);
            }

            @Override
            public String getPersonalityKey(Entity maid) {
                if (maid == null) {
                    return MoleMaidPersonality.CLEVER.getTranslationKey();
                }
                return MoleMaidPersonality.fromUuid(maid.getUuid()).getTranslationKey();
            }

            @Override
            public void onMaidReset(UUID maidId) {
                if (maidId != null) {
                    MoleMaidAiPlanner p = PLANNERS.remove(maidId);
                    if (p != null) {
                        p.reset();
                    }
                }
            }
        };
    }

    private static boolean playMoleVoice(ServerWorld world, Entity entity, SoundEvent sound,
                                         String bubbleKey, int durationTicks, int priority,
                                         int radius, boolean allowConcealedSilent,
                                         java.util.Set<UUID> allowedRecipients) {
        if (!(entity instanceof EntityMaid) || sound == null || sound.getId() == null || !entity.isAlive()) {
            return false;
        }
        if (allowedRecipients != null && allowedRecipients.isEmpty()) {
            return false;
        }
        if (entity.isSilent() && !allowConcealedSilent) {
            return false;
        }
        EntityMaid maid = (EntityMaid) entity;
        MobEntity mob = maid;
        mob.ambientSoundChance = MaidVoiceRules.postponeAmbient(mob.ambientSoundChance);
        PlayMaidSoundPackage packet = new PlayMaidSoundPackage(sound.getId(), "", maid.getId());
        if (allowedRecipients != null) {
            double maxDistSq = (double) radius * (double) radius;
            for (ServerPlayerEntity p : world.getPlayers()) {
                if (p != null && !p.isDisconnected() && allowedRecipients.contains(p.getUuid())
                        && p.squaredDistanceTo(maid) <= maxDistSq) {
                    NetworkHandler.sendToClientPlayer(packet, p);
                }
            }
        } else {
            NetworkHandler.sendToNearby(maid, packet, radius);
        }
        if (bubbleKey != null && !bubbleKey.isEmpty()) {
            try {
                int ticks = Math.max(50, Math.min(125, durationTicks));
                Text msg = Text.translatable(bubbleKey);
                Identifier bg = priority >= MoleVoice.HIGH ? IChatBubbleData.TYPE_2 : IChatBubbleData.TYPE_1;
                maid.getChatBubbleManager().addChatBubble(TextChatBubbleData.create(ticks, msg, bg, priority));
            } catch (Throwable err) {
                BallSportsMod.LOGGER.warn("[MoleVoice] 气泡发送异常 {}: {}", bubbleKey, err.toString());
            }
        }
        return true;
    }

    private static String effectiveModelId(EntityMaid maid) {
        if (maid == null) {
            return "";
        }
        return maid.isYsmModel() ? safeStr(maid.getYsmModelId()) : safeStr(maid.getModelId());
    }

    private static String safeStr(String s) {
        return s == null ? "" : s;
    }

    private static MoleMaidAiPlanner plannerFor(UUID maidId) {
        return PLANNERS.computeIfAbsent(maidId,
                id -> new MoleMaidAiPlanner(MoleMaidPersonality.fromUuid(id), new Random()));
    }

    private static List<EntityMaid> findEligibleMaids(ServerWorld world, BlockPos machinePos, ServerPlayerEntity requester) {
        Vec3d center = Vec3d.ofCenter(machinePos);
        Box box = new Box(center.x - 16.0, center.y - 8.0, center.z - 16.0,
                center.x + 16.0, center.y + 8.0, center.z + 16.0);
        List<EntityMaid> found = LoadedArea.entities(world, EntityMaid.class, box,
                m -> isEligibleMaid(m, requester));
        found.sort((a, b) -> Double.compare(a.squaredDistanceTo(center), b.squaredDistanceTo(center)));
        return found;
    }

    private static boolean isEligibleMaid(EntityMaid maid, ServerPlayerEntity requester) {
        return maid != null && !maid.isRemoved() && maid.isAlive() && maid.isTamed()
                && !maid.isMaidInSittingPose() && !maid.hasVehicle()
                && !MaidSportsMovement.atCards(maid)
                && !MaidSportsMovement.atXiangqi(maid)
                && !MaidSportsMovement.atVolley(maid)
                && !MaidSportsMovement.atWhacAMole(maid)
                && !MaidSportsMovement.atMoleRoulette(maid)
                && MaidSportsMovement.hasSportsTask(maid)
                && (requester == null || requester.isCreative() || requester.hasPermissionLevel(2)
                || requester.getUuid().equals(maid.getOwnerUuid()));
    }
}
