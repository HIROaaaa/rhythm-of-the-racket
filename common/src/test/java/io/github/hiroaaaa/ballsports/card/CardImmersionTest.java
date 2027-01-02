package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import static org.junit.jupiter.api.Assertions.*;

class CardImmersionTest {
    private final UUID player=UUID.randomUUID(),maid=UUID.randomUUID();

    private CardVault solo() {
        CardVault v=new CardVault();
        assertTrue(v.deposit(player,8,2));
        assertTrue(v.start(1));
        assertTrue(v.increase(player,100));
        return v;
    }

    @Test void onlyPlainCommodities() {
        assertTrue(CardVault.safe("minecraft:emerald",false));
        for (String id:new String[]{"minecraft:bundle","minecraft:red_shulker_box","minecraft:chest",
                "minecraft:shulker_box","example:emerald","minecraft:written_book"})
            assertFalse(CardVault.safe(id,false));
        assertFalse(CardVault.safe("minecraft:diamond",true));
    }

    @ParameterizedTest @ValueSource(ints={1,2,4,8})
    void soloMaidWinAndCap(int rate) {
        CardBindings state=new CardBindings();
        UUID[] owners={player,null};
        CardVault v=solo();
        assertEquals(100+Math.min(32,8*rate),v.finish(owners,new int[]{50,-50},rate,0,state,100).get(player));
        assertThrows(IllegalStateException.class,()->v.finish(owners,new int[]{1,-1},rate,0,state,2000));
        state.interrupt(player,101);
        CardBindings restored=CardBindings.read(state.writeNbt(new NbtCompound(),null),null);
        assertEquals(100,solo().finish(owners,new int[]{2,-2},rate,0,restored,1300).get(player));
        assertEquals(100+2*rate,solo().finish(owners,new int[]{2,-2},rate,0,restored,1301).get(player));
    }

    @Test void mixedWinUsesOnlyUnmatchedBudget() {
        UUID other=UUID.randomUUID();
        CardVault v=new CardVault();
        v.deposit(player,8,3);
        v.deposit(other,8,3);
        v.start(2);
        CardBindings state=new CardBindings();
        Map<UUID,Integer> paid=v.finish(new UUID[]{player,other,null},new int[]{5,-2,-3},2,0,state,0);
        assertEquals(18,paid.get(player));
        assertEquals(4,paid.get(other));
        assertEquals(32,state.reward(player,1200,32,true));
        assertEquals(26,state.reward(player,2400,32,true));
        assertEquals(0,state.reward(player,3600,32,true));
        assertEquals(32,state.reward(player,24000,32,true));
    }

    @Test void disconnectNeverWinsAndLossStaysLocked() {
        UUID[] owners={player,null};
        CardBindings state=new CardBindings();
        assertEquals(100,solo().finish(owners,new int[]{4,-4},2,1,state,0).get(player));
        assertEquals(92,solo().finish(owners,new int[]{-4,4},2,1,state,0).get(player));
        assertEquals(84,solo().finish(owners,new int[]{-51,51},2,1,state,0).get(player));
        CardVault invalid=new CardVault();
        invalid.deposit(player,2,2);
        invalid.start(1);
        assertThrows(IllegalStateException.class,()->invalid.finish(owners,new int[]{-51,51},2,0,state,0));
        assertEquals(2,invalid.amount(player));
        assertTrue(invalid.refund().isEmpty());
    }

