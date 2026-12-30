package io.github.hiroaaaa.ballsports.card;

import com.google.gson.JsonParser;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;

class CardStageTest {
    @ParameterizedTest @EnumSource(CardRules.Game.class)
    void presetsAndClearance(CardRules.Game game) {
        for (int seats = 0; seats <= 10; seats++) {
            final int n = seats;
            boolean dealer = game == ELEVEN_POINTS || game == BLACKJACK;
            boolean legal = dealer ? n >= 3 && n <= 7
                    : game == DOU_DIZHU ? n == 3 || n == 4 || n == 6
                    : game == SPIRIT_FOLIOS ? n == 4
                    : n >= 2 && n <= (game.board() ? 4 : 8);
            assertEquals(legal, game.accepts(n));
            if (!legal) {
                assertThrows(IllegalArgumentException.class, () -> game.layout(n));
                continue;
            }
            CardLayout l = game.layout(n);
            assertEquals(dealer ? CardLayout.DEALER : n < 5 ? CardLayout.SQUARE : n < 7 ? CardLayout.OVAL : CardLayout.PARTY, l);
            for (int i = 0; i < n; i++) {
                double a = l.angle(i,n), r = l.distance(i,n);
                assertTrue(r - l.radius(a) > .45);
                assertTrue(5.5 - r - .45 >= 2.5);
                for (int j = 0; j < i; j++) {
                    double b = l.angle(j,n), s = l.distance(j,n);
                    assertTrue(Math.hypot(r*Math.sin(a)-s*Math.sin(b),r*Math.cos(a)-s*Math.cos(b)) > .9);
                }
            }
        }
    }

    @Test void seatsStaySeparatedThroughoutEveryTransition() {
        for (CardRules.Game g : values()) for (int n=g.min; n<=g.max; n++) {
            if (!g.accepts(n)) continue;
            for (CardRules.Game h : values()) for (int m=h.min; m<=h.max; m++) {
                if (!h.accepts(m)) continue;
                CardLayout a=g.layout(n), b=h.layout(m);
                for (int tick=0; tick<=40; tick++) {
                    double t=CardLayout.progress(0,tick/2,tick%2*.5f);
                    for (int i=0; i<Math.max(n,m); i++) {
                        double size=CardLayout.seatScale(i,n,m,t);
                        if (size==0) continue;
                        double u=a.seatAngle(b,i,n,m,t), r=a.seatRadius(b,u,t);
                        assertTrue(5.5-r-.45*size >= 2.5);
                        for (int j=0; j<i; j++) {
                            double v=a.seatAngle(b,j,n,m,t), s=a.seatRadius(b,v,t);
                            double gap=Math.hypot(r*Math.sin(u)-s*Math.sin(v),r*Math.cos(u)-s*Math.cos(v));
                            assertTrue(gap > .44*(size+CardLayout.seatScale(j,n,m,t)));
                        }
                    }
                }
            }
        }
    }

    @Test void morphClampsAndReloadSnaps() {
        assertEquals(0, CardLayout.progress(50,50,0));
        assertEquals(.5, CardLayout.progress(50,60,0));
        assertEquals(1, CardLayout.progress(50,70,0));
        assertEquals(1, CardLayout.progress(-1,0,0));
        assertEquals(1, CardLayout.progress(50,10,0));
        assertEquals(1, CardLayout.progress(50,100,.5f));
        assertEquals(1.49, CardLayout.mix(1.06,1.49,1),1e-8);
    }

    @Test void settingsPersistForEachGame() {
        CardRules r = new CardRules();
        for (int i=0;i<CardRules.Game.values().length;i++) {
            r.cycle(3);
            r.cycle(2);
            r.cycle(0);
        }
        r.cycle(6);
        r.cycle(7);
        NbtCompound tag = new NbtCompound();
        r.write(tag);
        assertFalse(tag.contains("morphStartTick"));
        CardRules copy = new CardRules();
        copy.read(tag);
        assertTrue(copy.wagering());
        assertEquals(2,copy.multiplier());
        for (int i=0;i<CardRules.Game.values().length;i++) {
            assertEquals(r.game(),copy.game());
            assertEquals(r.seats(),copy.seats());
            for (CardRules.Rule option:r.game().options()) assertEquals(r.value(option),copy.value(option));
            copy.cycle(0);
            r.cycle(0);
        }
        tag.putString("game","DOU_DIZHU");
        tag.putInt("toSeatCount",5);
        copy.read(tag);
        assertEquals(3,copy.seats());
        copy.cycle(2);
        copy.cycle(2);
        assertEquals(6,copy.seats());
        copy.cycle(1);
        assertEquals(4,copy.seats());
    }

