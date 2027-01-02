package io.github.hiroaaaa.ballsports.compat.maid;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleySession;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidPlaySoundEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.MaidSchedule;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.IChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;
import com.github.tartaricacid.touhoulittlemaid.network.NetworkHandler;
import com.github.tartaricacid.touhoulittlemaid.network.message.PlayMaidSoundMessage;
import com.github.tartaricacid.touhoulittlemaid.util.ItemsUtil;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.card.CardBindings;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.CardVoice;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiBindings;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.MaidVanillaVoiceGuard;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import io.github.hiroaaaa.ballsports.compat.maid.badminton.BadmintonPredictionCache;
import io.github.hiroaaaa.ballsports.compat.maid.pingpong.ArenaBallPredictionCache;
import io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.item.Item;
import io.github.hiroaaaa.ballsports.core.server.BallSportsCommands;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.NamedScreenHandlerFactory;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.function.Consumer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 车万女仆联动通用初始化与网络通道（Fabric Orihime 与 Forge 官方 1.5.3 共用）。
 */
public final class MaidPingPongCompat {

	private static final Identifier OPEN_SPORTS = BallSportsMod.id("maid_open_sports");
	public static final Identifier MAID_DIFFICULTY_CHANNEL = BallSportsMod.id("maid_pingpong_difficulty");
	public static final String MODEL_WINE_FOX = "geckolib:winefox";
	public static final String MODEL_SNOW_FOX = "geckolib:winefox_blue";
	private static final String ARENA_MAID_TAG = "PingPongArenaSpawned";
	private static MaidLoaderBridge bridge;
	private static volatile boolean screenHandlersRegistered;
	private static volatile boolean bridgeAndHooksRegistered;

	private MaidPingPongCompat() {
	}

	public static void setBridge(MaidLoaderBridge loaderBridge) {
		bridge = loaderBridge;
	}

	/** 仅注册屏幕容器类型（供 Forge 在 RegisterEvent 之前调用，不触发 EntityMaid 静态初始化）。 */
	public static void registerScreenHandlers() {
		if (screenHandlersRegistered) {
			return;
		}
		screenHandlersRegistered = true;
		Registrar.screenHandlerType("maid_pingpong_config", MaidPingPongConfigContainer.TYPE);
	}

	public static void registerCommon(MaidLoaderBridge loaderBridge) {
		registerScreenHandlers();
		registerBridgeAndHooks(loaderBridge);
	}

	public static MaidPingPongData safePingPongData(EntityMaid maid) {
		if (maid == null || MaidPingPongExtension.PINGPONG_DATA == null) {
			return MaidPingPongData.DEFAULT;
		}
		MaidPingPongData data = maid.getOrCreateData(MaidPingPongExtension.PINGPONG_DATA, MaidPingPongData.DEFAULT);
		return data != null ? data : MaidPingPongData.DEFAULT;
	}

	private static void registerWhacAMoleBridge() {
		io.github.hiroaaaa.ballsports.whacamole.WhacAMoleServer.maidBridge =
				new io.github.hiroaaaa.ballsports.whacamole.WhacAMoleServer.MaidBridge() {
					@Override
					public Entity findAvailableMaid(ServerWorld world, BlockPos machinePos, ServerPlayerEntity requester) {
						Vec3d center = Vec3d.ofCenter(machinePos);
						Box box = new Box(center.x - 16.0, center.y - 8.0, center.z - 16.0,
								center.x + 16.0, center.y + 8.0, center.z + 16.0);
						List<EntityMaid> found = LoadedArea.entities(world, EntityMaid.class, box, maid ->
								maid != null && maid.isAlive() && maid.isTamed() && !maid.hasVehicle()
										&& !MaidSportsMovement.atCards(maid)
										&& !MaidSportsMovement.atXiangqi(maid)
										&& !MaidSportsMovement.atVolley(maid)
										&& !MaidSportsMovement.atWhacAMole(maid)
										&& MaidSportsMovement.hasSportsTask(maid)
										&& (requester == null || requester.isCreative()
										|| requester.getUuid().equals(maid.getOwnerUuid())));
						if (found.isEmpty()) {
							return null;
						}
						found.sort((a, b) -> Double.compare(a.squaredDistanceTo(center), b.squaredDistanceTo(center)));
						return found.get(0);
					}

					@Override
					public int getMaidDifficulty(Entity maid) {
						if (!(maid instanceof EntityMaid)) {
							return 2;
						}
						return Math.max(0, Math.min(4, safePingPongData((EntityMaid) maid).difficulty().id - 1));
					}

					@Override
					public boolean isMaidEntity(Entity entity) {
						return entity instanceof EntityMaid;
					}

					@Override
					public boolean isMaidValidForGame(Entity maid) {
						return maid instanceof EntityMaid && maid.isAlive()
								&& ((EntityMaid) maid).isTamed() && !maid.hasVehicle()
								&& MaidSportsMovement.hasSportsTask((EntityMaid) maid);
					}

					@Override
					public boolean hasNearbyWrongTaskMaid(ServerWorld world, BlockPos machinePos, ServerPlayerEntity requester) {
						return MaidPingPongCompat.hasNearbyWrongTaskMaid(world, Vec3d.ofCenter(machinePos), 16.0, requester);
					}

					@Override
					public void onMaidPrepare(Entity maid, Vec3d standPos, Vec3d lookTarget) {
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
						if (standPos != null) {
							m.getNavigation().startMovingTo(standPos.x, standPos.y, standPos.z, 0.92);
						}
					}

					@Override
					public void onMaidMoveToward(Entity maid, Vec3d standPos) {
						if (!(maid instanceof EntityMaid) || standPos == null) {
							return;
						}
						EntityMaid m = (EntityMaid) maid;
						MaidSportsMovement.playing(m);
						if (m.age % 6 == 0 || m.getNavigation().isIdle()) {
							m.getNavigation().startMovingTo(standPos.x, standPos.y, standPos.z, 0.92);
						}
					}

					@Override
					public void onMaidStopMove(Entity maid) {
						if (!(maid instanceof EntityMaid)) {
							return;
						}
						EntityMaid m = (EntityMaid) maid;
						MaidSportsMovement.playing(m);
						m.getNavigation().stop();
					}

					@Override
					public void onMaidSwingArm(Entity maid) {
						if (maid instanceof EntityMaid && maid.isAlive()) {
							((EntityMaid) maid).swingHand(Hand.MAIN_HAND);
						}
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
				};
	}

	private static void registerXiangqiBridge() {
		MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, EntityLeaveLevelEvent.class, event -> {
			if (event.getLevel() instanceof ServerWorld && event.getEntity() instanceof EntityMaid
					&& event.getEntity().getRemovalReason() == Entity.RemovalReason.KILLED) {
				XiangqiBindings.died((ServerWorld) event.getLevel(), event.getEntity().getUuid());
			}
		});
		XiangqiTableBlockEntity.maidBridge = new XiangqiTableBlockEntity.MaidBridge() {
			@Override
			public void onMaidRelease(ServerWorld world, UUID maidId) {
				Entity ent = world.getEntity(maidId);
				if (ent instanceof EntityMaid) {
					EntityMaid maid = (EntityMaid) ent;
					if (maid.getVehicle() instanceof XiangqiSeatEntity) {
						maid.stopRiding();
					}
					maid.getNavigation().stop();
					maid.getBrain().forget(net.minecraft.entity.ai.brain.MemoryModuleType.WALK_TARGET);
					maid.getBrain().forget(net.minecraft.entity.ai.brain.MemoryModuleType.LOOK_TARGET);
					if (maid.isMaidInSittingPose()) {
						maid.setInSittingPose(false);
					}
					MaidSportsMovement.release(maid);
				}
			}

			@Override
			public void onMaidThink(ServerWorld world, UUID maidId, BlockPos tablePos) {
			}

			@Override
			public void onMaidLiftPiece(ServerWorld world, UUID maidId, BlockPos tablePos, int col, int row) {
			}

			@Override
			public void onMaidMoveArm(ServerWorld world, UUID maidId, BlockPos tablePos) {
				Entity ent = world.getEntity(maidId);
				if (ent instanceof EntityMaid && ent.isAlive()) {
					((EntityMaid) ent).swingHand(Hand.MAIN_HAND);
				}
			}

			@Override
			public List<XiangqiTableBlockEntity.MaidRosterEntry> scanNearbyMaids(ServerWorld world,
																				 BlockPos tablePos,
																				 ServerPlayerEntity requester) {
				Vec3d center = Vec3d.ofCenter(tablePos);
				Box box = new Box(center.x - 16.0D, center.y - 8.0D, center.z - 16.0D,
						center.x + 16.0D, center.y + 8.0D, center.z + 16.0D);
				List<EntityMaid> found = LoadedArea.entities(world, EntityMaid.class, box, maid ->
						maid != null && maid.isAlive() && maid.isTamed() && !maid.hasVehicle()
								&& MaidSportsMovement.hasSportsTask(maid)
								&& (requester == null || requester.isCreative()
								|| requester.getUuid().equals(maid.getOwnerUuid())));
				found.sort((a, b) -> Double.compare(a.squaredDistanceTo(center), b.squaredDistanceTo(center)));
				List<XiangqiTableBlockEntity.MaidRosterEntry> out = new ArrayList<XiangqiTableBlockEntity.MaidRosterEntry>();
				for (EntityMaid m : found) {
					out.add(new XiangqiTableBlockEntity.MaidRosterEntry(
							m.getUuid(), m.getDisplayName().getString(), MaidSpeech.difficulty(m)));
				}
				return out;
			}

			@Override
			public boolean canBindMaid(ServerWorld world, UUID maidId, ServerPlayerEntity requester) {
				Entity ent = world.getEntity(maidId);
				if (!(ent instanceof EntityMaid)) {
					return false;
				}
				EntityMaid maid = (EntityMaid) ent;
				return maid.isAlive() && maid.isTamed() && !maid.hasVehicle()
						&& MaidSportsMovement.hasSportsTask(maid)
						&& (requester == null || requester.isCreative()
						|| requester.getUuid().equals(maid.getOwnerUuid()));
			}

			@Override
			public String bindMaidNoticeKey() {
				return "card.ballsports.task";
			}

			@Override
			public boolean isMaidEntity(Entity entity) {
				return entity instanceof EntityMaid;
			}

			@Override
			public double getMaidSeatYOffset(Entity entity) {
				return entity instanceof EntityMaid ? io.github.hiroaaaa.ballsports.compat.maid.MaidSeatHeight.offset(entity, 0.0D) : 0.0D;
			}

			@Override
			public void prepareMaidForSeat(ServerWorld world, UUID maidId) {
				Entity ent = world.getEntity(maidId);
				if (ent instanceof EntityMaid) {
					EntityMaid maid = (EntityMaid) ent;
					maid.getNavigation().stop();
					maid.getBrain().forget(net.minecraft.entity.ai.brain.MemoryModuleType.WALK_TARGET);
					maid.getBrain().forget(net.minecraft.entity.ai.brain.MemoryModuleType.LOOK_TARGET);
					if (maid.isMaidInSittingPose()) {
						maid.setInSittingPose(false);
					}
					MaidSportsMovement.playing(maid);
				}
			}

			@Override
			public boolean hasNearbyWrongTaskMaid(ServerWorld world, BlockPos tablePos, ServerPlayerEntity requester) {
				return MaidPingPongCompat.hasNearbyWrongTaskMaid(world, Vec3d.ofCenter(tablePos), 16.0, requester);
			}
		};
	}

