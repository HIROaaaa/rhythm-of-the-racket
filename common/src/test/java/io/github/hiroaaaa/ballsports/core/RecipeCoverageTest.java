package io.github.hiroaaaa.ballsports.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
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
 * Verifies complete crafting recipe coverage for all survival-obtainable registered items and
 * block-items, dual-version recipe JSON schema compliance (1.21.1 recipe/id vs 1.20.1 recipes/item),
 * absence of duplicate shaped/shapeless definitions, unlock advancements, and guidebook illustrations.
 */
public class RecipeCoverageTest {

    private static final Pattern REGISTER_ITEM_PATTERN = Pattern.compile(
            "Registrar\\.item\\(\\s*\"([a-z0-9_]+)\"");
    private static final Pattern REGISTER_BLOCK_PATTERN = Pattern.compile(
            "Registrar\\.block\\(\\s*\"([a-z0-9_]+)\"");
    private static final Pattern REGISTER_BLOCK_AND_ITEM_PATTERN = Pattern.compile(
            "registerBlockAndItem\\(\\s*\"([a-z0-9_]+)\"");
    private static final Pattern NAMESPACED_ID_PATTERN = Pattern.compile(
            "^[a-z0-9_.-]+:[a-z0-9_/.-]+$");
    private static final Pattern GUIDE_RECIPE_CALL_PATTERN = Pattern.compile(
            "recipe\\(\"([^\"]+)\"\\)");
    private static final Pattern GUIDE_ILLUSTRATION_CASE_PATTERN = Pattern.compile(
            "case\\s+\"(recipe\\.[^\"]+)\"\\s*:");

    /** Dynamic custom-assembled items crafted through special recipe serializers instead of fixed outputs. */
    private static final Set<String> SPECIAL_RECIPE_ITEMS = new HashSet<String>(Arrays.asList(
            "custom_pingpong_paddle"
    ));

    /** Non-item technical/internal blocks (multiblock parts, court cores, nets, generated surfaces). */
    private static final Set<String> INTERNAL_BLOCKS_WITHOUT_ITEMS = new HashSet<String>(Arrays.asList(
            "badminton_core",
            "badminton_net",
            "beach_base",
            "beach_sand",
            "billiards_table_part",
            "card_table_part",
            "giant_pingpong_core",
            "giant_pingpong_net",
            "hall_wood",
            "mahjong_table_part",
            "snooker_table_part",
            "volleyball_floor",
            "volleyball_net",
            "volleyball_post",
            "volleyball_wood",
            "xiangqi_table_part",
            "mole_roulette_part",
            "soccer_goal_net",
            "soccer_goal_part",
            "hockey_goal",
            "hockey_goal_part"
    ));

    /** Newly covered recipes that must each ship with a matching unlock advancement. */
    private static final List<String> REQUIRED_UNLOCK_ADVANCEMENT_RECIPES = Arrays.asList(
            "baseball",
            "baseball_bat",
            "baseball_glove",
            "pitching_machine",
            "home_run_board",
            "baseball_cage",
            "volleyball",
            "volleyball_court",
            "beach_volleyball_court",
            "volleyball_hall",
            "card_table",
            "card_parlor"
    );

    private static Path resolveModulePath(String relative) {
        Path p = Paths.get(relative);
        if (Files.exists(p)) {
            return p;
        }
        return Paths.get("..").resolve(relative);
    }