    @Test void settlementIsBalancedAndSingleUse() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        CardVault v = new CardVault();
        assertFalse(v.deposit(a,0,2));
        assertTrue(v.deposit(a,4,2));
        assertTrue(v.locked());
        assertFalse(v.start(2));
        assertFalse(v.deposit(a,4,2));
        assertFalse(v.deposit(b,5,2));
        assertTrue(v.deposit(b,4,2));
        assertFalse(v.deposit(UUID.randomUUID(),4,2));
        assertTrue(v.start(2));
        assertFalse(v.start(2));
        assertThrows(UnsupportedOperationException.class, () -> v.snapshot().clear());
        assertFalse(v.deposit(UUID.randomUUID(),4,3));
        assertThrows(IllegalArgumentException.class, () -> v.settle(Collections.singletonMap(a,9)));
        assertThrows(IllegalArgumentException.class, () -> v.settle(Collections.singletonMap(b,7)));
        assertThrows(IllegalArgumentException.class, () -> v.settle(Collections.singletonMap(UUID.randomUUID(),8)));
        assertEquals(8,v.settle(Collections.singletonMap(a,8)).get(a).intValue());
        assertThrows(IllegalStateException.class, () -> v.settle(Collections.singletonMap(a,8)));
        assertTrue(v.refund().isEmpty());
        assertFalse(v.locked());
    }

    @Test void interruptedEscrowRefundsOriginalOwnersOnce() {
        CardVault vault = new CardVault();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        vault.deposit(a,8,2);
        vault.deposit(b,8,2);
        vault.start(2);
        NbtCompound tag = new NbtCompound();
        vault.write(tag);
        CardVault loaded = new CardVault();
        loaded.read(tag);
        assertFalse(loaded.playing());
        assertEquals(a,loaded.owner(0));
        Map<UUID,Integer> claims = loaded.refund();
        assertEquals(8,claims.get(a).intValue());
        assertEquals(8,claims.get(b).intValue());
        assertTrue(loaded.refund().isEmpty());
        assertFalse(loaded.locked());
    }

    private Set<String> keys(String lang) throws Exception {
        try (InputStreamReader in = new InputStreamReader(getClass().getResourceAsStream(
                "/assets/ballsports/lang/"+lang+".json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject().keySet();
        }
    }

    @Test void languageParity() throws Exception {
        Set<String> en = keys("en_us");
        assertEquals(en, keys("zh_cn"));
        for (CardRules.Game g : values()) {
            assertTrue(en.contains("card.ballsports."+g.name().toLowerCase(Locale.ROOT)));
            for (CardRules.Rule r : g.options()) assertTrue(en.contains("card.ballsports."+r.name().toLowerCase(Locale.ROOT)));
        }
    }

    @Test void deckCompletenessAndCourtSymmetry() throws Exception {
        List<String> paths = new ArrayList<>();
        for (String suit : "hearts diamonds spades clubs".split(" "))
            for (String rank : "a 2 3 4 5 6 7 8 9 10 j q k".split(" ")) paths.add("poker/"+suit+"_"+rank);
        for (String name : "joker_black joker_red back_red back_blue".split(" ")) paths.add("poker/"+name);
        for (String color : "red yellow green blue".split(" "))
            for (String face : "0 1 2 3 4 5 6 7 8 9 skip reverse plus_2".split(" ")) paths.add("uno/"+color+"_"+face);
        for (String face : "wild plus_4 back".split(" ")) paths.add("uno/"+face);
        for (String path : paths) {
            BufferedImage a = ImageIO.read(getClass().getResource("/assets/ballsports/textures/card/"+path+".png"));
            assertEquals(96,a.getWidth());
            assertEquals(144,a.getHeight());
            if (path.matches("poker/.*_[jqk]")) {
                for (int x=0;x<96;x++) for (int y=0;y<72;y++) assertEquals(a.getRGB(x,y),a.getRGB(95-x,143-y));
            }
        }
    }
}