	public static boolean isMaidAtTabletop(Entity entity) {
		if (!(entity instanceof EntityMaid)) return false;
		Entity vehicle = entity.getVehicle();
		if (vehicle instanceof CardSeatEntity || vehicle instanceof MahjongSeatEntity || vehicle instanceof XiangqiSeatEntity) {
			return true;
		}
		if (entity.getWorld() instanceof ServerWorld) {
			ServerWorld sw = (ServerWorld) entity.getWorld();
			return CardBindings.find(sw, entity.getUuid()) != null
					|| XiangqiBindings.find(sw, entity.getUuid()) != null;
		}
		return false;
	}

	public static boolean isMaidEligibleForModVoice(Entity entity) {
		if (!(entity instanceof EntityMaid)) return false;
		return MaidSportsMovement.hasSportsTask((EntityMaid) entity) || isMaidAtTabletop(entity);
	}

	public static boolean isMaidInActiveCardRound(Entity entity) {
		if (!(entity instanceof EntityMaid)) return false;
		if (entity.getVehicle() instanceof CardSeatEntity) {
			CardTableBlockEntity table = ((CardSeatEntity) entity.getVehicle()).table();
			if (table != null && table.playing()) return true;
		}
		if (entity.getWorld() instanceof ServerWorld) {
			CardTableBlockEntity table = CardBindings.find((ServerWorld) entity.getWorld(), entity.getUuid());
			if (table != null && table.playing()) return true;
		}
		return false;
	}

	public static boolean isMaidInActiveXiangqiRound(Entity entity) {
		if (!(entity instanceof EntityMaid)) return false;
		if (entity.getVehicle() instanceof XiangqiSeatEntity) {
			XiangqiSeatEntity seat = (XiangqiSeatEntity) entity.getVehicle();
			net.minecraft.block.entity.BlockEntity be = seat.getTablePos() != null && entity.getWorld().isChunkLoaded(seat.getTablePos()) ? entity.getWorld().getBlockEntity(seat.getTablePos()) : null;
			if (be instanceof XiangqiTableBlockEntity && ((XiangqiTableBlockEntity) be).playing()) {
				return true;
			}
		}
		if (entity.getWorld() instanceof ServerWorld) {
			XiangqiTableBlockEntity table = XiangqiBindings.find((ServerWorld) entity.getWorld(), entity.getUuid());
			if (table != null && table.playing()) return true;
		}
		return false;
	}

	private static boolean hasNearbyWrongTaskMaid(ServerWorld world, Vec3d center, double radius, ServerPlayerEntity requester) {
		if (world == null || center == null) {
			return false;
		}
		Box box = new Box(center.x - radius, center.y - 8.0, center.z - radius,
				center.x + radius, center.y + 8.0, center.z + radius);
		return !LoadedArea.entities(world, EntityMaid.class, box, m ->
				m != null && m.isAlive() && m.isTamed() && !m.hasVehicle()
						&& !MaidSportsMovement.hasSportsTask(m)
						&& (requester == null || requester.isCreative() || requester.hasPermissionLevel(2)
						|| requester.getUuid().equals(m.getOwnerUuid()))).isEmpty();
	}

	private static boolean playNewVoiceWithBubble(ServerWorld world, Entity entity, SoundEvent sound,
												  String bubbleKey, int bubbleTicks, boolean type2,
												  int priority, int radius) {
		return playNewVoiceWithBubbleForRecipients(world, entity, sound, bubbleKey, bubbleTicks, type2, priority, radius, null);
	}

