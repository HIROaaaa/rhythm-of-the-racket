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
        String mr = src.get("guide.ballsports.c20.s3").getAsString();
        assertTrue(mr.contains(zh ? "右键丢弃" : "right-click to discard"));
        for (String key : src.keySet()) if (key.contains(".mole_roulette.")) {
            String value = src.get(key).getAsString();
            assertFalse(value.contains("Z/X/C/V") || value.contains("Z X C V") || value.contains("H leave") || value.contains("H 退出"));
        }

        // Aeroplane, Monopoly, and Starlight Party share camera/speed controls
        for (String chapter : new String[]{"c16.s3", "c17.s3", "c18.s3"}) {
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
        assertTrue(soccer.contains("5v5"));
        assertTrue(soccer.contains(io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode.MIN_MATCH_DURATION_SECONDS
                + "–" + io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode.MAX_MATCH_DURATION_SECONDS));
        assertTrue(soccer.contains(zh ? "五段式" : "five-segment"));
        String hockey = "";
        for (int i = 1; i <= 4; i++) hockey += src.get(GuideLayout.PREFIX + "c10.s" + i).getAsString();
        for (String token : new String[]{"34×20", "2.50×1.42×1.10", "0.92", "/hockey stamina on|off",
                "3v3", "1/3/5/7", "GK/DF/FW", "3-2-1", zh ? "蝶式" : "butterfly",
                zh ? "回收" : "recover", zh ? "拉杆变向" : "deke", zh ? "腕射" : "wrist shot"}) {
            assertTrue(hockey.contains(token), token);
        }
        assertFalse(hockey.contains(zh ? "偏角" : "mouse offset"));
        assertTrue(soccer.contains("/soccer match 3v3"));
        assertTrue(soccer.contains("/soccer penalty"));

        String monoSetup = src.get("guide.ballsports.c17.s1").getAsString();
        String monoRules = src.get("guide.ballsports.c17.s2").getAsString();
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
                assertFalse(k.trim().isEmpty());
                assertTrue(src.has(k), k);
                assertFalse(src.get(k).getAsString().trim().isEmpty(), k);
                return src.get(k).getAsString();
            }, measure, 9 + extra);

            assertEquals(21, book.starts.length);
            int left = book.indexSpread * 2;
            String toc = GuideLayout.PREFIX + "toc.title";
            assertTrue(toc.equals(book.pages.get(left).get(0).key)
                    || toc.equals(book.pages.get(left + 1).get(0).key));
            Set<String> grids = new HashSet<String>();
            for (List<GuideLayout.Row> page : book.pages.subList(book.starts[10], book.starts[11])) {
                for (GuideLayout.Row row : page) {
                    if (row.kind == GuideLayout.Kind.GRID) grids.add(row.key);
                }
            }
            assertEquals(new HashSet<String>(Arrays.asList("recipe.hockey_ice", "recipe.hockey_board",
                    "recipe.hockey_puck", "recipe.hockey_stick", "recipe.hockey_rink_builder")), grids);

            // Verify Spirit Riichi (Ch 12) renders all skills
            int spiritStart = book.starts[12];
            int spiritEnd = book.starts[13];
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

            // Verify Starlight Party (Ch 18) renders all 13 minigames
            int partyStart = book.starts[18];
            int partyEnd = book.starts[19];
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
                    + " hockey=" + (book.starts[11] - book.starts[10])
                    + " spirit=" + (spiritEnd - spiritStart) + " party=" + (partyEnd - partyStart));

            String prevKey = null;
            StringBuilder runBuf = new StringBuilder();
            List<String[]> runs = new ArrayList<String[]>();
            Set<Integer> links = new HashSet<Integer>();
            for (List<GuideLayout.Row> page : book.pages) {
                assertFalse(page.isEmpty());
                int bottom = 0;
                for (GuideLayout.Row row : page) {
                    int rightPad = row.kind == GuideLayout.Kind.LINK ? book.linkWidth : 0;
                    assertTrue(row.x + measure.applyAsInt(row.text) + rightPad <= GuideLayout.WIDTH, row.text);
                    assertTrue(row.y >= bottom, "Overlap at " + row.key + " y=" + row.y + " bottom=" + bottom);
                    bottom = row.y + row.height;
                    assertTrue(bottom <= GuideLayout.HEIGHT, "Overflow at " + row.key + " bottom=" + bottom);
                    if (row.kind == GuideLayout.Kind.LINK) {
                        assertTrue(row.link > 0 && row.link < book.starts.length);
                        assertEquals(GuideLayout.PREFIX + "toc.ch" + row.link, row.key);
                        assertTrue(src.get(row.key).getAsString().startsWith(row.link + ". "));
                        int target = book.starts[row.link];
                        assertTrue(target >= 0 && target < book.pages.size());
                        assertTrue(measure.applyAsInt(String.valueOf(target + 1)) + 2 <= rightPad);
                        links.add(row.link);
                    }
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
                GuideLayout.Row title = book.pages.get(book.starts[id]).get(0);
                assertEquals(GuideLayout.Kind.TITLE, title.kind);
                String expected = id == 12 ? "screen.ballsports.mahjong.rule.spirit_riichi"
                        : GuideLayout.PREFIX + (id == 16 ? "air" : id == 17 ? "mono" : id == 18 ? "party" : "c" + id) + ".title";
                assertEquals(expected, title.key);
                int end = id + 1 < book.starts.length ? book.starts[id + 1] : book.pages.size();
                Set<String> keys = new HashSet<String>();
                for (List<GuideLayout.Row> page : book.pages.subList(book.starts[id], end)) {
                    for (GuideLayout.Row row : page) keys.add(row.key);
                }
                for (int section = 1; section <= 4; section++) {
                    String key = GuideLayout.PREFIX + "c" + id + ".s" + section;
                    assertTrue(keys.contains(key), key);
                }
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
