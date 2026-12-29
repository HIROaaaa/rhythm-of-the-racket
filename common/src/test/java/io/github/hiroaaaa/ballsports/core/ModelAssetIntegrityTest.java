package io.github.hiroaaaa.ballsports.core;

import com.google.gson.JsonArray;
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
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies every item/block model JSON and blockstate JSON under assets/ballsports parses
 * cleanly, complies with MC 1.20.1 Forge constraints (bounds, rotation angles, UV ranges,
 * loader names), and references only existing mod textures, parent models, and OBJ/MTL files.
 */
class ModelAssetIntegrityTest {
    private static final String MOD_PREFIX = "ballsports:";
    private static final Set<Double> ALLOWED_ANGLES = new HashSet<Double>(
            Arrays.asList(-45.0, -22.5, 0.0, 22.5, 45.0));
    private static final Set<Integer> ALLOWED_UV_ROTATIONS = new HashSet<Integer>(
            Arrays.asList(0, 90, 180, 270));
    private static final Set<String> ALLOWED_AXES = new HashSet<String>(
            Arrays.asList("x", "y", "z"));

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

    private static void checkBounds(String relLabel, int elemIdx, String field, JsonArray arr, List<String> errors) {
        if (arr.size() != 3) {
            errors.add(relLabel + ": element[" + elemIdx + "]." + field + " must have 3 coordinates");
            return;
        }
        for (int axis = 0; axis < 3; axis++) {
            double v = arr.get(axis).getAsDouble();
            if (Double.isNaN(v) || Double.isInfinite(v) || v < -16.0 || v > 32.0) {
                errors.add(relLabel + ": element[" + elemIdx + "]." + field + "[" + axis + "]=" + v + " outside [-16, 32]");
            }
        }
    }

    private static void checkObjMaterials(Path assetsRoot, Path objPath, String relLabel, List<String> errors) throws IOException {
        List<String> objLines = Files.readAllLines(objPath, StandardCharsets.UTF_8);
        Set<String> usedMtls = new HashSet<String>();
        Set<String> definedMtls = new HashSet<String>();
        for (int i = 0; i < objLines.size(); i++) {
            String line = objLines.get(i).trim();
            if (line.startsWith("mtllib ")) {
                String mtlName = line.substring(7).trim();
                Path mtlPath = objPath.getParent().resolve(mtlName);
                if (!Files.isRegularFile(mtlPath)) {
                    errors.add(relLabel + ": missing mtllib '" + mtlName + "'");
                } else {
                    List<String> mtlLines = Files.readAllLines(mtlPath, StandardCharsets.UTF_8);
                    for (int k = 0; k < mtlLines.size(); k++) {
                        String ml = mtlLines.get(k).trim();
                        if (ml.startsWith("newmtl ")) {
                            definedMtls.add(ml.substring(7).trim());
                        }
                    }
                }
            } else if (line.startsWith("usemtl ")) {
                usedMtls.add(line.substring(7).trim());
            }
        }
        for (String used : usedMtls) {
            if (!definedMtls.contains(used)) {
                errors.add(relLabel + ": OBJ references undefined material '" + used + "'");
            }
        }
    }

    private static void checkBlockstateModelRef(Path assetsRoot, String relLabel, JsonElement entry, List<String> errors) {
        if (entry.isJsonObject()) {
            JsonObject obj = entry.getAsJsonObject();
            if (obj.has("model") && obj.get("model").isJsonPrimitive()) {
                String modelRef = obj.get("model").getAsString();
                if (modelRef.startsWith(MOD_PREFIX)) {
                    String rel = modelRef.substring(MOD_PREFIX.length());
                    Path modelPath = assetsRoot.resolve("models/" + rel + ".json");
                    if (!Files.isRegularFile(modelPath)) {
                        errors.add(relLabel + ": missing blockstate target model " + modelRef);
                    }
                }
            }
        } else if (entry.isJsonArray()) {
            JsonArray arr = entry.getAsJsonArray();
            for (int i = 0; i < arr.size(); i++) {
                checkBlockstateModelRef(assetsRoot, relLabel, arr.get(i), errors);
            }
        }
    }