    @Test void cappedHumanPotDoesNotCreateOrDestroyStakes() {
        UUID[] owners={player,UUID.randomUUID(),UUID.randomUUID()};
        CardVault v=new CardVault();
        for (UUID id:owners) v.deposit(id,8,3);
        v.start(3);
        Map<UUID,Integer> paid=v.finish(owners,new int[]{120,-50,-70},1,0,null,0);
        assertEquals(16,paid.get(player));
        assertEquals(24,paid.values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test void pvpForfeitedWinnerConservesOpponentStakesWithoutVoiding() {
        UUID opponent = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        CardVault v2 = new CardVault();
        v2.deposit(player, 8, 2);
        v2.deposit(opponent, 8, 2);
        v2.start(2);
        Map<UUID, Integer> paid2 = v2.finish(new UUID[]{player, opponent}, new int[]{4, -4}, 1, 1, null, 0);
        assertEquals(8, paid2.get(player));
        assertEquals(8, paid2.get(opponent));
        assertEquals(16, paid2.values().stream().mapToInt(Integer::intValue).sum());

        CardVault v3 = new CardVault();
        v3.deposit(player, 8, 3);
        v3.deposit(opponent, 8, 3);
        v3.deposit(third, 8, 3);
        v3.start(3);
        Map<UUID, Integer> paid3 = v3.finish(new UUID[]{player, opponent, third}, new int[]{4, 4, -8}, 1, 1, null, 0);
        assertEquals(8, paid3.get(player));
        assertEquals(12, paid3.get(opponent));
        assertEquals(4, paid3.get(third));
        assertEquals(24, paid3.values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test void forceStopKeepsMaidAndReturnsOnlyPrincipalOnce() {
        UUID[] owners=new UUID[8],maids=new UUID[8];
        owners[2]=player;
        CardBindings state=new CardBindings();
        BlockPos pos=BlockPos.ORIGIN;
        state.bind(pos,3,maid,player);
        state.refresh(pos,maids,4);
        state.compact(pos,owners,maids);
        state.refresh(pos,maids,2);
        assertEquals(player,owners[0]);
        assertEquals(maid,maids[1]);
        CardVault v=solo();
        assertTrue(v.interrupt(state,30,owners).isEmpty());
        assertFalse(v.locked());
        assertNull(owners[0]);
        assertTrue(v.interrupt(state,31,owners).isEmpty());
        assertFalse(state.refresh(pos,maids,2));
        assertEquals(maid,maids[1]);
        assertTrue(state.mayRelease(maid,player));
        assertEquals(0,state.reward(player,1229,8,true));
        state.refresh(pos,maids,0);
        assertNull(maids[1]);
    }

    @ParameterizedTest @EnumSource(CardLayout.class)
    void furnitureAndMorph(CardLayout layout) {
        int n=layout==CardLayout.PARTY?8:layout==CardLayout.OVAL?6:4;
        for (int tick:new int[]{0,10,20}) {
            double t=CardLayout.progress(0,tick,0);
            CardLayout from=CardLayout.SQUARE;
            VoxelShape middle=CardShapes.build(from,4,layout,n,Direction.NORTH,0,0,t);
            assertFalse(middle.isEmpty());
            double angle=from.seatAngle(layout,0,4,n,t);
            double r=from.seatRadius(layout,angle,t);
            int dz=(int)Math.floor(.5-r);
            VoxelShape seat=CardShapes.build(from,4,layout,n,Direction.NORTH,0,dz,t);
            assertTrue(seat.getBoundingBoxes().stream().anyMatch(b->b.contains(.5,.56,.5-r-dz)));
            assertFalse(seat.getBoundingBoxes().stream().anyMatch(b->b.contains(.5,.9,.5-r-dz)));
            assertEquals(angle,CardLayout.exitAngle(angle,0),1e-8);
            assertTrue(r+.96>layout.radius(angle)+.5);
            assertEquals(32,java.util.stream.IntStream.range(0,32).mapToDouble(i->CardLayout.exitAngle(angle,i)).distinct().count());
        }
    }

    @ParameterizedTest @ValueSource(ints={1,2,3,4,6})
    void scaledPointerHitsAndClamps(int scale) {
        CardPointer p=new CardPointer();
        int w=1920/scale,h=1080/scale;
        p.move(480./scale,540./scale,w,h,1);
        assertEquals(3,CardPointer.hit(p.x(),p.y(),6,w/16,w/16,w/8,i->h/2));
        p.move(-960./scale,-1200./scale,w,h,.5);
        assertEquals(0,p.x());
        assertEquals(0,p.y());
        p.move(w,h,w,h,2);
        assertEquals(w-1,p.x());
        assertEquals(h-1,p.y());
        assertEquals(-1,CardPointer.hit(p.x(),p.y(),6,w/16,w/16,w/8,i->h/2));
    }
}
