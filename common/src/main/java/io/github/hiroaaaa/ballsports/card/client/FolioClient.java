package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioPlayAnim;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

/**
 * Client-side Spirit Folios networking, auto-popup window coordination, formatting helpers,
 * and seated maid card-holding / acting poses (compatible with YSM / GeckoLib / Bedrock).
 */
public final class FolioClient {
    private static Runnable codex;

    public static void registerCodex(Runnable opener) { codex = opener; }
    static void openCodex() { codex.run(); }

    private static BlockPos dismissedTable;
    private static long dismissedKey = Long.MIN_VALUE;

    private static BlockPos aimTablePos;
    private static int aimTargetMask;
    private static boolean aimOffensive = true;
    private static int aimSnappedSeat = -1;
    private static int hoveredTableSeat = -1;

    private FolioClient() {
    }

    public static void register() {
        BallSportsServices.client().registerEndClientTick(FolioAnimPlayer::onClientTick);
        BallSportsServices.client().registerS2C(CardTableBlockEntity.FOLIO_VIEW, buf -> {
            final BlockPos pos = buf.readBlockPos();
            final int version = buf.readInt();
            final int[] data = buf.readIntArray(8192);
            final MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null || mc.player == null || !mc.world.isChunkLoaded(pos)) return;
                BlockEntity be = mc.world.getBlockEntity(pos);
                if (be instanceof CardTableBlockEntity) {
                    RoundScreen.trackPrivateView((CardTableBlockEntity) be);
                    ((CardTableBlockEntity) be).receiveFolioPrivate(mc.player.getUuid(), version, data);
                }
            });
        });
        BallSportsServices.client().registerS2C(CardTableBlockEntity.FOLIO_ANIM, buf -> {
            final BlockPos pos = buf.readBlockPos();
            final int seq = buf.readVarInt();
            final FolioPlayAnim.Style style = FolioPlayAnim.Style.byOrdinal(buf.readUnsignedByte());
            final int actorSeat = buf.readByte();
            final int targetSeat = buf.readByte();
            final int targetMask = buf.readUnsignedByte();
            final int cardKindIndex = buf.readByte();
            final int cardOreIndex = buf.readByte();
            final int skillKindOrdinal = buf.readByte();
            final MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null || mc.player == null) return;
                FolioAnimPlayer.enqueue(pos, new FolioPlayAnim.Cue(
                        seq, style, actorSeat, targetSeat, targetMask,
                        cardKindIndex, cardOreIndex, skillKindOrdinal));
            });
        });
        // Reserved channel for future fixed custom maid voice/subtitles; AI-generated dialogue is disabled.
        BallSportsServices.client().registerS2C(CardTableBlockEntity.FOLIO_DIALOGUE, buf -> {
            buf.readBlockPos();
            buf.readUnsignedByte();
            buf.readString(64);
            buf.readInt();
            buf.readString(64);
            buf.readBoolean();
        });
    }

    public static void reset() {
        dismissedTable = null;
        dismissedKey = Long.MIN_VALUE;
        clearAimHighlight();
        FolioAnimPlayer.reset();
    }

    static void updateAimHighlight(BlockPos pos, int mask, boolean offensive, int snappedSeat, int hoveredSeat) {
        aimTablePos = pos;
        aimTargetMask = mask;
        aimOffensive = offensive;
        aimSnappedSeat = snappedSeat;
        hoveredTableSeat = hoveredSeat;
    }

    static void clearAimHighlight() {
        aimTablePos = null;
        aimTargetMask = 0;
        aimOffensive = true;
        aimSnappedSeat = -1;
        hoveredTableSeat = -1;
    }

    static int aimTargetMaskFor(BlockPos pos) {
        return pos != null && pos.equals(aimTablePos) ? aimTargetMask : 0;
    }

    static boolean aimOffensiveFor(BlockPos pos) {
        return pos != null && pos.equals(aimTablePos) && aimOffensive;
    }

    static int aimSnappedSeatFor(BlockPos pos) {
        return pos != null && pos.equals(aimTablePos) ? aimSnappedSeat : -1;
    }

    static int hoveredSeatFor(BlockPos pos) {
        return pos != null && pos.equals(aimTablePos) ? hoveredTableSeat : -1;
    }

    static long windowKey(FolioSyncSnapshot.PrivateView pv) {
        if (pv == null) return Long.MIN_VALUE;
        return (((long) pv.stateSeq) << 12) | ((pv.selecting ? 1L : 0L) << 10) | (pv.windowOrdinal & 0xFFL);
    }

    static void markDismissed(CardTableBlockEntity table, FolioSyncSnapshot.PrivateView pv) {
        dismissedTable = table == null ? null : table.getPos();
        dismissedKey = table == null || pv == null ? Long.MIN_VALUE : windowKey(pv);
    }

    static void clearDismissed() {
        dismissedTable = null;
        dismissedKey = Long.MIN_VALUE;
    }

    static void tick(MinecraftClient mc, CardTableBlockEntity table) {
        if (table == null || table.folios == null || !table.playing() || table.pause.paused()) {
            return;
        }
        if (mc.currentScreen != null || mc.player == null) {
            return;
        }
        FolioSyncSnapshot.PrivateView pv = table.foliosPrivate(mc.player.getUuid());
        if (pv == null || !pv.hasWindow()) {
            return;
        }
        long key = windowKey(pv);
        if (table.getPos().equals(dismissedTable) && key == dismissedKey) {
            return;
        }
        mc.setScreen(new FolioActionScreen(table));
    }

    static boolean reopenIfMyWindow(MinecraftClient mc, CardTableBlockEntity table) {
        if (table == null || table.folios == null || !table.playing() || table.pause.paused() || mc.player == null) {
            return false;
        }
        FolioSyncSnapshot.PrivateView pv = table.foliosPrivate(mc.player.getUuid());
        if (pv == null || !pv.hasWindow()) {
            return false;
        }
        clearDismissed();
        mc.setScreen(new FolioActionScreen(table));
        return true;
    }

    static void sendAction(CardTableBlockEntity table, int stateSeq, Action action) {
        if (table == null || action == null) return;
        clearDismissed();
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.FOLIO_ACTION, buf -> {
            buf.writeBlockPos(table.getPos());
            buf.writeInt(stateSeq);
            buf.writeByte(action.kind.ordinal());
            buf.writeVarInt(action.card);
            buf.writeVarInt(action.target);
            buf.writeVarInt(action.other);
            buf.writeVarInt(action.option);
        });
    }

    static void sendDraft(CardTableBlockEntity table, int stateSeq, int traitOrdinal) {
        if (table == null) return;
        clearDismissed();
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.FOLIO_ACTION, buf -> {
            buf.writeBlockPos(table.getPos());
            buf.writeInt(stateSeq);
            buf.writeByte(CardTableBlockEntity.FOLIO_KIND_DRAFT);
            buf.writeVarInt(-1);
            buf.writeVarInt(-1);
            buf.writeVarInt(-1);
            buf.writeVarInt(traitOrdinal);
        });
    }

    static EntityAnimCache.BonePose pose(CardTableBlockEntity table, LivingEntity e) {
        FolioSyncSnapshot.PublicView pub = table.foliosPublic;
        if (pub == null || e == null || e.getWorld() == null) return null;
        int seat = table.seatOf(e.getUuid());
        if (seat < 0 || seat >= 4) return null;
        long now = e.getWorld().getTime();
        if (!pub.active && pub.result() != GameMode.Result.PLAYING) {
            int team = pub.seats[seat].team;
            boolean win = (pub.result() == GameMode.Result.RED && team == 0)
                    || (pub.result() == GameMode.Result.BLUE && team == 1);
            return buildPose(e.age % 32, !win, win);
        }
        long dmgAge = now - pub.lastDamagedTick;
        if (seat == pub.lastDamagedSeat && dmgAge >= 0 && dmgAge < 18) {
            return buildPose(dmgAge * 1.7f, true, false);
        }
        long actAge = now - pub.lastActionTick;
        if (seat == pub.lastActionSeat && actAge >= 0 && actAge < 18) {
            return buildPose(actAge * 1.7f, false, false);
        }
        // Baseline UNO-style seated card-holding pose so opposite maids visibly hold their 3D card fan.
        if (pub.active && !pub.selecting && pub.seats[seat].alive && pub.seats[seat].handCount > 0) {
            EntityAnimCache.BonePose hold = new EntityAnimCache.BonePose();
            hold.leftArmRotX = -1.16f + 0.02f * (float) Math.sin(e.age * 0.11);
            hold.leftArmRotY = 0.22f;
            hold.rightArmRotX = -0.82f;
            hold.rightArmRotY = -0.22f;
            return hold;
        }
        return null;
    }

    private static EntityAnimCache.BonePose buildPose(float age, boolean sad, boolean cheer) {
        if (age < 0 || age > 32) return null;
        EntityAnimCache.BonePose p = new EntityAnimCache.BonePose();
        float w = (float) Math.sin(Math.PI * age / 32.0);
        if (sad) {
            p.hasHeadOverride = true;
            p.headWorldRotX = 0.62f * w;
            p.bodyRotX = 0.25f * w;
            p.rightArmRotZ = 0.12f * w;
        } else if (cheer) {
            p.hasHeadOverride = true;
            p.headWorldRotX = 0.16f * w * (float) Math.sin(age * 0.8);
            p.rightArmRotX = -2.35f * w;
            p.rightArmRotZ = 0.40f * w * (float) Math.sin(age);
            p.leftArmRotX = -1.45f * w;
        } else {
            p.leftArmRotX = -1.15f;
            p.leftArmRotY = 0.20f;
            p.bodyRotX = 0.16f * w;
            p.rightArmRotX = -0.82f - 0.88f * w;
            p.rightForeArmRotX = -0.32f * w;
        }
        return p;
    }

    static String seatName(CardTableBlockEntity table, MinecraftClient mc, int seat) {
        if (seat < 0 || seat >= 4) return "?";
        if (table.virtualAiSeat(seat)) {
            return Text.translatable("ballsports.virtual_ai.name", seat + 1).getString();
        }
        if (table.maidSeat(seat)) {
            return table.maidName(seat);
        }
        UUID id = table.occupant(seat);
        PlayerEntity player = id == null || mc.world == null ? null : mc.world.getPlayerByUuid(id);
        return player == null ? Text.translatable("ballsports.virtual_ai.name", seat + 1).getString()
                : player.getName().getString();
    }

    static String cardName(int kindIndex) {
        FolioId id = FolioSyncSnapshot.kindByIndex(kindIndex);
        if (id == null) return "?";
        return Text.translatable("folio.ballsports.card." + id.path).getString();
    }

    static String cardShortName(int kindIndex) {
        FolioId id = FolioSyncSnapshot.kindByIndex(kindIndex);
        if (id == null) return "?";
        return Text.translatable("folio.ballsports.short." + id.path).getString();
    }

    static String cardDesc(int kindIndex) {
        FolioId id = FolioSyncSnapshot.kindByIndex(kindIndex);
        if (id == null) return "";
        return Text.translatable("folio.ballsports.card_desc." + id.path).getString();
    }

    static String oreCraftHint(Card.Ore ore) {
        if (ore == null) return "";
        return Text.translatable("folio.ballsports.ore_craft." + ore.name().toLowerCase(Locale.ROOT)).getString();
    }

    static String craftRecipeName(Card.Ore ore) {
        if (ore == null) return "";
        return Text.translatable("folio.ballsports.craft.name." + ore.name().toLowerCase(Locale.ROOT)).getString();
    }

    static String craftRecipeShort(Card.Ore ore) {
        if (ore == null) return "";
        return Text.translatable("folio.ballsports.craft.short." + ore.name().toLowerCase(Locale.ROOT)).getString();
    }

    static String craftRefTag(Card.Ore ore) {
        if (ore == null) return "";
        return Text.translatable("folio.ballsports.craft.ref." + ore.name().toLowerCase(Locale.ROOT)).getString();
    }

    static String oreShort(Card.Ore ore) {
        if (ore == null) return "";
        return Text.translatable("folio.ballsports.ore_short." + ore.name().toLowerCase(Locale.ROOT)).getString();
    }

    static String oreName(Card.Ore ore) {
        if (ore == null) return "";
        return Text.translatable("folio.ballsports.ore." + ore.name().toLowerCase(Locale.ROOT)).getString();
    }

    static int oreColor(Card.Ore ore) {
        if (ore == null) return 0xCCCCCC;
        switch (ore) {
            case EMERALD: return 0x3BD67C;
            case REDSTONE: return 0xEE5353;
            case LAPIS: return 0x4E94FF;
            case AMETHYST: return 0xC174FF;
            default: return 0xCCCCCC;
        }
    }

    static int cardTint(FolioId kind) {
        if (kind == null) return 0x263547;
        if (kind.equals(Card.ATTACK)) return 0x5B252B;
        if (kind.equals(Card.BLOCK)) return 0x234463;
        if (kind.equals(Card.APPLE)) return 0x62491B;
        if (kind.equals(Card.WEB) || kind.equals(Card.HUNGER) || kind.equals(Card.STORM)) return 0x462B61;
        if (kind.equals(Card.CROSSBOW) || kind.equals(Card.SWORD) || kind.equals(Card.TRIDENT)
                || kind.equals(Card.PLATE) || kind.equals(Card.TOTEM)
                || kind.equals(Card.HORSE) || kind.equals(Card.CAMEL)) {
            return 0x1F4D47;
        }
        return 0x243B56;
    }

    static String cardCategoryLabel(FolioId kind) {
        if (kind == null) return "";
        return Text.translatable("folio.ballsports.cat." +
                io.github.hiroaaaa.ballsports.card.FolioCatalog.category(kind)).getString();
    }

    static String traitName(MatchConfig.Trait trait) {
        if (trait == null || trait == MatchConfig.Trait.NONE) {
            return Text.translatable("folio.ballsports.trait.random").getString();
        }
        return Text.translatable("folio.ballsports.trait." + trait.name().toLowerCase(Locale.ROOT)).getString();
    }

    static String traitRole(MatchConfig.Trait trait) {
        if (trait == null || trait == MatchConfig.Trait.NONE) return "";
        return Text.translatable("folio.ballsports.role." + trait.name().toLowerCase(Locale.ROOT)).getString();
    }

    static String traitDesc(MatchConfig.Trait trait) {
        if (trait == null || trait == MatchConfig.Trait.NONE) return "";
        return Text.translatable("folio.ballsports.desc." + trait.name().toLowerCase(Locale.ROOT)).getString();
    }

    static String skillName(Action.Kind kind) {
        if (kind == null) return "";
        return Text.translatable("folio.ballsports.skill." + kind.name().toLowerCase(Locale.ROOT)).getString();
    }

    static String dimensionName(FolioContent.Dimension dim) {
        if (dim == null) return "";
        return Text.translatable("folio.ballsports.dim." + dim.name().toLowerCase(Locale.ROOT)).getString();
    }

    static int dimensionColor(FolioContent.Dimension dim) {
        if (dim == null) return 0x45C987;
        switch (dim) {
            case NETHER: return 0xE65C4C;
            case END: return 0xB87AFF;
            default: return 0x45C987;
        }
    }

    static String weatherName(FolioContent.Weather weather) {
        FolioContent.Weather safe = weather == null ? FolioContent.Weather.CLEAR : weather;
        return Text.translatable("folio.ballsports.weather." + safe.name().toLowerCase(Locale.ROOT)).getString();
    }

    static String weatherIcon(FolioContent.Weather weather) {
        if (weather == FolioContent.Weather.NIGHT) return "☾";
        if (weather == FolioContent.Weather.THUNDER) return "⚡";
        return "☀";
    }

    static int weatherColor(FolioContent.Weather weather) {
        if (weather == FolioContent.Weather.NIGHT) return 0x9AB4FF;
        if (weather == FolioContent.Weather.THUNDER) return 0x70E6FF;
        return 0xFFE27A;
    }

    static String xpEnchantName(int option) {
        if (option == 1) return Text.translatable("folio.ballsports.xp_opt.1").getString();
        if (option == 2) return Text.translatable("folio.ballsports.xp_opt.2").getString();
        if (option == 3) return Text.translatable("folio.ballsports.xp_opt.3").getString();
        return skillName(Action.Kind.XP_ENCHANT);
    }

    static String windowPrompt(FolioSyncSnapshot.PublicView pub, FolioSyncSnapshot.PrivateView pv,
                               CardTableBlockEntity table, MinecraftClient mc) {
        if (pv == null) return "";
        if (pv.selecting) {
            return Text.translatable(pv.draftSelectedOrdinal < 0
                    ? "folio.ballsports.draft.header_pick" : "folio.ballsports.draft.header_wait").getString();
        }
        if (pv.window() == null) return "";
        ResolverStack.Window w = pv.window();
        String key = "folio.ballsports.window." + w.name().toLowerCase(Locale.ROOT);
        String targetStr = pv.target >= 0 && pv.target < 4 ? ("#" + (pv.target + 1) + " " + seatName(table, mc, pv.target)) : "";
        String effStr = pub != null && pub.effectKind >= 0 ? cardName(pub.effectKind) : "";
        if (w == ResolverStack.Window.MILK) {
            return Text.translatable(key, effStr, pub == null ? 0 : pub.counterDepth).getString();
        }
        if (w == ResolverStack.Window.RESCUE || w == ResolverStack.Window.GUARD
                || w == ResolverStack.Window.FOLLOW_UP || w == ResolverStack.Window.TRADE
                || w == ResolverStack.Window.OFFER) {
            return Text.translatable(key, targetStr).getString();
        }
        if (w == ResolverStack.Window.PLAY) {
            return Text.translatable(key, pv.remaining, pv.cap).getString();
        }
        return Text.translatable(key).getString();
    }

    static String formatEvent(FolioSyncSnapshot.PublicEvent ev, CardTableBlockEntity table, MinecraftClient mc) {
        String actor = ev.seat >= 0 && ev.seat < 4 ? ("#" + (ev.seat + 1) + " " + seatName(table, mc, ev.seat)) : "";
        switch (ev.eventType) {
            case FolioSyncSnapshot.EVT_USE:
                return Text.translatable("folio.ballsports.evt.use", actor, cardName(ev.value)).getString();
            case FolioSyncSnapshot.EVT_DAMAGE:
                return Text.translatable("folio.ballsports.evt.damage", actor, ev.value).getString();
            case FolioSyncSnapshot.EVT_HEAL:
                return Text.translatable("folio.ballsports.evt.heal", actor, ev.value).getString();
            case FolioSyncSnapshot.EVT_SKILL: {
                Action.Kind[] all = Action.Kind.values();
                String s = ev.value >= 0 && ev.value < all.length ? skillName(all[ev.value]) : "";
                return Text.translatable("folio.ballsports.evt.skill", actor, s).getString();
            }
            case FolioSyncSnapshot.EVT_CRAFT: {
                Card.Ore[] ores = Card.Ore.values();
                String o = ev.value >= 0 && ev.value < ores.length ? oreName(ores[ev.value]) : "";
                return Text.translatable("folio.ballsports.evt.craft", actor, o).getString();
            }
            case FolioSyncSnapshot.EVT_DIMENSION: {
                FolioContent.Dimension[] dims = FolioContent.Dimension.values();
                String d = ev.value >= 0 && ev.value < dims.length ? dimensionName(dims[ev.value]) : "";
                return Text.translatable("folio.ballsports.evt.dimension", d).getString();
            }
            case FolioSyncSnapshot.EVT_DEATH:
                return Text.translatable("folio.ballsports.evt.death", actor).getString();
            case FolioSyncSnapshot.EVT_RESCUED:
                return Text.translatable("folio.ballsports.evt.rescued", actor).getString();
            case FolioSyncSnapshot.EVT_COUNTER:
                return Text.translatable("folio.ballsports.evt.counter", actor).getString();
            case FolioSyncSnapshot.EVT_SHUFFLE:
                return Text.translatable("folio.ballsports.evt.shuffle", ev.value).getString();
            case FolioSyncSnapshot.EVT_RESULT: {
                GameMode.Result[] res = GameMode.Result.values();
                GameMode.Result r = ev.value >= 0 && ev.value < res.length ? res[ev.value] : GameMode.Result.DRAW;
                return Text.translatable("folio.ballsports.result." + r.name().toLowerCase(Locale.ROOT)).getString();
            }
            case FolioSyncSnapshot.EVT_TIMEOUT:
                return Text.translatable("folio.ballsports.evt.timeout", actor).getString();
            case FolioSyncSnapshot.EVT_WEATHER: {
                FolioContent.Weather[] ws = FolioContent.Weather.values();
                FolioContent.Weather w = ev.value >= 0 && ev.value < ws.length ? ws[ev.value] : FolioContent.Weather.CLEAR;
                return Text.translatable("folio.ballsports.evt.weather", weatherIcon(w) + " " + weatherName(w)).getString();
            }
            case FolioSyncSnapshot.EVT_XP_ENCHANT:
                return Text.translatable("folio.ballsports.evt.xp_enchant", actor, xpEnchantName(ev.value)).getString();
            case FolioSyncSnapshot.EVT_TOTEM:
                return Text.translatable("folio.ballsports.evt.totem", actor).getString();
            default:
                return "";
        }
    }
}
