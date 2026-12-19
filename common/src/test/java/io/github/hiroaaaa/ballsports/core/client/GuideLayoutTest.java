package io.github.hiroaaaa.ballsports.core.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
        for (int extra : new int[]{0,3}) {
            Map<String,String> rendered = new HashMap<>();
            java.util.function.ToIntFunction<String> measure = s -> pixels(s) + extra*s.length();
            GuideLayout book = new GuideLayout(k -> {
                assertTrue(src.has(k),k);
                return src.get(k).getAsString();
            },measure,9+extra);
            System.out.println(lang+" extra="+extra+" pages="+book.pages.size());
            assertTrue(book.starts[19]>0);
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
            for (int id=1;id<=19;id++) {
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
