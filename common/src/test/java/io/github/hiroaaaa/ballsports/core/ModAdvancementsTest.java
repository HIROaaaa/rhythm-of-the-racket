package io.github.hiroaaaa.ballsports.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Validates all advancement JSON files (structure, parent graph, frames, registered icons,
 * bilingual lang coverage) and the pure trigger/progression helpers in {@link BallSportsAdvancements}.
 */
public class ModAdvancementsTest {

    private static final Set<String> VALID_FRAMES = new HashSet<String>(
            Arrays.asList("task", "goal", "challenge"));

    private static final Pattern REGISTER_ITEM_PATTERN = Pattern.compile(
            "Registrar\\.item\\(\\s*\"([a-z0-9_]+)\"");
    private static final Pattern REGISTER_BLOCK_AND_ITEM_PATTERN = Pattern.compile(
            "registerBlockAndItem\\(\\s*\"([a-z0-9_]+)\"");

    private static Path resolveModulePath(String relative) {
        Path p = Paths.get(relative);
        if (Files.exists(p)) {
            return p;
        }
        return Paths.get("..").resolve(relative);
    }

    private static Path advancementDir() {
        Path modern = resolveModulePath("common/src/main/resources/data/ballsports/advancement");
        if (Files.isDirectory(modern)) {
            return modern;
        }
        return resolveModulePath("common/src/main/resources/data/ballsports/advancements");
    }

    private static JsonObject readJson(Path file) throws IOException {
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        return JsonParser.parseString(text).getAsJsonObject();
    }

    private static Set<String> collectRegisteredItemIds() throws IOException {
        Set<String> ids = new HashSet<String>();
        List<String> registries = Arrays.asList(
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/registry/ModItems.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/registry/ModBlocks.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/pingpong/equipment/PingPongEquipmentRegistry.java"
        );
        for (String rel : registries) {
            Path file = resolveModulePath(rel);
            assertTrue(Files.exists(file), "Missing registry file: " + rel);
            String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            Matcher m1 = REGISTER_ITEM_PATTERN.matcher(text);
            while (m1.find()) {
                ids.add("ballsports:" + m1.group(1));
            }
            Matcher m2 = REGISTER_BLOCK_AND_ITEM_PATTERN.matcher(text);
            while (m2.find()) {
                ids.add("ballsports:" + m2.group(1));
            }
        }
        return ids;
    }

    private static Map<String, JsonObject> loadAllAdvancements() throws IOException {
        Path dir = advancementDir();
        assertTrue(Files.isDirectory(dir), "Advancement directory missing: " + dir);
        Map<String, JsonObject> map = new HashMap<String, JsonObject>();
        try (Stream<Path> stream = Files.list(dir)) {
            for (Path file : stream.toArray(Path[]::new)) {
                if (!file.getFileName().toString().endsWith(".json")) {
                    continue;
                }
                String name = file.getFileName().toString();
                String id = "ballsports:" + name.substring(0, name.length() - 5);
                map.put(id, readJson(file));
            }
        }
        return map;
    }

    private static Set<String> collectAdvancementKeys(JsonObject lang) {
        Set<String> keys = new HashSet<String>();
        for (String k : lang.keySet()) {
            if (k.startsWith("advancement.")) {
                keys.add(k);
            }
        }
        return keys;
    }

