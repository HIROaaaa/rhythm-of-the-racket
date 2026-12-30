package io.github.hiroaaaa.ballsports.forge;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class EntityRendererRegistrationTest {
    private static final Path ROOT = Files.isDirectory(Path.of("common")) ? Path.of(".") : Path.of("..");
    private static final String SOURCES = "src/main/java/io/github/hiroaaaa/ballsports";
    private static final Path FORGE = ROOT.resolve("forge").resolve(SOURCES).resolve("forge");

    private static String code(Path file) throws IOException {
        return Files.readString(file).replaceAll("(?s)/\\*.*?\\*/|//[^\\n]*", "").replaceAll("\\s+", "");
    }

    @Test
    void everyRegisteredTypeHasExactlyOneRenderer() throws IOException {
        Map<String, String> types = new HashMap<>();
        Pattern registration = Pattern.compile("Registrar\\.entityType\\(\"([^\"]+)\",[^;]*?,(\\w+)->(\\w+)=\\2\\);");
        for (String module : new String[]{"common", "forge", "compat-maid"}) {
            try (var files = Files.walk(ROOT.resolve(module).resolve(SOURCES))) {
                for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String source = code(file);
                    String owner = file.getFileName().toString().replace(".java", "");
                    Matcher matcher = registration.matcher(source);
                    int count = 0;
                    while (matcher.find()) {
                        String field = owner + "." + matcher.group(3);
                        assertNull(types.put(field, matcher.group(1)), "Duplicate entity field " + field);
                        count++;
                    }
                    // Fail closed when a new declaration style needs support.
                    assertEquals(source.split("Registrar\\.entityType\\(", -1).length - 1, count, file.toString());
                    assertEquals(source.split("\\.createEntityType\\(", -1).length - 1, count, file.toString());
                }
            }
        }
        assertFalse(types.isEmpty());
        String client = code(ROOT.resolve("common").resolve(SOURCES).resolve("core/client/BallSportsClient.java"));
        Matcher renderer = Pattern.compile("clientHelper\\.registerEntityRenderer\\(\\(\\)->(?:\\w+\\.)*(\\w+\\.\\w+),([\\w.]+)::new\\);")
                .matcher(client);
        Map<String, String> renderers = new HashMap<>();
        while (renderer.find()) {
            String field = renderer.group(1);
            assertNull(renderers.put(field, renderer.group(2)), "Duplicate renderer " + field);
            if (field.endsWith("_SEAT")) assertEquals("EmptyEntityRenderer", renderer.group(2), field);
        }
        assertEquals(types.keySet(), renderers.keySet(), () -> "Entity registry: " + types);
    }

    @Test
    void firstClientInitializationReachesModBusRegistration() throws IOException {
        String helper = code(FORGE.resolve("ForgeClientPlatformHelper.java"));
        int start = helper.indexOf("voidinitModBus(IEventBusmodBus){");
        int end = helper.indexOf("modBus.addListener(ForgeClientPlatformHelper::onRegisterRenderers);", start);
        assertTrue(start >= 0 && end > start);
        String beforeListener = helper.substring(start, end);
        assertEquals(1, beforeListener.split("return;", -1).length - 1, "Only the re-entry guard may return early");
        assertTrue(beforeListener.contains("if(busInitialized){return;}busInitialized=true;"));
        assertTrue(helper.contains("RENDERER_CALLBACKS.get(i).accept(event);"));
        assertTrue(helper.contains("event.registerEntityRenderer(type.get(),factory)"));
        String entry = code(FORGE.resolve("BallSportsForgeClient.java"));
        assertTrue(entry.contains("ForgeClientPlatformHelper.initModBus(modBus);"));
        assertTrue(entry.contains("BallSportsClient.init();"));
    }
}
