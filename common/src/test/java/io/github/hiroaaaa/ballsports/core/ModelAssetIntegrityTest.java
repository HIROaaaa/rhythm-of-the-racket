package io.github.hiroaaaa.ballsports.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies every item and block model JSON under assets/ballsports parses cleanly and
 * references only existing mod textures, parent models, and OBJ/MTL resources.
 */
class ModelAssetIntegrityTest {
    private static final String MOD_PREFIX = "ballsports:";

    private static Path resolveAssetsRoot() {
        Path direct = Paths.get("src/main/resources/assets/ballsports");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        Path fromRoot = Paths.get("common").resolve(direct);
        if (Files.isDirectory(fromRoot)) {
            return fromRoot;
        }
        throw new IllegalStateException("Cannot locate assets/ballsports directory from " + Paths.get("").toAbsolutePath());
    }

    @Test
    void allItemAndBlockModelsParseAndReferenceExistingAssets() throws IOException {
        Path assetsRoot = resolveAssetsRoot();
        String[] subdirs = new String[] {"models/item", "models/block"};
        List<String> errors = new ArrayList<String>();
        int modelCount = 0;

        JsonParser parser = new JsonParser();
        for (int i = 0; i < subdirs.length; i++) {
            Path dir = assetsRoot.resolve(subdirs[i]);
            assertTrue(Files.isDirectory(dir), "Missing model directory: " + dir);
            List<Path> jsonFiles = new ArrayList<Path>();
            try (Stream<Path> stream = Files.walk(dir)) {
                stream.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".json"))
                        .forEach(jsonFiles::add);
            }
            for (int j = 0; j < jsonFiles.size(); j++) {
                Path modelFile = jsonFiles.get(j);
                modelCount++;
                String relLabel = assetsRoot.relativize(modelFile).toString().replace('\\', '/');
                JsonObject obj;
                try (Reader reader = Files.newBufferedReader(modelFile, StandardCharsets.UTF_8)) {
                    JsonElement parsed = parser.parse(reader);
                    if (parsed == null || !parsed.isJsonObject()) {
                        errors.add(relLabel + ": root element is not a JSON object");
                        continue;
                    }
                    obj = parsed.getAsJsonObject();
                } catch (RuntimeException e) {
                    errors.add(relLabel + ": invalid JSON (" + e.getMessage() + ")");
                    continue;
                }

                if (obj.has("parent") && obj.get("parent").isJsonPrimitive()) {
                    String parent = obj.get("parent").getAsString();
                    if (parent.startsWith(MOD_PREFIX)) {
                        String rel = parent.substring(MOD_PREFIX.length());
                        Path parentPath = assetsRoot.resolve("models/" + rel + ".json");
                        if (!Files.isRegularFile(parentPath)) {
                            errors.add(relLabel + ": missing parent model " + parent);
                        }
                    }
                }

                if (obj.has("textures") && obj.get("textures").isJsonObject()) {
                    JsonObject textures = obj.getAsJsonObject("textures");
                    for (Map.Entry<String, JsonElement> entry : textures.entrySet()) {
                        if (!entry.getValue().isJsonPrimitive()) {
                            continue;
                        }
                        String value = entry.getValue().getAsString();
                        if (value.startsWith(MOD_PREFIX)) {
                            String rel = value.substring(MOD_PREFIX.length());
                            Path texPath = assetsRoot.resolve("textures/" + rel + ".png");
                            if (!Files.isRegularFile(texPath)) {
                                errors.add(relLabel + ": missing texture '" + entry.getKey() + "' -> " + value);
                            }
                        }
                    }
                }

                if (obj.has("loader") && obj.get("loader").isJsonPrimitive()) {
                    String loader = obj.get("loader").getAsString();
                    if (loader.endsWith(":obj")) {
                        if (!"neoforge:obj".equals(loader)) {
                            errors.add(relLabel + ": unexpected OBJ loader '" + loader + "' (expected neoforge:obj)");
                        }
                        if (obj.has("model") && obj.get("model").isJsonPrimitive()) {
                            String modelRef = obj.get("model").getAsString();
                            if (modelRef.startsWith(MOD_PREFIX)) {
                                Path objPath = assetsRoot.resolve(modelRef.substring(MOD_PREFIX.length()));
                                if (!Files.isRegularFile(objPath)) {
                                    errors.add(relLabel + ": missing OBJ model " + modelRef);
                                }
                            }
                        } else {
                            errors.add(relLabel + ": OBJ loader entry missing 'model' path");
                        }
                        if (obj.has("mtl_override") && obj.get("mtl_override").isJsonPrimitive()) {
                            String mtlRef = obj.get("mtl_override").getAsString();
                            if (mtlRef.startsWith(MOD_PREFIX)) {
                                Path mtlPath = assetsRoot.resolve(mtlRef.substring(MOD_PREFIX.length()));
                                if (!Files.isRegularFile(mtlPath)) {
                                    errors.add(relLabel + ": missing MTL override " + mtlRef);
                                }
                            }
                        }
                    }
                }
            }
        }

        assertTrue(modelCount >= 100, "Expected >= 100 item/block models, found " + modelCount);
        assertEquals(0, errors.size(), "Model asset integrity errors:\n" + String.join("\n", errors));
    }
}