    @Test
    public void testAllAdvancementJsonsValidAndComplete() throws Exception {
        Map<String, JsonObject> all = loadAllAdvancements();
        Set<String> registeredItems = collectRegisteredItemIds();
        JsonObject zh = readJson(resolveModulePath("common/src/main/resources/assets/ballsports/lang/zh_cn.json"));
        JsonObject en = readJson(resolveModulePath("common/src/main/resources/assets/ballsports/lang/en_us.json"));

        assertTrue(all.containsKey("ballsports:root"), "Root advancement must exist");
        assertTrue(all.size() >= 34, "Expected at least 34 advancements (8 original + 26 new), got " + all.size());

        // Verify original 8 ping-pong IDs remain intact.
        for (String original : Arrays.asList("root", "place_table", "build_hall", "win_match",
                "win_doubles", "smash_score", "defeat_lunatic_maid", "defeat_godlike_maid")) {
            assertTrue(all.containsKey("ballsports:" + original), "Missing original advancement: " + original);
        }

        boolean usesModernIconField = advancementDir().getFileName().toString().equals("advancement");
        String iconField = usesModernIconField ? "id" : "item";

        Set<String> framesSeen = new HashSet<String>();
        Set<String> expectedLangKeys = new HashSet<String>();

        for (Map.Entry<String, JsonObject> entry : all.entrySet()) {
            String id = entry.getKey();
            JsonObject obj = entry.getValue();
            assertTrue(obj.has("display") && obj.get("display").isJsonObject(), id + " missing display");
            assertTrue(obj.has("criteria") && obj.get("criteria").isJsonObject()
                    && obj.getAsJsonObject("criteria").size() > 0, id + " missing criteria");

            JsonObject display = obj.getAsJsonObject("display");
            assertTrue(display.has("icon") && display.get("icon").isJsonObject(), id + " missing icon");
            JsonObject icon = display.getAsJsonObject("icon");
            assertTrue(icon.has(iconField), id + " icon missing '" + iconField + "' field");
            String itemId = icon.get(iconField).getAsString();
            assertTrue(registeredItems.contains(itemId), id + " uses unregistered icon item: " + itemId);

            String frame = display.get("frame").getAsString();
            assertTrue(VALID_FRAMES.contains(frame), id + " has invalid frame: " + frame);
            framesSeen.add(frame);

            String titleKey = display.getAsJsonObject("title").get("translate").getAsString();
            String descKey = display.getAsJsonObject("description").get("translate").getAsString();
            expectedLangKeys.add(titleKey);
            expectedLangKeys.add(descKey);

            assertTrue(zh.has(titleKey) && !zh.get(titleKey).getAsString().trim().isEmpty(),
                    "zh_cn missing/empty key: " + titleKey);
            assertTrue(en.has(titleKey) && !en.get(titleKey).getAsString().trim().isEmpty(),
                    "en_us missing/empty key: " + titleKey);
            assertTrue(zh.has(descKey) && !zh.get(descKey).getAsString().trim().isEmpty(),
                    "zh_cn missing/empty key: " + descKey);
            assertTrue(en.has(descKey) && !en.get(descKey).getAsString().trim().isEmpty(),
                    "en_us missing/empty key: " + descKey);

            if (!"ballsports:root".equals(id)) {
                assertTrue(obj.has("parent"), id + " must declare a parent");
                String parent = obj.get("parent").getAsString();
                assertTrue(all.containsKey(parent), id + " references missing parent: " + parent);
            }
        }

        assertEquals(VALID_FRAMES, framesSeen, "Tree must include task, goal, and challenge frames");

        // Ensure no cycles and every node reaches ballsports:root.
        for (String id : all.keySet()) {
            Set<String> visited = new HashSet<String>();
            String cur = id;
            while (!"ballsports:root".equals(cur)) {
                assertTrue(visited.add(cur), "Cycle detected involving " + cur);
                JsonObject obj = all.get(cur);
                assertNotNull(obj, "Broken parent link: " + cur);
                JsonElement parentEl = obj.get("parent");
                assertNotNull(parentEl, "Non-root missing parent: " + cur);
                cur = parentEl.getAsString();
            }
        }

        // Verify 100% bilingual parity across entire lang files as well as advancement keys.
        assertEquals(zh.keySet(), en.keySet(), "zh_cn.json and en_us.json must have identical key sets");
        assertEquals(expectedLangKeys, collectAdvancementKeys(zh),
                "zh_cn advancement.* keys must match displayed advancement translation keys");

        // Verify MODE_FAMILIES only points to real advancement JSONs.
        for (Map.Entry<String, List<String>> fam : BallSportsAdvancements.MODE_FAMILIES.entrySet()) {
            assertFalse(fam.getValue().isEmpty(), "Empty mode family: " + fam.getKey());
            for (String advId : fam.getValue()) {
                assertTrue(all.containsKey("ballsports:" + advId),
                        "MODE_FAMILIES references unknown advancement: " + advId);
            }
        }
    }

    @Test
    public void testAllRounderCountingAndQualification() {
        assertEquals(0, BallSportsAdvancements.countDistinctGameplayModes(Collections.<String>emptyList()));
        assertFalse(BallSportsAdvancements.qualifiesForAllRounder(Collections.<String>emptyList()));

        // Multiple advancements inside one family still count as 1 mode.
        List<String> sameFamily = Arrays.asList("badminton_first_serve", "badminton_win");
        assertEquals(1, BallSportsAdvancements.countDistinctGameplayModes(sameFamily));
        assertFalse(BallSportsAdvancements.qualifiesForAllRounder(sameFamily));

        // Shared legacy advancements do not falsely inflate mode count.
        List<String> sharedPlusThree = Arrays.asList(
                "place_table", "win_match", "badminton_win", "volleyball_win", "billiards_win");
        assertEquals(3, BallSportsAdvancements.countDistinctGameplayModes(sharedPlusThree));
        assertFalse(BallSportsAdvancements.qualifiesForAllRounder(sharedPlusThree));

        // 4 distinct families unlock all_rounder.
        List<String> fourModes = Arrays.asList(
                "badminton_first_serve", "xiangqi_check", "monopoly_estate", "spirit_skill_cast");
        assertEquals(4, BallSportsAdvancements.countDistinctGameplayModes(fourModes));
        assertTrue(BallSportsAdvancements.qualifiesForAllRounder(fourModes));
    }

    @Test
    public void testTriggerPredicates() {
        assertTrue(BallSportsAdvancements.isUnoWinEligible(true, 3, true));
        assertFalse(BallSportsAdvancements.isUnoWinEligible(true, 3, false));
        assertFalse(BallSportsAdvancements.isUnoWinEligible(true, 0, true));
        assertFalse(BallSportsAdvancements.isUnoWinEligible(false, 5, true));

        assertTrue(BallSportsAdvancements.isAeroplaneFirstAction(-1, 0, 6, false, 0));
        assertTrue(BallSportsAdvancements.isAeroplaneFirstAction(12, 30, 6, true, 0));
        assertTrue(BallSportsAdvancements.isAeroplaneFirstAction(4, 8, 4, false, 2));
        assertTrue(BallSportsAdvancements.isAeroplaneFirstAction(2, 10, 4, false, 0));
        assertFalse(BallSportsAdvancements.isAeroplaneFirstAction(2, 6, 4, false, 0));

        assertTrue(BallSportsAdvancements.isMonopolyEstateAction(9, 9, 32, 64, 0));
        assertTrue(BallSportsAdvancements.isMonopolyEstateAction(35, 9, 32, 64, 5));
        assertFalse(BallSportsAdvancements.isMonopolyEstateAction(35, 9, 32, 64, 4));
        assertFalse(BallSportsAdvancements.isMonopolyEstateAction(64, 9, 32, 64, 5));
    }
}
