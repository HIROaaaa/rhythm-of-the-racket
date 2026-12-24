package io.github.hiroaaaa.ballsports.core.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GuideLayoutTest {
    // ASCII bitmap advances, then a full-width CJK estimate. Runtime uses TextRenderer.
    private static int pixels(String s) {
        String ascii = "42466662444626266666666666225656766666666466666666666666666464663666665662653666666646666664247";
        return s.codePoints().map(c -> c >= 32 && c < 127 ? ascii.charAt(c-32)-'0' : 9).sum();
    }

    @Test void english() { verify("en_us"); }
    @Test void chinese() { verify("zh_cn"); }

    private void verify(String lang) {
        JsonObject src = JsonParser.parseReader(new InputStreamReader(getClass().getResourceAsStream(
                "/assets/ballsports/lang/"+lang+".json"), StandardCharsets.UTF_8)).getAsJsonObject();
        String instructions = src.get("guide.ballsports.mole_roulette.hotbar").getAsString();
        assertTrue(instructions.contains(lang.equals("zh_cn") ? "右键丢弃" : "right-click to discard"));
        for (String key : src.keySet()) if (key.contains(".mole_roulette.")) {
            String value = src.get(key).getAsString();
            assertFalse(value.contains("Z/X/C/V") || value.contains("Z X C V") || value.contains("H leave") || value.contains("H 退出"));
        }
        for (String chapter:new String[]{"air.b2","mono.b2","party.b3"}) {
            String content=src.get("guide.ballsports."+chapter).getAsString();
            for (String key:new String[]{"Q/E","R","1.0x","1.5x",lang.equals("zh_cn")?"右键":"right-drag"})
                assertTrue(content.contains(key),chapter+" "+key);
        }
        for (int extra : new int[]{0,3}) {
            Map<String,String> rendered = new HashMap<>();
            java.util.function.ToIntFunction<String> measure = s -> pixels(s) + extra*s.length();
            GuideLayout book = new GuideLayout(k -> {
                assertTrue(src.has(k),k);
                return src.get(k).getAsString();
            },measure,9+extra);
            int start = book.starts[20];
            int end = Arrays.stream(book.starts).filter(p -> p > start).min().orElse(book.pages.size());
            System.out.println(lang+" extra="+extra+" pages="+book.pages.size()+" spirit="+(end-start));
            assertTrue(start > 0);
            assertEquals("screen.ballsports.mahjong.rule.spirit_riichi",book.pages.get(start).get(0).key);
            Map<String,String> spirit = new HashMap<>();
            for (List<GuideLayout.Row> page : book.pages.subList(start,end)) {
                for (GuideLayout.Row row : page) spirit.merge(row.key,row.text,String::concat);
            }
            for (MahjongSkill skill : MahjongSkill.values()) {
                for (String key : new String[]{skill.key(),skill.key()+".desc"}) {
                    assertTrue(spirit.containsKey(key),key);
                    assertEquals(src.get(key).getAsString().replaceAll("\\s",""),
                            spirit.get(key).replaceAll("\\s",""),key);
                }
            }
            Set<Integer> links = new HashSet<>();
            for (List<GuideLayout.Row> page : book.pages) {
                assertFalse(page.isEmpty());
                int bottom = 0;
                for (GuideLayout.Row row : page) {
                    assertTrue(row.x + measure.applyAsInt(row.text) <= GuideLayout.WIDTH,row.text);
                    assertTrue(row.y >= bottom);
                    bottom = row.y + row.height;
                    assertTrue(bottom <= GuideLayout.HEIGHT);
                    if (row.link > 0) links.add(row.link);
                    rendered.merge(row.key,row.text,String::concat);
                }
                GuideLayout.Kind last = page.get(page.size()-1).kind;
                assertFalse(last == GuideLayout.Kind.HEADER || last == GuideLayout.Kind.TITLE);
            }
            for (int id=1;id<book.starts.length;id++) {
                assertTrue(links.contains(id));
                assertEquals(GuideLayout.Kind.TITLE,book.pages.get(book.starts[id]).get(0).kind);
            }
            for (String key : src.keySet()) {
                if (!key.startsWith(GuideLayout.PREFIX) || key.endsWith("btn.index")) continue;
                String value = src.get(key).getAsString();
                assertNotNull(rendered.get(key),key);
                assertEquals(value.replaceAll("\\s",""),rendered.get(key).replaceAll("\\s",""),key);
                assertFalse(value.matches("(?is).*Alt\\s*\\+\\s*\\].*"));
                if (key.contains(".volley.") || key.contains(".beach."))
                    assertFalse(value.matches("(?s).*(?<![a-zA-Z])[HJ](?![a-zA-Z]).*"));
            }
        }
    }
}
