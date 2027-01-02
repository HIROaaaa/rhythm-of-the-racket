package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.CardTableSpectators;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Client-side read-only spectator controller for {@link CardTableBlockEntity} covering all
 * 10 tabletop games (Spirit Folios, Dou Dizhu, Eleven Points, Blackjack, UNO, Texas Hold'em,
 * Zha Jin Hua, Aeroplane Chess, Monopoly, and Starlight Party).
 */
public final class CardSpectatorClient {
    private static BlockPos activePos;

    private CardSpectatorClient() {
    }

    public static void register() {
        CardTableBlockEntity.clientSpectating = CardSpectatorClient::isSpectating;
        BallSportsServices.client().registerS2C(CardTableBlockEntity.SPECTATE, buf -> {
            final BlockPos pos = buf.readBlockPos();
            final boolean active = buf.readBoolean();
            final int reason = buf.readUnsignedByte();
            final MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> onSpectatePacket(mc, pos, active, reason));
        });
        BallSportsServices.client().registerEndClientTick(CardSpectatorClient::onClientTick);
    }

    public static void reset() {
        activePos = null;
    }

    public static boolean isSpectating() {
        return activePos != null;
    }

    public static boolean isSpectating(BlockPos pos) {
        return activePos != null && activePos.equals(pos);
    }

    public static BlockPos activePos() {
        return activePos;
    }

    public static CardTableBlockEntity activeTable(MinecraftClient mc) {
        if (activePos == null || mc == null || mc.world == null || !mc.world.isChunkLoaded(activePos)) {
            return null;
        }
        BlockEntity be = LoadedBlocks.entity(mc.world, activePos);
        if (be instanceof CardTableBlockEntity && !be.isRemoved()) {
            return (CardTableBlockEntity) be;
        }
        return null;
    }

    private static void onSpectatePacket(MinecraftClient mc, BlockPos pos, boolean active, int reason) {
        if (mc == null || mc.player == null || mc.world == null) {
            reset();
            return;
        }
        if (active) {
            if (!mc.world.isChunkLoaded(pos)) return;
            BlockEntity be = LoadedBlocks.entity(mc.world, pos);
            if (!(be instanceof CardTableBlockEntity) || be.isRemoved()) return;
            CardTableBlockEntity table = (CardTableBlockEntity) be;
            activePos = pos;
            table.clearPrivateViews();
            if (!(mc.currentScreen instanceof CardSpectatorScreen)
                    || !pos.equals(((CardSpectatorScreen) mc.currentScreen).tablePos())) {
                mc.setScreen(new CardSpectatorScreen(table));
            }
            mc.player.sendMessage(Text.translatable("card.ballsports.spectate.entered"), true);
            return;
        }

        // Ignore stale switch-away notice if we already moved to another spectated table.
        if (activePos != null && !activePos.equals(pos)) {
            return;
        }
        clearLocal(mc, true);
        if (reason == CardTableSpectators.REASON_OUT_OF_RANGE) {
            mc.player.sendMessage(Text.translatable("card.ballsports.spectate.out_of_range"), true);
        } else if (reason == CardTableSpectators.REASON_MATCH_ENDED) {
            mc.player.sendMessage(Text.translatable("card.ballsports.spectate.match_ended"), true);
        } else if (reason == CardTableSpectators.REASON_TABLE_RESET) {
            mc.player.sendMessage(Text.translatable("card.ballsports.spectate.table_reset"), true);
        } else if (reason == CardTableSpectators.REASON_LEFT) {
            mc.player.sendMessage(Text.translatable("card.ballsports.spectate.left"), true);
        }
    }

    private static void onClientTick(MinecraftClient mc) {
        if (activePos == null) return;
        if (mc == null || mc.player == null || mc.world == null || !mc.player.isAlive()
                || mc.player.getVehicle() != null) {
            requestExit(mc);
            return;
        }
        CardTableBlockEntity table = activeTable(mc);
        if (table == null || table.seat(mc.player.getUuid()) >= 0
                || !CardTableSpectators.isWithinRange(mc.player.squaredDistanceTo(Vec3d.ofCenter(activePos)))) {
            requestExit(mc);
            return;
        }
        if (mc.currentScreen == null) {
            mc.setScreen(new CardSpectatorScreen(table));
        }
    }

    /** Sends an explicit leave packet to the server and immediately restores local movement &amp; camera. */
    public static void requestExit(MinecraftClient mc) {
        BlockPos pos = activePos;
        clearLocal(mc, true);
        if (pos != null && mc != null && mc.player != null && mc.getNetworkHandler() != null) {
            BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION, buf -> {
                buf.writeBlockPos(pos);
                buf.writeInt(0);
                buf.writeByte(CardTableBlockEntity.ACTION_SPECTATE_LEAVE);
            });
        }
    }

    static void clearLocal(MinecraftClient mc, boolean closeScreen) {
        activePos = null;
        TableTopDownCamera.reset();
        if (closeScreen && mc != null && mc.currentScreen instanceof CardSpectatorScreen) {
            mc.setScreen(null);
        }
    }
}
