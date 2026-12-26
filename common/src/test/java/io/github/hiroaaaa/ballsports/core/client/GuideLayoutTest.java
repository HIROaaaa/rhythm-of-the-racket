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
        boolean zh = lang.equals("zh_cn");
        JsonObject src = JsonParser.parseReader(new InputStreamReader(getClass().getResourceAsStream(
                "/assets/ballsports/lang/"+lang+".json"), StandardCharsets.UTF_8)).getAsJsonObject();

        // Mole Roulette controls match live hotbar/discard rules
        String mr = src.get("guide.ballsports.c19.s3").getAsString();
        assertTrue(mr.contains(zh ? "右键丢弃" : "right-click to discard"));
        for (String key : src.keySet()) if (key.contains(".mole_roulette.")) {
            String value = src.get(key).getAsString();
            assertFalse(value.contains("Z/X/C/V") || value.contains("Z X C V") || value.contains("H leave") || value.contains("H 退出"));
        }

        // Aeroplane, Monopoly, and Starlight Party share camera/speed controls
        for (String chapter : new String[]{"c15.s3", "c16.s3", "c17.s3"}) {
            String content = src.get("guide.ballsports." + chapter).getAsString();
            for (String key : new String[]{"Q/E", "R", "1.0x", "1.5x", zh ? "右键" : "right-drag"}) {
                assertTrue(content.contains(key), chapter + " missing " + key);
            }
        }

        // Soccer, General settings, and balanced Monopoly rules must stay documented accurately
        String general = src.get("guide.ballsports.c1.s2").getAsString();
        assertTrue(general.contains(zh ? "第三方 HUD" : "Third-Party HUD"));
        assertTrue(general.contains(zh ? "头顶气泡" : "overhead bubbles"));
        assertTrue(src.get("guide.ballsports.c1.s3").getAsString().contains("Ctrl+]"));

        String soccer = src.get("guide.ballsports.c9.s2").getAsString()
                + src.get("guide.ballsports.c9.s3").getAsString();
        assertTrue(soccer.contains("3v3"));
        assertTrue(soccer.contains("/soccer match 3v3"));
        assertTrue(soccer.contains("/soccer penalty"));

        String monoSetup = src.get("guide.ballsports.c16.s1").getAsString();
        String monoRules = src.get("guide.ballsports.c16.s2").getAsString();
        assertTrue(monoSetup.contains(zh ? "无拍卖" : "no auction"));
        for (String token : new String[]{"5/14/32/52/72", "×5", "10%", "400", "500", "+50", "+2000"}) {
            assertTrue(monoRules.contains(token), "Monopoly rule missing " + token);
        }
        assertFalse(monoRules.contains("×32"));
        assertFalse(monoRules.contains("6/18/45/70/95"));

        // Ensure zero inverted one-click builder descriptions remain in guide/tooltips
        for (String key : src.keySet()) {
            if (!key.startsWith("guide.ballsports.") && !key.startsWith("item.ballsports.") && !key.equals("volley.preview")) {
                continue;
            }
            String value = src.get(key).getAsString();
            assertFalse(value.matches("(?is).*(潜行|蹲下)[^。\\n]{0,12}预览.*"), key + ": " + value);
            assertFalse(value.matches("(?is).*(sneak|shift)[^.\\n]{0,20}preview.*"), key + ": " + value);
        }

        for (int extra : new int[]{0, 3}) {
            Map<String, String> rendered = new HashMap<String, String>();
            java.util.function.ToIntFunction<String> measure = s -> pixels(s) + extra * s.length();
            GuideLayout book = new GuideLayout(k -> {
                assertTrue(src.has(k), k);
                return src.get(k).getAsString();
            }, measure, 9 + extra);

            assertEquals(GuideLayout.CHAPTER_COUNT + 1, book.starts.length);

            // Verify Spirit Riichi (Ch 11) renders all skills
            int spiritStart = book.starts[11];
            int spiritEnd = book.starts[12];
            assertTrue(spiritStart > 0 && spiritEnd > spiritStart);
            assertEquals("screen.ballsports.mahjong.rule.spirit_riichi", book.pages.get(spiritStart).get(0).key);
            Map<String, String> spirit = new HashMap<String, String>();
            for (List<GuideLayout.Row> page : book.pages.subList(spiritStart, spiritEnd)) {
                for (GuideLayout.Row row : page) spirit.merge(row.key, row.text, String::concat);
            }
            for (MahjongSkill skill : MahjongSkill.values()) {
                for (String key : new String[]{skill.key(), skill.key() + ".desc"}) {
                    assertTrue(spirit.containsKey(key), key);
                    assertEquals(src.get(key).getAsString().replaceAll("\\s", ""),
                            spirit.get(key).replaceAll("\\s", ""), key);
                }
            }

            // Verify Starlight Party (Ch 17) renders all 13 minigames
            int partyStart = book.starts[17];
            int partyEnd = book.starts[18];
            assertTrue(partyStart > 0 && partyEnd > partyStart);
            Map<String, String> party = new HashMap<String, String>();
            for (List<GuideLayout.Row> page : book.pages.subList(partyStart, partyEnd)) {
                for (GuideLayout.Row row : page) party.merge(row.key, row.text, String::concat);
            }
            for (int i = 0; i < 13; i++) {
                String gKey = "party.ballsports.game" + i;
                String hKey = "party.ballsports.hint" + i;
                assertTrue(party.containsKey(gKey), gKey);
                assertTrue(party.containsKey(hKey), hKey);
            }

            System.out.println(lang + " extra=" + extra + " pages=" + book.pages.size()
                    + " spirit=" + (spiritEnd - spiritStart) + " party=" + (partyEnd - partyStart));

            String prevKey = null;
            StringBuilder runBuf = new StringBuilder();
            List<String[]> runs = new ArrayList<String[]>();
            Set<Integer> links = new HashSet<Integer>();
            for (List<GuideLayout.Row> page : book.pages) {
                assertFalse(page.isEmpty());
                int bottom = 0;
                for (GuideLayout.Row row : page) {
                    int rightPad = row.kind == GuideLayout.Kind.LINK ? GuideLayout.LINK_PAGE_COL_W : 0;
                    assertTrue(row.x + measure.applyAsInt(row.text) + rightPad <= GuideLayout.WIDTH, row.text);
                    assertTrue(row.y >= bottom, "Overlap at " + row.key + " y=" + row.y + " bottom=" + bottom);
                    bottom = row.y + row.height;
                    assertTrue(bottom <= GuideLayout.HEIGHT, "Overflow at " + row.key + " bottom=" + bottom);
                    if (row.link > 0) links.add(row.link);
                    if (row.kind != GuideLayout.Kind.GRID && row.kind != GuideLayout.Kind.ITEMS) {
                        if (!row.key.equals(prevKey)) {
                            if (prevKey != null) runs.add(new String[]{prevKey, runBuf.toString()});
                            prevKey = row.key;
                            runBuf.setLength(0);
                        }
                        runBuf.append(row.text);
                    }
                }
                GuideLayout.Kind last = page.get(page.size() - 1).kind;
                assertFalse(last == GuideLayout.Kind.HEADER || last == GuideLayout.Kind.TITLE || last == GuideLayout.Kind.TAG);
            }
            if (prevKey != null) runs.add(new String[]{prevKey, runBuf.toString()});
            for (String[] run : runs) {
                String k = run[0];
                if (k.startsWith(GuideLayout.PREFIX) && !k.endsWith("btn.index")) {
                    assertEquals(src.get(k).getAsString().replaceAll("\\s", ""),
                            run[1].replaceAll("\\s", ""), k);
                }
                rendered.putIfAbsent(k, run[1]);
            }

            // Strictly sequential chapter starts with clickable TOC links
            int prevStart = -1;
            for (int id = 1; id < book.starts.length; id++) {
                assertTrue(links.contains(id), "Missing TOC link for chapter " + id);
                assertTrue(book.starts[id] > prevStart, "Chapter " + id + " out of order");
                prevStart = book.starts[id];
                assertEquals(GuideLayout.Kind.TITLE, book.pages.get(book.starts[id]).get(0).kind);
            }

            // Every guide key rendered verbatim with zero lost characters
            for (String key : src.keySet()) {
                if (!key.startsWith(GuideLayout.PREFIX) || key.endsWith("btn.index")) continue;
                String value = src.get(key).getAsString();
                assertNotNull(rendered.get(key), key);
                assertEquals(value.replaceAll("\\s", ""), rendered.get(key).replaceAll("\\s", ""), key);
                assertFalse(value.matches("(?is).*Alt\\s*\\+\\s*\\].*"), key);
                if (key.contains(".c5.") || key.contains(".c6.")) {
                    assertFalse(value.matches("(?s).*(?<![a-zA-Z])[HJ](?![a-zA-Z]).*"), key);
                }
            }
        }
    }
}