	private static boolean playNewVoiceWithBubbleForRecipients(ServerWorld world, Entity entity, SoundEvent sound,
															   String bubbleKey, int bubbleTicks, boolean type2,
															   int priority, int radius, Set<UUID> allowedRecipients) {
		if (!(entity instanceof EntityMaid) || sound == null || sound.getId() == null || !entity.isAlive()) {
			return false;
		}
		if (allowedRecipients != null && allowedRecipients.isEmpty()) {
			return false;
		}
		boolean isMahjongSpirit = entity.getVehicle() instanceof MahjongSeatEntity
				&& MaidNewVoice.isWhitelistedSound(sound.getId())
				&& sound.getId().getPath().startsWith("spirit.");
		MaidNewVoice newVoiceEntry = MaidNewVoice.bySoundPath(sound.getId().getPath());
		boolean isFolioVoice = newVoiceEntry != null && newVoiceEntry.folio();
		if (entity.isSilent() && !isMahjongSpirit) {
			return false;
		}
		EntityMaid maid = (EntityMaid) entity;
		if ((isMahjongSpirit || isFolioVoice) && maid.getConfigManager() != null
				&& maid.getConfigManager().getSoundFreq() <= 0.0F) {
			return false;
		}
		net.minecraft.entity.mob.MobEntity mob = maid;
		mob.ambientSoundChance = MaidVoiceRules.postponeAmbient(mob.ambientSoundChance);
		String packId = isMahjongSpirit && maid.getSoundPackId() != null ? maid.getSoundPackId() : "";
		int effectiveRadius = isMahjongSpirit ? Math.min(16, Math.max(1, radius)) : radius;
		PlayMaidSoundMessage packet = new PlayMaidSoundMessage(sound.getId(), packId, maid.getId());
		if (allowedRecipients != null) {
			double maxDistSq = (double) effectiveRadius * (double) effectiveRadius;
			for (ServerPlayerEntity p : world.getPlayers()) {
				if (p != null && !p.isDisconnected() && allowedRecipients.contains(p.getUuid())
						&& p.squaredDistanceTo(maid) <= maxDistSq) {
					NetworkHandler.sendToClientPlayer(packet, p);
				}
			}
		} else {
			NetworkHandler.sendToNearby(maid, packet, effectiveRadius);
		}
		if (bubbleKey != null && !bubbleKey.isEmpty()) {
			try {
				int ticks = Math.max(MaidNewVoice.MIN_BUBBLE_TICKS, Math.min(MaidNewVoice.MAX_BUBBLE_TICKS, bubbleTicks));
				net.minecraft.text.Text msg = net.minecraft.text.Text.translatable(bubbleKey);
				Identifier bg = type2 ? IChatBubbleData.TYPE_2 : IChatBubbleData.TYPE_1;
				maid.getChatBubbleManager().addChatBubble(TextChatBubbleData.create(ticks, msg, bg, priority));
			} catch (Throwable err) {
				BallSportsMod.LOGGER.warn("[MaidNewVoice] 气泡发送异常，已跳过 {}: {}", bubbleKey, err.toString());
			}
		}
		return true;
	}

	private static boolean playCardVoice(ServerWorld world, Entity entity, SoundEvent sound, int radius) {
		return playCardVoiceForRecipients(world, entity, sound, radius, null);
	}

	private static boolean playCardVoiceForRecipients(ServerWorld world, Entity entity, SoundEvent sound,
													  int radius, Set<UUID> allowedRecipients) {
		if (!(entity instanceof EntityMaid) || sound == null || !entity.isAlive() || entity.isSilent()) {
			return false;
		}
		if (allowedRecipients != null && allowedRecipients.isEmpty()) {
			return false;
		}
		EntityMaid maid = (EntityMaid) entity;
		net.minecraft.entity.mob.MobEntity mob = maid;
		mob.ambientSoundChance = MaidVoiceRules.postponeAmbient(mob.ambientSoundChance);
		PlayMaidSoundMessage packet = new PlayMaidSoundMessage(sound.getId(), "", maid.getId());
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
		return true;
	}

	private static final ThreadLocal<Boolean> INTERNAL_MOD_VOICE_DISPATCH =
			ThreadLocal.withInitial(() -> Boolean.FALSE);

	private static Consumer<ServerPlayerEntity> prepareVoice(Entity entity, SoundEvent line) {
		if (!(entity instanceof EntityMaid) || line == null || line.getId() == null || !entity.isAlive()) return null;
		if (!isMaidEligibleForModVoice(entity)) return null;
		if (isMaidInActiveCardRound(entity) || isMaidInActiveXiangqiRound(entity)
				|| io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.isMaidBoundToAnyMachine(entity.getUuid())) return null;
		EntityMaid maid = (EntityMaid) entity;
		boolean canceled;
		INTERNAL_MOD_VOICE_DISPATCH.set(Boolean.TRUE);
		try {
			canceled = MinecraftForge.EVENT_BUS.post(new MaidPlaySoundEvent(maid));
		} finally {
			INTERNAL_MOD_VOICE_DISPATCH.set(Boolean.FALSE);
		}
		float soundFreq = maid.getConfigManager() != null ? maid.getConfigManager().getSoundFreq() : 0.0F;
		if (!MaidVoiceRules.canSpeak(entity.isSilent(), soundFreq, canceled)) {
			return null;
		}
		String packId = maid.getSoundPackId();
		if (packId == null) packId = "";
		// EntityMaid.playSound broadcasts within 16 blocks. Use its native payload for each eligible listener.
		PlayMaidSoundMessage packet = new PlayMaidSoundMessage(line.getId(), packId, entity.getId());
		net.minecraft.entity.mob.MobEntity mob = maid;
		mob.ambientSoundChance = MaidVoiceRules.postponeAmbient(mob.ambientSoundChance);
		return player -> {
			if (player != null && !player.isDisconnected()) {
				NetworkHandler.sendToClientPlayer(packet, player);
			}
		};
	}