    private static String readUtf8(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    private static JsonObject readJson(Path file) throws IOException {
        return JsonParser.parseString(readUtf8(file)).getAsJsonObject();
    }

    private static void collectRegistrations(Set<String> items, Set<String> blocks) throws IOException {
        Path javaRoot = resolveModulePath("common/src/main/java");
        assertTrue(Files.isDirectory(javaRoot), "Missing common java source root: " + javaRoot);
        List<Path> files = new ArrayList<Path>();
        try (Stream<Path> walk = Files.walk(javaRoot)) {
            for (Path p : walk.toArray(Path[]::new)) {
                if (Files.isRegularFile(p) && p.getFileName().toString().endsWith(".java")) {
                    files.add(p);
                }
            }
        }
        for (Path file : files) {
            String text = readUtf8(file);
            Matcher mItem = REGISTER_ITEM_PATTERN.matcher(text);
            while (mItem.find()) {
                items.add(mItem.group(1));
            }
            Matcher mBlock = REGISTER_BLOCK_PATTERN.matcher(text);
            while (mBlock.find()) {
                blocks.add(mBlock.group(1));
            }
            Matcher mBoth = REGISTER_BLOCK_AND_ITEM_PATTERN.matcher(text);
            while (mBoth.find()) {
                blocks.add(mBoth.group(1));
                items.add(mBoth.group(1));
            }
        }
    }

    private static String ingredientSignature(JsonElement ing, Set<String> items, Path itemTagDir, String context) {
        assertTrue(ing.isJsonObject(), context + " ingredient must be JSON object");
        JsonObject obj = ing.getAsJsonObject();
        boolean hasItem = obj.has("item");
        boolean hasTag = obj.has("tag");
        assertTrue(hasItem ^ hasTag, context + " ingredient must specify exactly one of 'item' or 'tag'");
        if (hasItem) {
            String id = obj.get("item").getAsString();
            assertTrue(NAMESPACED_ID_PATTERN.matcher(id).matches(), context + " invalid item ID: " + id);
            if (id.startsWith("ballsports:")) {
                String path = id.substring("ballsports:".length());
                assertTrue(items.contains(path), context + " references unregistered ballsports item: " + id);
            }
            return "item:" + id;
        }
        String id = obj.get("tag").getAsString();
        assertTrue(NAMESPACED_ID_PATTERN.matcher(id).matches(), context + " invalid tag ID: " + id);
        if (id.startsWith("ballsports:")) {
            String tagFile = id.substring("ballsports:".length()) + ".json";
            assertTrue(Files.exists(itemTagDir.resolve(tagFile)),
                    context + " references missing ballsports item tag: " + id);
        }
        return "tag:#" + id;
    }

    private static String trimPatternKey(List<String> rows) {
        int minRow = rows.size();
        int maxRow = -1;
        int minCol = Integer.MAX_VALUE;
        int maxCol = -1;
        for (int r = 0; r < rows.size(); r++) {
            String row = rows.get(r);
            for (int c = 0; c < row.length(); c++) {
                if (row.charAt(c) != ' ') {
                    if (r < minRow) minRow = r;
                    if (r > maxRow) maxRow = r;
                    if (c < minCol) minCol = c;
                    if (c > maxCol) maxCol = c;
                }
            }
        }
        assertTrue(maxRow >= minRow && maxCol >= minCol, "Pattern must contain at least one symbol");
        StringBuilder sb = new StringBuilder();
        for (int r = minRow; r <= maxRow; r++) {
            if (r > minRow) sb.append('/');
            sb.append(rows.get(r), minCol, maxCol + 1);
        }
        return sb.toString();
    }

    private static String canonicalShapedSignature(List<String> rows, Map<String, String> keySigs) {
        String trimmed = trimPatternKey(rows);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch == '/' || ch == ' ') {
                out.append(ch);
            } else {
                out.append('[').append(keySigs.get(String.valueOf(ch))).append(']');
            }
        }
        return out.toString();
    }

    @Test
    public void testAllRecipesValidAndComplete() throws Exception {
        Path singularRecipe = resolveModulePath("common/src/main/resources/data/ballsports/recipe");
        Path pluralRecipe = resolveModulePath("common/src/main/resources/data/ballsports/recipes");
        boolean hasSingular = Files.isDirectory(singularRecipe);
        boolean hasPlural = Files.isDirectory(pluralRecipe);
        assertTrue(hasSingular ^ hasPlural,
                "Exactly one of data/ballsports/recipe (1.21.1) or recipes (1.20.1) must exist");

        boolean modern = hasSingular;
        Path recipeDir = modern ? singularRecipe : pluralRecipe;
        Path itemTagDir = resolveModulePath(modern
                ? "common/src/main/resources/data/ballsports/tags/item"
                : "common/src/main/resources/data/ballsports/tags/items");
        Path unlockAdvDir = resolveModulePath(modern
                ? "common/src/main/resources/data/ballsports/advancement/recipes/misc"
                : "common/src/main/resources/data/ballsports/advancements/recipes/misc");
        String resultKey = modern ? "id" : "item";
        String forbiddenResultKey = modern ? "item" : "id";

        Set<String> items = new HashSet<String>();
        Set<String> blocks = new HashSet<String>();
        collectRegistrations(items, blocks);
        assertTrue(items.size() >= 50, "Expected >= 50 registered items, got " + items.size());

        // Ensure every non-item block is explicitly classified as internal/generated.
        Set<String> unexpectedNonItemBlocks = new HashSet<String>();
        for (String blockId : blocks) {
            if (!items.contains(blockId) && !INTERNAL_BLOCKS_WITHOUT_ITEMS.contains(blockId)) {
                unexpectedNonItemBlocks.add(blockId);
            }
        }
        assertTrue(unexpectedNonItemBlocks.isEmpty(),
                "Blocks without BlockItem must be reviewed and classified: " + unexpectedNonItemBlocks);

        Set<String> recipeNames = new HashSet<String>();
        Set<String> coveredOutputs = new HashSet<String>();
        Set<String> specialRecipeTypes = new HashSet<String>();
        Map<String, String> shapedSigs = new HashMap<String, String>();
        Map<String, String> shapelessSigs = new HashMap<String, String>();

        try (Stream<Path> stream = Files.list(recipeDir)) {
            for (Path file : stream.toArray(Path[]::new)) {
                String fileName = file.getFileName().toString();
                assertTrue(fileName.endsWith(".json"), "Unexpected non-JSON file in recipe dir: " + fileName);
                String recipeName = fileName.substring(0, fileName.length() - 5);
                recipeNames.add(recipeName);

                JsonObject json = readJson(file);
                assertTrue(json.has("type") && json.get("type").isJsonPrimitive(),
                        fileName + " missing 'type'");
                String type = json.get("type").getAsString();

                if ("minecraft:crafting_shaped".equals(type)) {
                    JsonArray patternArr = json.getAsJsonArray("pattern");
                    assertNotNull(patternArr, fileName + " missing 'pattern'");
                    assertTrue(patternArr.size() >= 1 && patternArr.size() <= 3,
                            fileName + " invalid pattern height");
                    List<String> rows = new ArrayList<String>();
                    int width = -1;
                    Set<Character> usedSymbols = new HashSet<Character>();
                    for (JsonElement el : patternArr) {
                        String row = el.getAsString();
                        assertTrue(row.length() >= 1 && row.length() <= 3,
                                fileName + " invalid row width");
                        if (width < 0) {
                            width = row.length();
                        } else {
                            assertEquals(width, row.length(), fileName + " pattern rows must be equal length");
                        }
                        rows.add(row);
                        for (int i = 0; i < row.length(); i++) {
                            char c = row.charAt(i);
                            if (c != ' ') usedSymbols.add(c);
                        }
                    }

                    JsonObject keyObj = json.getAsJsonObject("key");
                    assertNotNull(keyObj, fileName + " missing 'key'");
                    Map<String, String> keySigs = new HashMap<String, String>();
                    for (Map.Entry<String, JsonElement> entry : keyObj.entrySet()) {
                        assertEquals(1, entry.getKey().length(), fileName + " key symbol must be single char");
                        char sym = entry.getKey().charAt(0);
                        assertTrue(usedSymbols.contains(sym), fileName + " unused key symbol: " + sym);
                        keySigs.put(entry.getKey(),
                                ingredientSignature(entry.getValue(), items, itemTagDir, fileName + " key " + sym));
                    }
                    for (char sym : usedSymbols) {
                        assertTrue(keyObj.has(String.valueOf(sym)),
                                fileName + " pattern symbol missing from key: " + sym);
                    }

                    String sig = canonicalShapedSignature(rows, keySigs);
                    assertFalse(shapedSigs.containsKey(sig),
                            fileName + " collides with existing shaped recipe: " + shapedSigs.get(sig));
                    shapedSigs.put(sig, fileName);

                    validateResult(json, fileName, resultKey, forbiddenResultKey, items, coveredOutputs);
                } else if ("minecraft:crafting_shapeless".equals(type)) {
                    JsonArray ingredients = json.getAsJsonArray("ingredients");
                    assertNotNull(ingredients, fileName + " missing 'ingredients'");
                    assertTrue(ingredients.size() >= 1 && ingredients.size() <= 9,
                            fileName + " invalid shapeless ingredient count");
                    List<String> sigParts = new ArrayList<String>();
                    for (int i = 0; i < ingredients.size(); i++) {
                        sigParts.add(ingredientSignature(
                                ingredients.get(i), items, itemTagDir, fileName + " ingredient[" + i + "]"));
                    }
                    Collections.sort(sigParts);
                    String sig = String.join("+", sigParts);
                    assertFalse(shapelessSigs.containsKey(sig),
                            fileName + " collides with existing shapeless recipe: " + shapelessSigs.get(sig));
                    shapelessSigs.put(sig, fileName);

                    validateResult(json, fileName, resultKey, forbiddenResultKey, items, coveredOutputs);
                } else {
                    specialRecipeTypes.add(type);
                }
            }
        }

        // Verify every survival-obtainable registered item has a recipe.
        List<String> missingItems = new ArrayList<String>();
        // Match-issued props have no survival crafting recipe.
        Set<String> props = new HashSet<String>(Arrays.asList(
                "magnifying_glass", "hole_board", "heavy_mallet", "decoy_bell",
                "substitute_doll", "safety_helmet", "healing_carrot",
                "steal_glove", "tremor_drum", "thorn_vest", "fortune_dice"));
        Path assets = resolveModulePath("common/src/main/resources/assets/ballsports");
        for (String prop : props) {
            assertTrue(items.contains(prop), prop);
            java.awt.image.BufferedImage icon = javax.imageio.ImageIO.read(assets.resolve("textures/item/" + prop + ".png").toFile());
            assertEquals(16, icon.getWidth());
            assertEquals(16, icon.getHeight());
            String model = new String(Files.readAllBytes(assets.resolve("models/item/" + prop + ".json")), StandardCharsets.UTF_8);
            assertEquals("ballsports:item/" + prop, com.google.gson.JsonParser.parseString(model).getAsJsonObject()
                    .getAsJsonObject("textures").get("layer0").getAsString());
        }
        for (String itemId : items) {
            if (props.contains(itemId)) continue;
            if (SPECIAL_RECIPE_ITEMS.contains(itemId)) {
                continue;
            }
            if (!coveredOutputs.contains("ballsports:" + itemId)) {
                missingItems.add(itemId);
            }
        }
        Collections.sort(missingItems);
        assertTrue(missingItems.isEmpty(), "Registered items missing crafting recipes: " + missingItems);
        assertTrue(specialRecipeTypes.contains("ballsports:paddle_assembly"),
                "Custom paddle assembly special recipe must remain present");

        // Verify unlock advancements exist and reference valid recipes.
        assertTrue(Files.isDirectory(unlockAdvDir), "Missing recipe unlock advancement dir: " + unlockAdvDir);
        List<String> requiredUnlocks = new ArrayList<String>(REQUIRED_UNLOCK_ADVANCEMENT_RECIPES);
        if (items.contains("whac_a_mole_machine")) {
            requiredUnlocks.addAll(Arrays.asList(
                    "whac_a_mole_machine", "toy_hammer_red", "toy_hammer_gold", "whac_stall_builder"));
        }
        if (items.contains("mole_roulette_machine")) {
            requiredUnlocks.add("mole_roulette_machine");
        }
        for (String name : requiredUnlocks) {
            Path advFile = unlockAdvDir.resolve(name + ".json");
            assertTrue(Files.exists(advFile), "Missing recipe unlock advancement: " + advFile);
            JsonObject adv = readJson(advFile);
            assertEquals("minecraft:recipes/root", adv.get("parent").getAsString(), name + " parent mismatch");
            JsonArray unlocked = adv.getAsJsonObject("rewards").getAsJsonArray("recipes");
            assertNotNull(unlocked, name + " missing rewards.recipes");
            assertEquals("ballsports:" + name, unlocked.get(0).getAsString(), name + " reward mismatch");
            assertTrue(recipeNames.contains(name), name + " unlock references missing recipe");
        }
        try (Stream<Path> advStream = Files.list(unlockAdvDir)) {
            for (Path advFile : advStream.toArray(Path[]::new)) {
                if (!advFile.getFileName().toString().endsWith(".json")) continue;
                JsonObject adv = readJson(advFile);
                JsonObject criteria = adv.getAsJsonObject("criteria");
                assertTrue(criteria != null && criteria.size() > 0, advFile + " missing criteria");
                JsonArray reqs = adv.getAsJsonArray("requirements");
                assertTrue(reqs != null && reqs.size() > 0, advFile + " missing requirements");
                for (JsonElement groupEl : reqs) {
                    for (JsonElement critEl : groupEl.getAsJsonArray()) {
                        assertTrue(criteria.has(critEl.getAsString()),
                                advFile + " requirement references unknown criterion: " + critEl.getAsString());
                    }
                }
            }
        }
    }

    private static void validateResult(JsonObject json, String fileName, String resultKey,
                                       String forbiddenResultKey, Set<String> items, Set<String> coveredOutputs) {
        JsonObject result = json.getAsJsonObject("result");
        assertNotNull(result, fileName + " missing 'result'");
        assertTrue(result.has(resultKey),
                fileName + " result must use version-correct key '" + resultKey + "'");
        assertFalse(result.has(forbiddenResultKey),
                fileName + " result must not use wrong-version key '" + forbiddenResultKey + "'");
        String outId = result.get(resultKey).getAsString();
        assertTrue(NAMESPACED_ID_PATTERN.matcher(outId).matches(), fileName + " invalid result ID: " + outId);
        if (outId.startsWith("ballsports:")) {
            String path = outId.substring("ballsports:".length());
            assertTrue(items.contains(path), fileName + " outputs unregistered ballsports item: " + outId);
        }
        if (result.has("count")) {
            int count = result.get("count").getAsInt();
            assertTrue(count >= 1 && count <= 64, fileName + " result count out of range: " + count);
        }
        coveredOutputs.add(outId);
    }

    @Test
    public void testGuidebookRecipeIllustrationsMatchLayout() throws Exception {
        String layoutText = readUtf8(resolveModulePath(
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/client/GuideLayout.java"));
        String screenText = readUtf8(resolveModulePath(
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/client/BallSportsGuidebookScreen.java"));

        Set<String> layoutRecipes = new HashSet<String>();
        Matcher mCall = GUIDE_RECIPE_CALL_PATTERN.matcher(layoutText);
        while (mCall.find()) {
            layoutRecipes.add(mCall.group(1));
        }
        Set<String> screenCases = new HashSet<String>();
        Matcher mCase = GUIDE_ILLUSTRATION_CASE_PATTERN.matcher(screenText);
        while (mCase.find()) {
            screenCases.add(mCase.group(1));
        }
        assertEquals(layoutRecipes, screenCases,
                "GuideLayout recipe(...) calls and BallSportsGuidebookScreen illustrations must match 1:1");
    }
}
