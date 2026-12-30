package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper;
import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SeatSafetyHelperTest {

    @Test
    void safeExitIndexSelectsFirstFullySafeCandidateOrReturnsNegativeOne() {
        int chosen = SeatSafetyHelper.selectSafeExitIndex(
                new boolean[]{true, true, true},
                new boolean[]{false, true, true},
                new boolean[]{true, false, true});
        assertEquals(2, chosen);

        int none = SeatSafetyHelper.selectSafeExitIndex(
                new boolean[]{true, false},
                new boolean[]{true, true},
                new boolean[]{false, true});
        assertEquals(-1, none);
    }

    @Test
    void fallbackCoordsStandOutsideTableWithoutDividingByZero() {
        double[] south = SeatSafetyHelper.fallbackStandCoords(10.5, 64, 20.5, 10.5, 22.0, 1.8);
        assertEquals(10.5, south[0], 1e-4);
        assertEquals(64.05, south[1], 1e-4);
        assertTrue(south[2] > 22.0);

        double[] center = SeatSafetyHelper.fallbackStandCoords(10.5, 64, 20.5, 10.5, 20.5, 1.8);
        assertEquals(10.5, center[0], 1e-4);
        assertEquals(64.05, center[1], 1e-4);
        assertEquals(22.3, center[2], 1e-4);
    }

    @Test
    void playerOccupiedSeatAnchorsNeverSerializeIntoChunkNbt() {
        assertFalse(SeatSafetyHelper.shouldSerializeSeatEntity((Entity) null, false));
        assertFalse(SeatSafetyHelper.shouldSerializeSeatEntity((Entity) null, true));
    }

    @Test
    void applySavedStandStateStripsRootVehicleAndWritesStandingPose() {
        NbtCompound playerTag = new NbtCompound();
        NbtCompound rootVehicle = new NbtCompound();
        rootVehicle.put("Entity", new NbtCompound());
        playerTag.put("RootVehicle", rootVehicle);
        playerTag.put("Pos", SeatSafetyHelper.toNbtDoubleList(10.5, 64.5, 20.5));
        playerTag.put("Motion", SeatSafetyHelper.toNbtDoubleList(0.2, -0.5, -0.3));
        playerTag.putFloat("FallDistance", 3.5F);

        assertTrue(SeatSafetyHelper.applySavedStandState(playerTag, 12.5, 64.05, 22.5));
        assertFalse(playerTag.contains("RootVehicle"));

        NbtList pos = playerTag.getList("Pos", NbtElement.DOUBLE_TYPE);
        assertEquals(3, pos.size());
        assertEquals(12.5, pos.getDouble(0), 1e-6);
        assertEquals(64.05, pos.getDouble(1), 1e-6);
        assertEquals(22.5, pos.getDouble(2), 1e-6);

        NbtList motion = playerTag.getList("Motion", NbtElement.DOUBLE_TYPE);
        assertEquals(0.0, motion.getDouble(0), 1e-6);
        assertEquals(0.0, motion.getDouble(1), 1e-6);
        assertEquals(0.0, motion.getDouble(2), 1e-6);
        assertEquals(0.0F, playerTag.getFloat("FallDistance"), 1e-6F);
        assertFalse(SeatSafetyHelper.applySavedStandState(null, 0, 0, 0));
    }

    @Test
    void stripLegacySeatRootVehicleRemovesEmptyAndModSeatsAndPreservesOtherVehicles() {
        String[] strippedIds = {
                "",
                SeatSafetyHelper.CARD_SEAT_ID,
                SeatSafetyHelper.MAHJONG_SEAT_ID,
                SeatSafetyHelper.XIANGQI_SEAT_ID
        };
        for (String id : strippedIds) {
            NbtCompound playerTag = new NbtCompound();
            NbtCompound rootVehicle = new NbtCompound();
            NbtCompound entityTag = new NbtCompound();
            if (!id.isEmpty()) {
                entityTag.putString("id", id);
            }
            rootVehicle.put("Entity", entityTag);
            playerTag.put("RootVehicle", rootVehicle);

            assertTrue(SeatSafetyHelper.stripLegacySeatRootVehicle(playerTag), "Expected strip for id=" + id);
            assertFalse(playerTag.contains("RootVehicle"), "RootVehicle should be removed for id=" + id);
        }

        NbtCompound boatSave = new NbtCompound();
        NbtCompound boatRoot = new NbtCompound();
        NbtCompound boatEntity = new NbtCompound();
        boatEntity.putString("id", "minecraft:boat");
        boatRoot.put("Entity", boatEntity);
        boatSave.put("RootVehicle", boatRoot);

        assertFalse(SeatSafetyHelper.stripLegacySeatRootVehicle(boatSave));
        assertTrue(boatSave.contains("RootVehicle"));
        assertFalse(SeatSafetyHelper.shouldStripRootVehicleNbt(false, "minecraft:boat"));
        assertTrue(SeatSafetyHelper.shouldStripRootVehicleNbt(true, "minecraft:boat"));
    }

    @Test
    void disconnectAndCleanLoginAvoidRedundantTeleports() {
        assertTrue(SeatSafetyHelper.shouldSendDismountTeleport(false, false));
        assertFalse(SeatSafetyHelper.shouldSendDismountTeleport(true, false));
        assertFalse(SeatSafetyHelper.shouldSendDismountTeleport(false, true));
        assertFalse(SeatSafetyHelper.shouldSendDismountTeleport(true, true));

        assertFalse(SeatSafetyHelper.shouldRunLoginSafetyDismount(false));
        assertTrue(SeatSafetyHelper.shouldRunLoginSafetyDismount(true));
    }

    @Test
    void tableTopDownMathResetClearsActiveCameraLock() {
        TableTopDownMath.State state = new TableTopDownMath.State();
        state.updateSession(true, 1, 10, 64, 20, 0);
        assertTrue(state.toggle());
        assertTrue(state.isEnabled());
        state.reset();
        assertFalse(state.isEnabled());
    }

    @Test
    void missingTableDeadPassengerAndReassignedSeatsInvalidateAnchors() {
        assertTrue(SeatSafetyHelper.registeredSeat(1, 1, true, true));
        assertFalse(SeatSafetyHelper.registeredSeat(1, 1, true, false));
        assertFalse(SeatSafetyHelper.registeredSeat(1, 1, false, true));
        assertFalse(SeatSafetyHelper.registeredSeat(1, -1, true, true));
        assertFalse(SeatSafetyHelper.registeredSeat(1, 0, true, true));
        assertFalse(SeatSafetyHelper.registeredSeat(-1, -1, true, true));
    }
}