    @Test
    void allItemAndBlockModelsComplyWithMc1201ForgeAndReferenceExistingAssets() throws IOException {
        Path assetsRoot = resolveAssetsRoot();
        String[] subdirs = new String[] {"models/item", "models/block"};
        List<String> errors = new ArrayList<String>();
        int modelCount = 0;
        int blockstateCount = 0;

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
                if (!relLabel.equals(relLabel.toLowerCase(Locale.ROOT))) {
                    errors.add(relLabel + ": model path must be lowercase");
                }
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

                if (obj.has("light_emission") || obj.has("neoforge_data")) {
                    errors.add(relLabel + ": contains MC 1.21.1/NeoForge-only top-level field");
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
                        if (value.startsWith("#")) {
                            continue;
                        }
                        if (!value.equals(value.toLowerCase(Locale.ROOT))) {
                            errors.add(relLabel + ": non-lowercase texture '" + entry.getKey() + "' -> " + value);
                        }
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
                    if (loader.startsWith("neoforge:")) {
                        errors.add(relLabel + ": invalid 1.20.1 Forge loader '" + loader + "'");
                    }
                    if (loader.endsWith(":obj")) {
                        if (!"forge:obj".equals(loader)) {
                            errors.add(relLabel + ": unexpected OBJ loader '" + loader + "' (expected forge:obj)");
                        }
                        if (obj.has("model") && obj.get("model").isJsonPrimitive()) {
                            String modelRef = obj.get("model").getAsString();
                            if (modelRef.startsWith(MOD_PREFIX)) {
                                Path objPath = assetsRoot.resolve(modelRef.substring(MOD_PREFIX.length()));
                                if (!Files.isRegularFile(objPath)) {
                                    errors.add(relLabel + ": missing OBJ model " + modelRef);
                                } else {
                                    checkObjMaterials(assetsRoot, objPath, relLabel, errors);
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

                if (obj.has("elements") && obj.get("elements").isJsonArray()) {
                    JsonArray elements = obj.getAsJsonArray("elements");
                    for (int e = 0; e < elements.size(); e++) {
                        if (!elements.get(e).isJsonObject()) {
                            continue;
                        }
                        JsonObject elem = elements.get(e).getAsJsonObject();
                        if (elem.has("light_emission")) {
                            errors.add(relLabel + ": element[" + e + "] uses MC 1.21.1-only light_emission");
                        }
                        if (elem.has("from") && elem.get("from").isJsonArray()) {
                            checkBounds(relLabel, e, "from", elem.getAsJsonArray("from"), errors);
                        }
                        if (elem.has("to") && elem.get("to").isJsonArray()) {
                            checkBounds(relLabel, e, "to", elem.getAsJsonArray("to"), errors);
                        }
                        if (elem.has("rotation") && elem.get("rotation").isJsonObject()) {
                            JsonObject rot = elem.getAsJsonObject("rotation");
                            if (rot.has("angle") && rot.get("angle").isJsonPrimitive()) {
                                double angle = rot.get("angle").getAsDouble();
                                if (!ALLOWED_ANGLES.contains(angle)) {
                                    errors.add(relLabel + ": element[" + e + "].rotation.angle=" + angle
                                            + " not in {-45, -22.5, 0, 22.5, 45}");
                                }
                            }
                            if (rot.has("axis") && rot.get("axis").isJsonPrimitive()) {
                                String axis = rot.get("axis").getAsString();
                                if (!ALLOWED_AXES.contains(axis)) {
                                    errors.add(relLabel + ": element[" + e + "].rotation.axis=" + axis);
                                }
                            }
                        }
                        if (elem.has("faces") && elem.get("faces").isJsonObject()) {
                            JsonObject faces = elem.getAsJsonObject("faces");
                            for (Map.Entry<String, JsonElement> fEntry : faces.entrySet()) {
                                if (!fEntry.getValue().isJsonObject()) {
                                    continue;
                                }
                                JsonObject face = fEntry.getValue().getAsJsonObject();
                                if (face.has("uv") && face.get("uv").isJsonArray()) {
                                    JsonArray uv = face.getAsJsonArray("uv");
                                    for (int u = 0; u < uv.size(); u++) {
                                        double val = uv.get(u).getAsDouble();
                                        if (val < 0.0 || val > 16.0) {
                                            errors.add(relLabel + ": element[" + e + "].faces." + fEntry.getKey()
                                                    + ".uv[" + u + "]=" + val + " outside [0, 16]");
                                        }
                                    }
                                }
                                if (face.has("rotation") && face.get("rotation").isJsonPrimitive()) {
                                    int r = face.get("rotation").getAsInt();
                                    if (!ALLOWED_UV_ROTATIONS.contains(r)) {
                                        errors.add(relLabel + ": element[" + e + "].faces." + fEntry.getKey()
                                                + ".rotation=" + r);
                                    }
                                }
                            }
                        }
                    }
                }

                if (obj.has("overrides") && obj.get("overrides").isJsonArray()) {
                    JsonArray overrides = obj.getAsJsonArray("overrides");
                    for (int o = 0; o < overrides.size(); o++) {
                        if (!overrides.get(o).isJsonObject()) {
                            continue;
                        }
                        JsonObject ov = overrides.get(o).getAsJsonObject();
                        if (ov.has("model") && ov.get("model").isJsonPrimitive()) {
                            String mRef = ov.get("model").getAsString();
                            if (mRef.startsWith(MOD_PREFIX)) {
                                Path mPath = assetsRoot.resolve("models/" + mRef.substring(MOD_PREFIX.length()) + ".json");
                                if (!Files.isRegularFile(mPath)) {
                                    errors.add(relLabel + ": override[" + o + "] missing model " + mRef);
                                }
                            }
                        }
                    }
                }
            }
        }

        Path bsDir = assetsRoot.resolve("blockstates");
        if (Files.isDirectory(bsDir)) {
            List<Path> bsFiles = new ArrayList<Path>();
            try (Stream<Path> stream = Files.walk(bsDir)) {
                stream.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".json"))
                        .forEach(bsFiles::add);
            }
            for (int i = 0; i < bsFiles.size(); i++) {
                Path bsFile = bsFiles.get(i);
                blockstateCount++;
                String relLabel = assetsRoot.relativize(bsFile).toString().replace('\\', '/');
                JsonObject obj;
                try (Reader reader = Files.newBufferedReader(bsFile, StandardCharsets.UTF_8)) {
                    JsonElement parsed = parser.parse(reader);
                    if (parsed == null || !parsed.isJsonObject()) {
                        errors.add(relLabel + ": blockstate root is not a JSON object");
                        continue;
                    }
                    obj = parsed.getAsJsonObject();
                } catch (RuntimeException e) {
                    errors.add(relLabel + ": invalid blockstate JSON (" + e.getMessage() + ")");
                    continue;
                }
                if (obj.has("variants") && obj.get("variants").isJsonObject()) {
                    for (Map.Entry<String, JsonElement> entry : obj.getAsJsonObject("variants").entrySet()) {
                        checkBlockstateModelRef(assetsRoot, relLabel, entry.getValue(), errors);
                    }
                }
                if (obj.has("multipart") && obj.get("multipart").isJsonArray()) {
                    JsonArray parts = obj.getAsJsonArray("multipart");
                    for (int p = 0; p < parts.size(); p++) {
                        if (parts.get(p).isJsonObject() && parts.get(p).getAsJsonObject().has("apply")) {
                            checkBlockstateModelRef(assetsRoot, relLabel,
                                    parts.get(p).getAsJsonObject().get("apply"), errors);
                        }
                    }
                }
            }
        }

        assertTrue(modelCount >= 100, "Expected >= 100 item/block models, found " + modelCount);
        assertTrue(blockstateCount >= 20, "Expected >= 20 blockstates, found " + blockstateCount);
        assertEquals(0, errors.size(), "Model asset integrity errors:\n" + String.join("\n", errors));
    }

    @Test
    void hockeyModelsEnforceVanillaBoundsRotationsUvsAndTextures() throws IOException {
        Path assetsRoot = resolveAssetsRoot();
        String[] subdirs = new String[] {"models/item", "models/block"};
        List<String> errors = new ArrayList<String>();
        JsonParser parser = new JsonParser();
        int hockeyModels = 0;

        for (String sub : subdirs) {
            Path dir = assetsRoot.resolve(sub);
            List<Path> files = new ArrayList<Path>();
            try (Stream<Path> stream = Files.walk(dir)) {
                stream.filter(p -> Files.isRegularFile(p)
                                && p.getFileName().toString().startsWith("hockey")
                                && p.getFileName().toString().endsWith(".json"))
                        .forEach(files::add);
            }
            for (Path modelFile : files) {
                hockeyModels++;
                String relLabel = assetsRoot.relativize(modelFile).toString().replace('\\', '/');
                JsonObject root;
                try (Reader reader = Files.newBufferedReader(modelFile, StandardCharsets.UTF_8)) {
                    root = parser.parse(reader).getAsJsonObject();
                }
                JsonObject textures = root.has("textures") && root.get("textures").isJsonObject()
                        ? root.getAsJsonObject("textures")
                        : new JsonObject();
                for (Map.Entry<String, JsonElement> entry : textures.entrySet()) {
                    if (!entry.getValue().isJsonPrimitive()) continue;
                    String val = entry.getValue().getAsString();
                    if (val.startsWith(MOD_PREFIX)) {
                        Path tex = assetsRoot.resolve("textures/" + val.substring(MOD_PREFIX.length()) + ".png");
                        if (!Files.isRegularFile(tex)) {
                            errors.add(relLabel + ": missing PNG for texture '" + entry.getKey() + "' -> " + val);
                        }
                    }
                }
                if (root.has("elements") && root.get("elements").isJsonArray()) {
                    int idx = 0;
                    for (JsonElement elRaw : root.getAsJsonArray("elements")) {
                        JsonObject el = elRaw.getAsJsonObject();
                        for (String boundKey : new String[]{"from", "to"}) {
                            for (JsonElement cEl : el.getAsJsonArray(boundKey)) {
                                double c = cEl.getAsDouble();
                                if (c < -16.0 || c > 32.0) {
                                    errors.add(relLabel + " el[" + idx + "]." + boundKey + " out of [-16,32]: " + c);
                                }
                            }
                        }
                        if (el.has("rotation") && el.get("rotation").isJsonObject()) {
                            double angle = el.getAsJsonObject("rotation").get("angle").getAsDouble();
                            boolean legal = Math.abs(angle - (-45.0)) < 1e-6
                                    || Math.abs(angle - (-22.5)) < 1e-6
                                    || Math.abs(angle) < 1e-6
                                    || Math.abs(angle - 22.5) < 1e-6
                                    || Math.abs(angle - 45.0) < 1e-6;
                            if (!legal) {
                                errors.add(relLabel + " el[" + idx + "] illegal rotation angle: " + angle);
                            }
                        }
                        if (el.has("faces") && el.get("faces").isJsonObject()) {
                            for (Map.Entry<String, JsonElement> fe : el.getAsJsonObject("faces").entrySet()) {
                                JsonObject face = fe.getValue().getAsJsonObject();
                                if (face.has("uv")) {
                                    for (JsonElement uvEl : face.getAsJsonArray("uv")) {
                                        double uv = uvEl.getAsDouble();
                                        if (uv < 0.0 || uv > 16.0) {
                                            errors.add(relLabel + " el[" + idx + "]." + fe.getKey() + " uv out of [0,16]: " + uv);
                                        }
                                    }
                                }
                                if (face.has("texture")) {
                                    String ref = face.get("texture").getAsString();
                                    if (ref.startsWith("#")) {
                                        String key = ref.substring(1);
                                        if (!textures.has(key)) {
                                            errors.add(relLabel + " el[" + idx + "]." + fe.getKey() + " unresolved texture ref: " + ref);
                                        }
                                    }
                                }
                            }
                        }
                        idx++;
                    }
                }
            }
        }
        assertTrue(hockeyModels >= 12, "Expected >= 12 hockey model JSONs, found " + hockeyModels);
        assertEquals(0, errors.size(), "Hockey model validation errors:\n" + String.join("\n", errors));
    }
}