	/** 绑定加载器桥接与全部球类女仆运行时回调（Forge 下在 FMLCommonSetupEvent.enqueueWork 内执行）。 */
	public static void registerBridgeAndHooks(MaidLoaderBridge loaderBridge) {
		bridge = loaderBridge;
		if (bridgeAndHooksRegistered) {
			return;
		}
		bridgeAndHooksRegistered = true;
		MaidCardBehavior.register();
		io.github.hiroaaaa.ballsports.compat.maid.folios.MaidFolioLlmBridge.register();
		CardVoice.registerBridge(new CardVoice.NativeVoiceBridge() {
			@Override
			public boolean play(ServerWorld world, Entity maid, SoundEvent sound, int radius) {
				return playCardVoice(world, maid, sound, radius);
			}

			@Override
			public boolean playForRecipients(ServerWorld world, Entity maid, SoundEvent sound, int radius,
											 Set<UUID> allowedRecipients) {
				return playCardVoiceForRecipients(world, maid, sound, radius, allowedRecipients);
			}
		});
		XiangqiVoice.registerBridge(new XiangqiVoice.NativeVoiceBridge() {
			@Override
			public boolean play(ServerWorld world, Entity maid, SoundEvent sound, int radius) {
				return playCardVoice(world, maid, sound, radius);
			}

			@Override
			public boolean playForRecipients(ServerWorld world, Entity maid, SoundEvent sound, int radius,
											 Set<UUID> allowedRecipients) {
				return playCardVoiceForRecipients(world, maid, sound, radius, allowedRecipients);
			}
		});
		MaidNewVoice.registerBridge(new MaidNewVoice.NativeBubbleVoiceBridge() {
			@Override
			public boolean play(ServerWorld world, Entity maid, SoundEvent sound, String bubbleKey,
								int bubbleTicks, boolean type2, int priority, int radius) {
				return playNewVoiceWithBubble(world, maid, sound, bubbleKey, bubbleTicks, type2, priority, radius);
			}

			@Override
			public boolean playForRecipients(ServerWorld world, Entity maid, SoundEvent sound, String bubbleKey,
											 int bubbleTicks, boolean type2, int priority, int radius,
											 Set<UUID> allowedRecipients) {
				return playNewVoiceWithBubbleForRecipients(world, maid, sound, bubbleKey, bubbleTicks,
						type2, priority, radius, allowedRecipients);
			}
		});
		io.github.hiroaaaa.ballsports.core.util.YsmBridge.registerMaidDetector(MaidSeatHeight::inspectEntity);
		registerXiangqiBridge();
		registerWhacAMoleBridge();
		io.github.hiroaaaa.ballsports.compat.maid.moleroulette.MaidMoleRouletteCompat.register();
		io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerMaidCoordinator.register();
		io.github.hiroaaaa.ballsports.compat.maid.hockey.HockeyMaidCoordinator.register();
		MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, MaidPlaySoundEvent.class, event -> {
			EntityMaid maid = event.getMaid();
			if (maid == null) {
				return;
			}
			if (isMaidInActiveCardRound(maid) || isMaidInActiveXiangqiRound(maid)
					|| io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.isMaidBoundToAnyMachine(maid.getUuid())
					|| MaidVanillaVoiceGuard.shouldSuppressServerVoiceEvent(
							MaidSportsMovement.isInActiveMatch(maid),
							Boolean.TRUE.equals(INTERNAL_MOD_VOICE_DISPATCH.get()))) {
				event.setCanceled(true);
			}
		});
		MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, PlayLevelSoundEvent.AtEntity.class, event -> {
			Entity ent = event.getEntity();
			if (!(ent instanceof EntityMaid) || event.getSound() == null || event.getSound().value() == null) {
				return;
			}
			Identifier id = event.getSound().value().getId();
			if (id != null && MaidVanillaVoiceGuard.shouldSuppressSoundId(
					id.getNamespace(), MaidSportsMovement.isInActiveMatch((EntityMaid) ent), false)) {
				event.setCanceled(true);
			}
		});
		MaidSpeech.register(entity -> {
			if (!(entity instanceof EntityMaid)) return null;
			MaidPingPongData data = safePingPongData((EntityMaid) entity);
			return new MaidSpeech.MaidVoiceProfile(data.business(), data.difficulty().id, isMaidEligibleForModVoice(entity));
		}, MaidPingPongCompat::prepareVoice);
		BallSportsServices.PLATFORM.registerEndServerTick(MaidSpeech::tick);
		BallSportsServices.PLATFORM.registerC2S(OPEN_SPORTS, (server, player, buf) -> {
			int id = buf.readInt();
			server.execute(() -> {
				Entity entity = player.getWorld().getEntityById(id);
				if (!(entity instanceof EntityMaid) || !entity.isAlive() || entity.squaredDistanceTo(player) > 100) return;
				EntityMaid maid = (EntityMaid) entity;
				if (!maid.isOwner(player) || maid.isSleeping()) return;
				BallSportsServices.PLATFORM.openExtendedScreen(player, createTaskConfigProvider(maid), data -> data.writeInt(id));
			});
		});
		BallSportsServices.PLATFORM.registerEndServerTick(io.github.hiroaaaa.ballsports.sport.volleyball.VolleyPractice::tick);
		VolleySession.maids = new VolleySession.MaidBridge() {
			private final java.util.Map<EntityMaid,Boolean> sitting = new java.util.WeakHashMap<>();

			public boolean eligible(LivingEntity e) {
				return e instanceof EntityMaid && ((EntityMaid) e).isTamed()
						&& MaidSportsMovement.hasSportsTask((EntityMaid)e) && !e.hasVehicle();
			}

			public boolean available(LivingEntity e, boolean controlled) {
				if (!(e instanceof EntityMaid)) return false;
				EntityMaid m = (EntityMaid)e;
				if (!m.isTamed()) return false;
				return io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyPracticeRules.eligible(
						MaidSportsMovement.hasSportsTask(m), m.hasVehicle() || MaidSeatHeight.atTable(m)
						|| MaidSportsMovement.atCards(m) || MaidSportsMovement.atXiangqi(m),
						m.getTarget() != null || ScoreboardMatchRegistry.findActiveMatchForParticipant(m.getWorld(),m.getUuid()) != null,
						m.isAlive(), controlled && m.isMaidInSittingPose());
			}

			public MaidPingPongDifficulty takeControl(LivingEntity e) {
				EntityMaid m = (EntityMaid)e;
				sitting.putIfAbsent(m,m.isMaidInSittingPose());
				if (m.isMaidInSittingPose()) m.setInSittingPose(false);
				m.getNavigation().stop();
				MaidSportsMovement.playing(m);
				return safePingPongData(m).difficulty();
			}

			public void release(LivingEntity e) {
				if (!(e instanceof EntityMaid)) return;
				EntityMaid m = (EntityMaid)e;
				if (Boolean.TRUE.equals(sitting.remove(m))) m.setInSittingPose(true);
				MaidSportsMovement.release(m);
			}

			public ItemStack serveBall(LivingEntity e, java.util.function.Predicate<ItemStack> filter) {
				ItemStack main = e.getMainHandStack();
				if (main.isOf(ModItems.VOLLEYBALL) && filter.test(main)) return main;
				ItemStack off = e.getOffHandStack();
				if (off.isOf(ModItems.VOLLEYBALL) && MatchBallHelper.isMatchBall(off) && filter.test(off)) return off;
				return bridge == null ? ItemStack.EMPTY : bridge.findVolleyBall((EntityMaid)e, filter,false);
			}

			public ItemStack takeRealBall(LivingEntity e) {
				ItemStack main = e.getMainHandStack();
				if (main.isOf(ModItems.VOLLEYBALL) && !MatchBallHelper.isMatchBall(main)) return main.split(1);
				return bridge == null ? ItemStack.EMPTY : bridge.findVolleyBall((EntityMaid)e,
						stack -> !MatchBallHelper.isMatchBall(stack),true);
			}

			public boolean give(LivingEntity e, ItemStack stack) {
				if (!(e instanceof EntityMaid)) return false;
				if (e.getMainHandStack().isEmpty() || MatchBallHelper.isMatchBall(stack) && e.getOffHandStack().isEmpty()) {
					e.setStackInHand(e.getMainHandStack().isEmpty() ? Hand.MAIN_HAND : Hand.OFF_HAND, stack);
					return true;
				}
				return bridge != null && bridge.storeVolleyBall((EntityMaid)e, stack);
			}
		};
		PingPongBallEntity.registerReturnHandler((entity, stack) -> {
			if (entity instanceof EntityMaid) {
				ItemsUtil.giveItemToMaid((EntityMaid) entity, stack);
			}
		});
		ShuttlecockEntity.registerReturnHandler((entity, stack) -> {
			if (entity instanceof EntityMaid) {
				ItemsUtil.giveItemToMaid((EntityMaid) entity, stack);
			}
		});
		io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.registerMaidHooks(
				mob -> !(mob instanceof EntityMaid)
						|| (((EntityMaid) mob).isTamed()
								&& MaidSportsMovement.hasSportsTask((EntityMaid) mob)),
				mob -> {
					if (!(mob instanceof EntityMaid)) {
						return false;
					}
					MaidPingPongDifficulty d = safePingPongData((EntityMaid) mob).difficulty();
					return d == MaidPingPongDifficulty.LUNATIC || d == MaidPingPongDifficulty.GODLIKE;
				},
				mob -> (mob instanceof EntityMaid)
						&& safePingPongData((EntityMaid) mob).difficulty() == MaidPingPongDifficulty.GODLIKE
		);
		io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.registerBadmintonMaidHook(
				mob -> !(mob instanceof EntityMaid)
						|| (((EntityMaid) mob).isTamed()
								&& MaidSportsMovement.hasSportsTask((EntityMaid) mob))
		);
		io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.registerMaidEntityHook(
				entity -> entity instanceof EntityMaid
		);
		ScoreboardMatchRegistry.registerMaidMatchBallBridge(new ScoreboardMatchRegistry.MaidMatchBallBridge() {
			@Override
			public int countMatchBalls(LivingEntity entity, BlockPos boardPos, UUID sessionUuid) {
				return entity instanceof EntityMaid
						? countMaidMatchBalls((EntityMaid) entity, boardPos, sessionUuid)
						: 0;
			}

			@Override
			public boolean hasAnyBallInHandOrInv(LivingEntity entity, Item expectedItem) {
				if (!(entity instanceof EntityMaid) || expectedItem == null) {
					return false;
				}
				EntityMaid maid = (EntityMaid) entity;
				if (expectedItem == ModItems.VOLLEYBALL) {
					return !VolleySession.maids.serveBall(entity, s -> !MatchBallHelper.isMatchBall(s)).isEmpty();
				}
				if (expectedItem == ModItems.SHUTTLECOCK) {
					return hasShuttlecock(maid);
				}
				if (expectedItem == ModItems.PINGPONG_BALL) {
					return hasPingPongBall(maid);
				}
				return false;
			}

			@Override
			public boolean giveMatchBall(LivingEntity entity, ItemStack matchBall) {
				if (!(entity instanceof EntityMaid) || matchBall.isEmpty()) {
					return false;
				}
				EntityMaid maid = (EntityMaid) entity;
				if (matchBall.isOf(ModItems.VOLLEYBALL)) return VolleySession.maids.give(maid, matchBall);
				if (maid.getOffHandStack().isEmpty()) {
					maid.setStackInHand(Hand.OFF_HAND, matchBall);
					return true;
				}
				ItemsUtil.giveItemToMaid(maid, matchBall);
				return countMaidMatchBalls(maid,
						MatchBallHelper.getBoardPos(matchBall),
						MatchBallHelper.getSessionUuid(matchBall)) > 0;
			}

			@Override
			public int reclaimMaidMatchBalls(LivingEntity entity, BlockPos filterBoardPos, UUID filterSessionUuid,
											 boolean removeOnlyInvalid, int maxKeep) {
				return entity instanceof EntityMaid
						? reclaimMatchBallsOnMaid((EntityMaid) entity, filterBoardPos, filterSessionUuid, removeOnlyInvalid, maxKeep)
						: 0;
			}

			@Override
			public void reclaimNearbyMaids(ServerWorld world, Box venueBox, BlockPos filterBoardPos,
										   UUID filterSessionUuid, boolean removeOnlyInvalid, UUID exemptUuid) {
				if (world == null || venueBox == null) {
					return;
				}
				List<EntityMaid> maids = LoadedArea.entities(world, EntityMaid.class, venueBox, m -> m != null && m.isAlive());
				for (int i = 0; i < maids.size(); i++) {
					EntityMaid m = maids.get(i);
					int keep = (exemptUuid != null && exemptUuid.equals(m.getUuid()) && !removeOnlyInvalid) ? 1 : 0;
					reclaimMatchBallsOnMaid(m, filterBoardPos, filterSessionUuid, removeOnlyInvalid, keep);
				}
			}
		});
		ScoreboardMatchRegistry.registerMaidVenueBreakBridge((world, venueCenter, radius) -> {
			if (world == null || venueCenter == null) {
				return;
			}
			Box box = new Box(BlockPos.ofFloored(venueCenter)).expand(radius + 8.0, 8.0, radius + 8.0);
			List<EntityMaid> maids = LoadedArea.entities(world, EntityMaid.class, box, m -> m != null && m.isAlive());
			for (int i = 0; i < maids.size(); i++) {
				EntityMaid maid = maids.get(i);
				if (MaidSportsMovement.release(maid)) {
					maid.getNavigation().stop();
					reclaimInvalidMatchBallsForMaid(maid);
				}
			}
		});
		BallSportsServices.PLATFORM.registerC2S(MAID_DIFFICULTY_CHANNEL, (server, player, buf) -> {
			int maidId = buf.readInt();
			int difficultyId = buf.readVarInt();
			int drillModeId = buf.readableBytes() > 0 ? buf.readVarInt() : MaidPingPongDrillMode.VERSUS.id;
			boolean business = buf.readableBytes() > 0 && buf.readBoolean();
			server.execute(() -> {
				Entity target = player.getWorld().getEntityById(maidId);
				if (target instanceof EntityMaid) {
					EntityMaid maid = (EntityMaid) target;
					if (maid.isOwner(player)) {
						MaidPingPongDifficulty diff = MaidPingPongDifficulty.byId(difficultyId);
						MaidPingPongDrillMode drill = MaidPingPongDrillMode.byId(drillModeId);
						maid.setAndSyncData(MaidPingPongExtension.PINGPONG_DATA,
								(difficultyId == -1 ? MaidPingPongData.inherited(drill) : new MaidPingPongData(diff, drill)).withBusiness(business));
					}
				}
			});
		});

		BallSportsCommands.registerArenaMaidHandler(new BallSportsCommands.ArenaMaidHandler() {
			@Override
			public int spawnArenaTeams(ServerWorld world, ServerPlayerEntity actor, TableGeometry.TableSpec table,
									   ScoreboardBlockEntity board, int perSide, MaidPingPongDifficulty difficulty) {
				return MaidPingPongCompat.spawnArenaTeams(world, actor, table, board, perSide, difficulty);
			}

			@Override
			public int clearArenaMaids(ServerWorld world, TableGeometry.TableSpec table) {
				return discardArenaMaids(world, table);
			}

			@Override
			public int setArenaSkins(ServerWorld world, TableGeometry.TableSpec table, ScoreboardBlockEntity board,
									 String teamTarget, String modelId) {
				return applyArenaSkins(world, table, board, teamTarget, modelId);
			}

			@Override
			public String diagnoseArenaMaids(ServerWorld world, TableGeometry.TableSpec table, ScoreboardBlockEntity board) {
				return buildArenaDiagnostics(world, table, board);
			}

			@Override
			public int spawnBadmintonTeams(ServerWorld world, ServerPlayerEntity actor, BadmintonCourtGeometry.CourtSpec court,
										   ScoreboardBlockEntity board, int perSide, MaidPingPongDifficulty difficulty) {
				return MaidPingPongCompat.spawnBadmintonTeams(world, actor, court, board, perSide, difficulty);
			}

			@Override
			public int clearBadmintonMaids(ServerWorld world, BadmintonCourtGeometry.CourtSpec court) {
				return discardBadmintonMaids(world, court);
			}

			@Override
			public int setBadmintonSkins(ServerWorld world, BadmintonCourtGeometry.CourtSpec court, ScoreboardBlockEntity board,
										 String teamTarget, String modelId) {
				return applyBadmintonSkins(world, court, board, teamTarget, modelId);
			}

			@Override
			public String diagnoseBadmintonMaids(ServerWorld world, BadmintonCourtGeometry.CourtSpec court, ScoreboardBlockEntity board) {
				return buildBadmintonDiagnostics(world, court, board);
			}
		});
	}

	public static void openSports(int id) {
		BallSportsServices.PLATFORM.sendToServer(OPEN_SPORTS, buf -> buf.writeInt(id));
	}

	public static void sendDifficulty(int maidId, MaidPingPongDifficulty difficulty) {
		sendConfig(maidId, difficulty, MaidPingPongDrillMode.VERSUS, false);
	}

	public static void sendConfig(int maidId, MaidPingPongDifficulty difficulty, MaidPingPongDrillMode drillMode, boolean business) {
		BallSportsServices.PLATFORM.sendToServer(MAID_DIFFICULTY_CHANNEL, buf -> {
			buf.writeInt(maidId);
			buf.writeVarInt(difficulty == null ? -1 : difficulty.id);
			buf.writeVarInt(drillMode.id);
			buf.writeBoolean(business);
		});
	}

	public static SoundEvent idleSound() {
		return bridge != null ? bridge.idleSound() : null;
	}

	public static NamedScreenHandlerFactory createTaskConfigProvider(EntityMaid maid) {
		return bridge != null ? bridge.createTaskConfigProvider(maid) : null;
	}

	public static boolean isHoldingMaidPaddle(EntityMaid maid) {
		return maid != null && PingPongPaddleItem.isPingPongPaddle(maid.getMainHandStack());
	}

	private static ItemStack selectArenaPaddle(int sideIdx, int slotIdx) {
		int pick = (sideIdx * 3 + slotIdx) % 8;
		switch (pick) {
			case 0:
				return CustomPingPongPaddleItem.presetViscariaStandard();
			case 1:
				return CustomPingPongPaddleItem.presetFanZhendongPower();
			case 2:
				return CustomPingPongPaddleItem.presetHurricaneLong5Loop();
			case 3:
				return CustomPingPongPaddleItem.presetClipperShortPips();
			case 4:
				return CustomPingPongPaddleItem.presetMizutaniMediumPips();
			case 5:
				return CustomPingPongPaddleItem.presetSuperZlc();
			case 6:
				return CustomPingPongPaddleItem.presetJooSaehyukLongPips();
			default:
				return new ItemStack(ModItems.PINGPONG_PADDLE);
		}
	}

	private static int spawnArenaTeams(ServerWorld world, ServerPlayerEntity actor,
									   TableGeometry.TableSpec table, ScoreboardBlockEntity board,
									   int perSide, MaidPingPongDifficulty difficulty) {
		if (world == null || actor == null || table == null) {
			return 0;
		}
		discardArenaMaids(world, table);
		ArenaBallPredictionCache.clear();
		double radius = table.isGiant ? 64.0 : 20.0;
		List<PingPongBallEntity> staleBalls = LoadedArea.entities(world,
				PingPongBallEntity.class,
				Box.of(table.center, radius * 2.0, 24.0, radius * 2.0),
				b -> true);
		for (int i = 0; i < staleBalls.size(); i++) {
			staleBalls.get(i).discard();
		}

		MaidPingPongDifficulty chosenDiff = difficulty != null ? difficulty : MaidPingPongDifficulty.NORMAL;
		int teamSize = MathHelper.clamp(perSide, 1, 50);
		List<LivingEntity> teamA = new ArrayList<LivingEntity>(teamSize);
		List<LivingEntity> teamB = new ArrayList<LivingEntity>(teamSize);

		for (int s = 0; s < 2; s++) {
			int sideSign = s == 0 ? -1 : 1;
			List<LivingEntity> list = s == 0 ? teamA : teamB;
			String factionModelId = sideSign < 0 ? MODEL_WINE_FOX : MODEL_SNOW_FOX;
			for (int idx = 0; idx < teamSize; idx++) {
				Vec3d spawnPos = ArenaBallPredictionCache.computeArenaGridSpot(table, sideSign, idx, teamSize);
				BlockPos spawnBlock = BlockPos.ofFloored(spawnPos);
				if (!LoadedArea.loaded(world, new net.minecraft.util.math.Box(spawnPos, spawnPos).expand(0.5))) continue;
				Vec3d toCenter = table.center.subtract(spawnPos);
				float yaw = (float) (MathHelper.atan2(toCenter.z, toCenter.x) * 57.29577951308232) - 90.0F;
				EntityMaid maid = new EntityMaid(world);
				maid.refreshPositionAndAngles(spawnPos.x, spawnPos.y, spawnPos.z, yaw, 0.0F);
				maid.initialize(world, world.getLocalDifficulty(spawnBlock),
						SpawnReason.COMMAND, null, null);
				maid.setModelId(factionModelId);
				maid.setYaw(yaw);
				maid.setHeadYaw(yaw);
				maid.bodyYaw = yaw;
				maid.setOwner(actor);
				maid.setInSittingPose(false);
				maid.setSchedule(MaidSchedule.ALL);
				maid.setStackInHand(Hand.MAIN_HAND, selectArenaPaddle(s, idx));
				if (board == null) {
					maid.setStackInHand(Hand.OFF_HAND, new ItemStack(ModItems.PINGPONG_BALL, 1));
				}
				TaskManager.findTask(MaidBallSportsTask.UID).ifPresent(maid::setTask);
				maid.setAndSyncData(MaidPingPongExtension.PINGPONG_DATA,
						new MaidPingPongData(chosenDiff, MaidPingPongDrillMode.VERSUS));
				maid.addCommandTag(ARENA_MAID_TAG);
				if (world.spawnEntity(maid)) {
					maid.refreshBrain(world);
					MaidSportsMovement.playing(maid);
					list.add(maid);
				}
			}
		}

		if (board != null) {
			board.setNoRulesRostersAndStart(world, teamA, teamB, -1, true);
		}
		BallSportsMod.LOGGER.info(
				"[ballsports] {}v{} spawn complete: teamA={} ({}), teamB={} ({}), diff={}, board={}, server={}",
				teamSize, teamSize, teamA.size(), MODEL_WINE_FOX, teamB.size(), MODEL_SNOW_FOX, chosenDiff.name(),
				board != null ? board.getPos().toShortString() : "none",
				board != null ? board.getCurrentServerUuid() : "none");
		return teamA.size() + teamB.size();
	}

	public static String resolveModelAlias(String rawModelId) {
		if (rawModelId == null) {
			return MODEL_WINE_FOX;
		}
		String trimmed = rawModelId.trim();
		String lower = trimmed.toLowerCase(Locale.ROOT);
		if ("wine_fox".equals(lower) || "winefox".equals(lower) || "red_fox".equals(lower) || "酒狐".equals(trimmed)) {
			return MODEL_WINE_FOX;
		}
		if ("snow_fox".equals(lower) || "snowfox".equals(lower) || "blue_fox".equals(lower)
				|| "winefox_blue".equals(lower) || "雪狐".equals(trimmed)) {
			return MODEL_SNOW_FOX;
		}
		return trimmed;
	}

	private static int applyArenaSkins(ServerWorld world, TableGeometry.TableSpec table, ScoreboardBlockEntity board,
									   String teamTarget, String rawModelId) {
		if (world == null || rawModelId == null || rawModelId.trim().isEmpty()) {
			return 0;
		}
		String resolvedModelId = resolveModelAlias(rawModelId);
		String teamKey = teamTarget == null ? "all" : teamTarget.trim().toLowerCase(Locale.ROOT);
		Set<EntityMaid> targets = new LinkedHashSet<EntityMaid>();

		if (board != null && board.isNoRulesMode()) {
			int sideA = board.getSideSignA();
			if ("a".equals(teamKey) || "all".equals(teamKey)) {
				collectTeamMaids(world, board.getNoRulesTeamCopy(sideA), targets);
			}
			if ("b".equals(teamKey) || "all".equals(teamKey)) {
				collectTeamMaids(world, board.getNoRulesTeamCopy(-sideA), targets);
			}
		}

		Vec3d center = table != null ? table.center : (board != null ? Vec3d.ofCenter(board.getPos()) : null);
		if (center != null) {
			double radius = (table != null && table.isGiant) ? 72.0 : 28.0;
			Vec3d uAxis = (table == null || table.alongX) ? new Vec3d(1.0, 0.0, 0.0) : new Vec3d(0.0, 0.0, 1.0);
			int sideA = board != null ? board.getSideSignA() : -1;
			List<EntityMaid> nearby = LoadedArea.entities(world,
					EntityMaid.class,
					Box.of(center, radius * 2.0, 24.0, radius * 2.0),
					m -> m != null && m.isAlive() && (m.getCommandTags().contains(ARENA_MAID_TAG) || isHoldingMaidPaddle(m)));
			for (int i = 0; i < nearby.size(); i++) {
				EntityMaid m = nearby.get(i);
				if ("all".equals(teamKey)) {
					targets.add(m);
				} else {
					int assigned = board != null ? board.assignedSideSign(m.getUuid()) : 0;
					if (assigned == 0) {
						double u = m.getPos().subtract(center).dotProduct(uAxis);
						assigned = u < 0.0 ? -1 : 1;
					}
					boolean isA = (assigned == sideA);
					if (("a".equals(teamKey) && isA) || ("b".equals(teamKey) && !isA)) {
						targets.add(m);
					}
				}
			}
		}

		int updated = 0;
		for (EntityMaid m : targets) {
			m.setModelId(resolvedModelId);
			updated++;
		}
		BallSportsMod.LOGGER.info("[ballsports] Applied arena skin team={} model={} count={}", teamKey, resolvedModelId, updated);
		return updated;
	}

	private static void collectTeamMaids(ServerWorld world, List<UUID> uuids, Set<EntityMaid> out) {
		for (int i = 0; i < uuids.size(); i++) {
			Entity e = world.getEntity(uuids.get(i));
			if (e instanceof EntityMaid && e.isAlive()) {
				out.add((EntityMaid) e);
			}
		}
	}

	private static String buildArenaDiagnostics(ServerWorld world, TableGeometry.TableSpec table, ScoreboardBlockEntity board) {
		Vec3d center = table != null ? table.center : (board != null ? Vec3d.ofCenter(board.getPos()) : Vec3d.ZERO);
		double radius = (table != null && table.isGiant) ? 72.0 : 28.0;
		List<EntityMaid> maids = LoadedArea.entities(world,
				EntityMaid.class,
				Box.of(center, radius * 2.0, 24.0, radius * 2.0),
				m -> m != null && m.isAlive());
		int pingTask = 0;
		int homeCount = 0;
		int sittingCount = 0;
		int paddleCount = 0;
		int ballCount = 0;
		int anchorTrapped = 0;
		Map<String, Integer> skins = new HashMap<String, Integer>();
		BlockPos tableAnchor = table != null ? table.anchor : null;
		UUID serverUuid = board != null ? board.getCurrentServerUuid() : null;
		String serverInfo = "none";

		for (int i = 0; i < maids.size(); i++) {
			EntityMaid m = maids.get(i);
			if (m.getTask() != null && MaidBallSportsTask.UID.equals(m.getTask().getUid())) {
				pingTask++;
			}
			if (m.isHomeModeEnable()) {
				homeCount++;
			}
			if (m.isMaidInSittingPose()) {
				sittingCount++;
			}
			if (isHoldingMaidPaddle(m)) {
				paddleCount++;
			}
			if (hasPingPongBall(m)) {
				ballCount++;
			}
			if (tableAnchor != null && tableAnchor.equals(m.getSchedulePos().getWorkPos())) {
				anchorTrapped++;
			}
			String modelId = m.getModelId();
			Integer prev = skins.get(modelId);
			skins.put(modelId, prev == null ? 1 : prev + 1);
			if (serverUuid != null && serverUuid.equals(m.getUuid())) {
				serverInfo = String.format(Locale.ROOT,
						"pos=(%.1f,%.1f,%.1f),distCenter=%.1f,task=%s,home=%s,sit=%s,ball=%s,workPos=%s",
						m.getX(), m.getY(), m.getZ(),
						m.getPos().distanceTo(center),
						m.getTask() != null ? m.getTask().getUid().toString() : "null",
						m.isHomeModeEnable(), m.isMaidInSittingPose(), hasPingPongBall(m),
						m.getSchedulePos().getWorkPos().toShortString());
			}
		}
		List<PingPongBallEntity> balls = LoadedArea.entities(world,
				PingPongBallEntity.class,
				Box.of(center, radius * 2.0, 24.0, radius * 2.0),
				b -> !b.isRemoved());
		String ballInfo = balls.isEmpty() ? "none"
				: String.format(Locale.ROOT, "pos=(%.1f,%.1f,%.1f),await=%s,age=%d",
				balls.get(0).getX(), balls.get(0).getY(), balls.get(0).getZ(),
				balls.get(0).isAwaitingServe(), balls.get(0).age);
		return String.format(Locale.ROOT,
				"maids=%d, taskPingPong=%d, home=%d, sitting=%d, paddle=%d, hasBall=%d, workAtTableCenter=%d\nskins=%s\nserver=%s\nball=%s",
				maids.size(), pingTask, homeCount, sittingCount, paddleCount, ballCount, anchorTrapped,
				skins, serverInfo, ballInfo);
	}

	private static int discardArenaMaids(ServerWorld world, TableGeometry.TableSpec table) {
		ArenaBallPredictionCache.clear();
		Vec3d center = table != null ? table.center : Vec3d.ZERO;
		double radius = (table != null && table.isGiant) ? 72.0 : 28.0;
		List<EntityMaid> maids = LoadedArea.entities(world,
				EntityMaid.class,
				Box.of(center, radius * 2.0, 24.0, radius * 2.0),
				m -> m != null && m.getCommandTags().contains(ARENA_MAID_TAG));
		for (int i = 0; i < maids.size(); i++) {
			maids.get(i).discard();
		}
		return maids.size();
	}

	public static boolean isPlayerHoldingAnyPaddle(net.minecraft.entity.player.PlayerEntity player) {
		return player != null && (PingPongPaddleItem.isPingPongPaddle(player.getMainHandStack())
				|| player.getMainHandStack().getItem() instanceof BadmintonRacketItem);
	}

	/** 羽毛球场女仆生成：酒狐 vs 雪狐，自动装备女仆羽毛球拍与羽毛球并绑定 21 分无规则大乱斗/对抗。 */
	private static int spawnBadmintonTeams(ServerWorld world, ServerPlayerEntity actor,
										   BadmintonCourtGeometry.CourtSpec court, ScoreboardBlockEntity board,
										   int perSide, MaidPingPongDifficulty difficulty) {
		if (world == null || actor == null || court == null) {
			return 0;
		}
		discardBadmintonMaids(world, court);
		BadmintonPredictionCache.clear();
		List<ShuttlecockEntity> stale = LoadedArea.entities(world,
				ShuttlecockEntity.class, Box.of(court.center, 72.0, 256.0, 72.0), s -> true);
		for (int i = 0; i < stale.size(); i++) {
			stale.get(i).discard();
		}

		MaidPingPongDifficulty chosenDiff = difficulty != null ? difficulty : MaidPingPongDifficulty.NORMAL;
		int teamSize = MathHelper.clamp(perSide, 1, 20);
		List<LivingEntity> teamA = new ArrayList<LivingEntity>(teamSize);
		List<LivingEntity> teamB = new ArrayList<LivingEntity>(teamSize);

		for (int s = 0; s < 2; s++) {
			int sideSign = s == 0 ? -1 : 1;
			List<LivingEntity> list = s == 0 ? teamA : teamB;
			String factionModelId = sideSign < 0 ? MODEL_WINE_FOX : MODEL_SNOW_FOX;
			for (int idx = 0; idx < teamSize; idx++) {
				Vec3d spawnPos = BadmintonPredictionCache.computeCourtGridSpot(court, sideSign, idx, teamSize);
				BlockPos spawnBlock = BlockPos.ofFloored(spawnPos);
				if (!LoadedArea.loaded(world, new net.minecraft.util.math.Box(spawnPos, spawnPos).expand(0.5))) continue;
				Vec3d toCenter = court.center.subtract(spawnPos);
				float yaw = (float) (MathHelper.atan2(toCenter.z, toCenter.x) * 57.29577951308232) - 90.0F;
				EntityMaid maid = new EntityMaid(world);
				maid.refreshPositionAndAngles(spawnPos.x, spawnPos.y, spawnPos.z, yaw, 0.0F);
				maid.initialize(world, world.getLocalDifficulty(spawnBlock), SpawnReason.COMMAND, null, null);
				maid.setModelId(factionModelId);
				maid.setYaw(yaw);
				maid.setHeadYaw(yaw);
				maid.bodyYaw = yaw;
				maid.setOwner(actor);
				maid.setInSittingPose(false);
				maid.setSchedule(MaidSchedule.ALL);
				maid.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.BADMINTON_RACKET));
				if (board == null) {
					maid.setStackInHand(Hand.OFF_HAND, new ItemStack(ModItems.SHUTTLECOCK, 1));
				}
				TaskManager.findTask(MaidBallSportsTask.UID).ifPresent(maid::setTask);
				maid.setAndSyncData(MaidPingPongExtension.PINGPONG_DATA,
						new MaidPingPongData(chosenDiff, MaidPingPongDrillMode.VERSUS));
				maid.addCommandTag(ARENA_MAID_TAG);
				if (world.spawnEntity(maid)) {
					maid.refreshBrain(world);
					MaidSportsMovement.playing(maid);
					list.add(maid);
				}
			}
		}
		if (board != null) {
			board.configureForBadminton();
			if (teamA.size() == 1 && teamB.size() == 1) {
				board.setSinglesPairAndStart(world, teamA.get(0), teamB.get(0), -1, true);
			} else {
				board.setNoRulesRostersAndStart(world, teamA, teamB, -1, true);
			}
		}
		return teamA.size() + teamB.size();
	}

	private static int discardBadmintonMaids(ServerWorld world, BadmintonCourtGeometry.CourtSpec court) {
		BadmintonPredictionCache.clear();
		Vec3d center = court != null ? court.center : Vec3d.ZERO;
		List<EntityMaid> maids = LoadedArea.entities(world,
				EntityMaid.class,
				Box.of(center, 72.0, 24.0, 72.0),
				m -> m != null && m.getCommandTags().contains(ARENA_MAID_TAG));
		for (int i = 0; i < maids.size(); i++) {
			maids.get(i).discard();
		}
		return maids.size();
	}

	private static int applyBadmintonSkins(ServerWorld world, BadmintonCourtGeometry.CourtSpec court,
										 ScoreboardBlockEntity board, String teamTarget, String rawModelId) {
		if (world == null || rawModelId == null || rawModelId.trim().isEmpty()) {
			return 0;
		}
		String resolvedModelId = resolveModelAlias(rawModelId);
		String teamKey = teamTarget == null ? "all" : teamTarget.trim().toLowerCase(Locale.ROOT);
		Set<EntityMaid> targets = new LinkedHashSet<EntityMaid>();
		Vec3d center = court != null ? court.center : (board != null ? Vec3d.ofCenter(board.getPos()) : null);
		if (center != null) {
			Vec3d uAxis = court != null ? court.uAxis() : new Vec3d(1.0, 0.0, 0.0);
			int sideA = board != null ? board.getSideSignA() : -1;
			List<EntityMaid> nearby = LoadedArea.entities(world,
					EntityMaid.class, Box.of(center, 72.0, 24.0, 72.0),
					m -> m != null && m.isAlive() && (m.getCommandTags().contains(ARENA_MAID_TAG)
							|| m.getMainHandStack().getItem() instanceof BadmintonRacketItem));
			for (int i = 0; i < nearby.size(); i++) {
				EntityMaid m = nearby.get(i);
				if ("all".equals(teamKey)) {
					targets.add(m);
				} else {
					int assigned = board != null ? board.assignedSideSign(m.getUuid()) : 0;
					if (assigned == 0) {
						assigned = m.getPos().subtract(center).dotProduct(uAxis) < 0.0 ? -1 : 1;
					}
					boolean isA = (assigned == sideA);
					if (("a".equals(teamKey) && isA) || ("b".equals(teamKey) && !isA)) {
						targets.add(m);
					}
				}
			}
		}
		int updated = 0;
		for (EntityMaid m : targets) {
			m.setModelId(resolvedModelId);
			updated++;
		}
		return updated;
	}

	private static String buildBadmintonDiagnostics(ServerWorld world, BadmintonCourtGeometry.CourtSpec court,
													ScoreboardBlockEntity board) {
		Vec3d center = court != null ? court.center : (board != null ? Vec3d.ofCenter(board.getPos()) : Vec3d.ZERO);
		List<EntityMaid> maids = LoadedArea.entities(world,
				EntityMaid.class, Box.of(center, 72.0, 24.0, 72.0), m -> m != null && m.isAlive());
		int taskBad = 0;
		int racket = 0;
		int shuttle = 0;
		for (int i = 0; i < maids.size(); i++) {
			EntityMaid m = maids.get(i);
			if (m.getTask() != null && MaidBallSportsTask.UID.equals(m.getTask().getUid())) {
				taskBad++;
			}
			if (m.getMainHandStack().getItem() instanceof BadmintonRacketItem) {
				racket++;
			}
			if (hasShuttlecock(m)) {
				shuttle++;
			}
		}
		List<ShuttlecockEntity> shuttles = LoadedArea.entities(world,
				ShuttlecockEntity.class, Box.of(center, 72.0, 256.0, 72.0), s -> !s.isRemoved());
		String sInfo = shuttles.isEmpty() ? "none"
				: String.format(Locale.ROOT, "pos=(%.1f,%.1f,%.1f),await=%s,age=%d",
				shuttles.get(0).getX(), shuttles.get(0).getY(), shuttles.get(0).getZ(),
				shuttles.get(0).isAwaitingServe(), shuttles.get(0).age);
		return String.format(Locale.ROOT,
				"maids=%d, taskBadminton=%d, racket=%d, hasShuttle=%d\nshuttle=%s",
				maids.size(), taskBad, racket, shuttle, sInfo);
	}

	public static boolean hasShuttlecock(EntityMaid maid) {
		if (maid == null) {
			return false;
		}
		if (maid.getOffHandStack().isOf(ModItems.SHUTTLECOCK)) {
			return true;
		}
		return bridge != null && bridge.hasShuttlecockInInv(maid);
	}

	public static boolean consumeShuttlecock(EntityMaid maid) {
		return !consumeShuttlecockStack(maid).isEmpty();
	}

	public static ItemStack consumeShuttlecockStack(EntityMaid maid) {
		if (maid == null) {
			return ItemStack.EMPTY;
		}
		ItemStack offhand = maid.getOffHandStack();
		if (offhand.isOf(ModItems.SHUTTLECOCK)) {
			ItemStack one = offhand.copy();
			one.setCount(1);
			offhand.decrement(1);
			return one;
		}
		return bridge != null ? bridge.consumeShuttlecockStackInInv(maid) : ItemStack.EMPTY;
	}

	/** 检查女仆背包与副手内是否持有至少 1 颗乒乓球（无球则不发球）。 */
	public static boolean hasPingPongBall(EntityMaid maid) {
		if (maid == null) {
			return false;
		}
		if (maid.getOffHandStack().isOf(ModItems.PINGPONG_BALL)) {
			return true;
		}
		return bridge != null && bridge.hasPingPongBallInInv(maid);
	}

	/** 从女仆背包或副手中取出 1 颗乒乓球用于发球；没有球返回 false。 */
	public static boolean consumePingPongBall(EntityMaid maid) {
		return !consumePingPongBallStack(maid).isEmpty();
	}

	public static ItemStack consumePingPongBallStack(EntityMaid maid) {
		if (maid == null) {
			return ItemStack.EMPTY;
		}
		ItemStack offhand = maid.getOffHandStack();
		if (offhand.isOf(ModItems.PINGPONG_BALL)) {
			ItemStack one = offhand.copy();
			one.setCount(1);
			offhand.decrement(1);
			return one;
		}
		return bridge != null ? bridge.consumePingPongBallStackInInv(maid) : ItemStack.EMPTY;
	}

	public static int countMaidMatchBalls(EntityMaid maid, BlockPos boardPos, UUID sessionUuid) {
		if (maid == null) {
			return 0;
		}
		int total = 0;
		ItemStack off = maid.getOffHandStack();
		if (MatchBallHelper.matchesSession(off, boardPos, sessionUuid)) {
			total += off.getCount();
		}
		ItemStack main = maid.getMainHandStack();
		if (main != off && MatchBallHelper.matchesSession(main, boardPos, sessionUuid)) {
			total += main.getCount();
		}
		if (bridge != null) {
			total += bridge.countMatchingInInv(maid, stack -> MatchBallHelper.matchesSession(stack, boardPos, sessionUuid));
		}
		return total;
	}

	public static void reclaimInvalidMatchBallsForMaid(EntityMaid maid) {
		if (maid != null && !maid.getWorld().isClient) {
			reclaimMatchBallsOnMaid(maid, null, null, true, 0);
		}
	}

	public static int reclaimMatchBallsOnMaid(EntityMaid maid, BlockPos filterBoardPos, UUID filterSessionUuid,
											   boolean removeOnlyInvalid, int maxKeep) {
		if (maid == null) {
			return 0;
		}
		java.util.function.Predicate<ItemStack> shouldRemove = stack -> {
			if (!MatchBallHelper.isMatchBall(stack)) {
				return false;
			}
			if (removeOnlyInvalid) {
				return !MatchBallHelper.isValidHeldMatchBall(maid.getWorld(), maid, stack);
			}
			if (filterBoardPos == null && filterSessionUuid == null) {
				return true;
			}
			return MatchBallHelper.matchesSession(stack, filterBoardPos, filterSessionUuid)
					|| !MatchBallHelper.isValidHeldMatchBall(maid.getWorld(), maid, stack);
		};
		ItemStack preserved = ItemStack.EMPTY;
		if (maxKeep > 0) {
			ItemStack off = maid.getOffHandStack();
			ItemStack main = maid.getMainHandStack();
			int offCnt = shouldRemove.test(off) ? off.getCount() : 0;
			int mainCnt = (main != off && shouldRemove.test(main)) ? main.getCount() : 0;
			int invCnt = bridge != null ? bridge.countMatchingInInv(maid, shouldRemove) : 0;
			if (offCnt + mainCnt + invCnt <= maxKeep) {
				return 0;
			}
			if (offCnt > 0) {
				preserved = off.copy();
				preserved.setCount(1);
			} else if (mainCnt > 0) {
				preserved = main.copy();
				preserved.setCount(1);
			} else if (invCnt > 0 && bridge != null) {
				return bridge.reclaimMatchingInInv(maid, shouldRemove, maxKeep);
			}
		}

		int removed = 0;
		if (shouldRemove.test(maid.getOffHandStack())) {
			removed += maid.getOffHandStack().getCount();
			maid.setStackInHand(Hand.OFF_HAND, ItemStack.EMPTY);
		}
		if (shouldRemove.test(maid.getMainHandStack())) {
			removed += maid.getMainHandStack().getCount();
			maid.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
		}
		if (bridge != null) {
			removed += bridge.reclaimMatchingInInv(maid, shouldRemove, 0);
		}
		if (!preserved.isEmpty()) {
			if (maid.getOffHandStack().isEmpty()) {
				maid.setStackInHand(Hand.OFF_HAND, preserved);
			} else {
				ItemsUtil.giveItemToMaid(maid, preserved);
			}
			removed = Math.max(0, removed - 1);
		}
		return removed;
	}
}
