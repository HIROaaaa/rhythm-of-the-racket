package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.Monopoly.*;

import java.util.Random;
import net.minecraft.nbt.NbtCompound;

class MonopolyRuleTest {
    final Monopoly g=new Monopoly();
    final Random r=new Random(3);
    MonopolyRuleTest() { g.start(3,0); }

    @Test void deedsAndRent() {
        g.owner[1]=g.owner[3]=0;
        assertEquals(12,g.rent(1,2));
        g.cash[0]=5000;
        for (int i=0;i<5;i++) {
            int rent=g.rent(1,2);
            assertTrue(g.act(BUILD+1,r,1));
            assertFalse(g.act(BUILD+1,r,1));
            assertTrue(g.rent(1,2)>rent);
            assertTrue(g.act(BUILD+3,r,1));
        }
        assertFalse(g.legal(LOAN+1));
        for (int i=0;i<5;i++) {
            assertTrue(g.act(SELL+1,r,2));
            assertTrue(g.act(SELL+3,r,2));
        }
        assertEquals(4750,g.cash[0]);
        assertTrue(g.act(LOAN+1,r,3));
        assertEquals(0,g.rent(1,4));
        assertTrue(g.act(REDEEM+1,r,4));
        assertEquals(4747,g.cash[0]);
        for (int i=4;i<32;i+=8) g.owner[i]=0;
        assertEquals(200,g.rent(4,6));
        g.owner[10]=0;
        assertEquals(24,g.rent(10,6));
        g.owner[22]=0;
        assertEquals(60,g.rent(22,6));
    }

    @Test void debtAndElimination() {
        g.phase=MOVE; g.steps=1; g.pos[0]=14; g.owner[1]=0; g.cash[0]=75;
        g.advance(r,10);
        assertEquals(DEBT,g.phase);
        assertTrue(g.act(LOAN+1,r,11));
        assertEquals(5,g.cash[0]);
        g.phase=MOVE; g.pos[0]=30;
        g.advance(r,50);
        assertEquals(OUT,g.phase);
        g.advance(r,90);
        assertEquals(WON,g.phase);
        assertEquals(-1,g.owner[1]);
    }

    @Test void salaryPurchaseAndDoubles() {
        g.phase=DICE; g.d1=g.d2=1; g.pos[0]=31;
        g.advance(r,24); g.advance(r,29); g.advance(r,34);
        assertEquals(1700,g.cash[0]);
        assertTrue(g.act(CLAIM,r,35));
        assertEquals(0,g.owner[1]);
        g.advance(r,60);
        assertEquals(0,g.turn);
        g.phase=DICE; g.doubles=2;
        g.advance(r,100);
        assertEquals(3,g.jail[0]);
        assertEquals(8,g.pos[0]);
        g.phase=ROLL; g.passes[0]=1;
        assertTrue(g.act(PASS,r,101));
        assertEquals(0,g.jail[0]);
        g.jail[0]=3;
        assertTrue(g.act(PAY,r,102));
        assertEquals(1590,g.cash[0]);
    }

    @Test void unlimitedTaxAndTimedVictory() {
        assertEquals(DEFAULT_LIMIT,g.limit);
        g.limit=0;
        g.round=55;
        assertEquals(400,g.tax(14));
        g.round=99;
        assertEquals(2150,g.tax(14));
        g.limit=50;
        assertEquals(150,g.tax(14));
        g.cash[0]=10000;
        assertEquals(TAX_INCOME_CAP,g.tax(14));
        assertEquals(TAX_LUXURY_CAP,g.tax(30));
        g.cash[0]=1500;
        g.phase=END;
        g.cash[1]=1501;
        g.advance(r,40);
        assertEquals(WON,g.phase);
        assertEquals(1,g.turn);
    }

    @Test void rentInflationAndCurve() {
        assertEquals(1,rentMultiplier(1));
        assertEquals(1,rentMultiplier(15));
        assertEquals(2,rentMultiplier(16));
        assertEquals(2,rentMultiplier(20));
        assertEquals(3,rentMultiplier(21));
        assertEquals(3,rentMultiplier(25));
        assertEquals(4,rentMultiplier(26));
        assertEquals(4,rentMultiplier(30));
        assertEquals(5,rentMultiplier(31));
        assertEquals(5,rentMultiplier(36));
        assertEquals(5,rentMultiplier(99));
        g.owner[1]=g.owner[3]=0;
        g.houses[1]=g.houses[3]=5;
        g.round=1;
        assertEquals(6*HOUSE_RENT_MULT[5],g.rent(1,2));
        g.round=16;
        assertEquals(6*HOUSE_RENT_MULT[5]*2,g.rent(1,2));
        g.round=21;
        assertEquals(6*HOUSE_RENT_MULT[5]*3,g.rent(1,2));
        g.round=26;
        assertEquals(6*HOUSE_RENT_MULT[5]*4,g.rent(1,2));
        g.round=31;
        assertEquals(6*HOUSE_RENT_MULT[5]*5,g.rent(1,2));
        g.owner[4]=0;
        assertEquals(25*5,g.rent(4,6));
        g.owner[10]=0;
        assertEquals(4*6*5,g.rent(10,6));
    }

    @Test void cardsAndJailTimeout() {
        for (int i=0;i<12;i++) {
            g.start(3,0);
            g.phase=DRAW; g.card=i; g.pos[0]=6;
            assertTrue(g.advance(r,80));
            assertNotEquals(DRAW,g.phase);
            Monopoly copy=new Monopoly();
            copy.restore(g.snapshot());
            assertArrayEquals(g.snapshot(),copy.snapshot());
        }
        g.jail[0]=3;
        for (int i=1;i<=3;i++) {
            g.phase=DICE; g.d1=1; g.d2=2;
            g.advance(r,100L*i+90);
        }
        assertEquals(MOVE,g.phase);
        assertEquals(1450,g.cash[0]);
    }

    @Test void oldSaveAndSeatLimits() {
        NbtCompound tag=new NbtCompound();
        tag.putString("game","UNO"); tag.putInt("toSeatCount",8);
        CardRules rules=new CardRules();
        rules.read(tag);
        assertFalse(rules.canSwitch(true,false));
        assertFalse(rules.canSwitch(false,true));
        assertTrue(rules.canSwitch(false,false));
        assertEquals(CardRules.Game.UNO,rules.game());
        assertEquals(8,rules.seats());
        for (CardRules.Game mode:CardSettingsMenu.gameOptions()) if (mode.board()) {
            rules.selectGame(mode);
            assertEquals(4,rules.seats());
            assertArrayEquals(mode == CardRules.Game.SPIRIT_FOLIOS ? new int[]{4} : new int[]{2,3,4},
                    CardSettingsMenu.seatOptions(mode));
            assertEquals(CardLayout.SQUARE,rules.layout());
        }
    }

    @Test void loungeMaterials() throws Exception {
        String source=new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                "src/main/java/io/github/hiroaaaa/ballsports/card/CardParlorBuilderItem.java")),java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(source.contains("ModBlocks.CARD_TABLE"));
        assertFalse(source.matches("(?s).*Blocks[.](IRON|GOLD|COPPER|DIAMOND|EMERALD|NETHERITE|LAPIS|REDSTONE|COAL)_BLOCK.*"));
    }
}
