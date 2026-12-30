package io.github.hiroaaaa.ballsports.core.client;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies Mixin compatibility invariants for arm, swing, and animation hooks on MC 1.21.1.
 */
class SwingMixinCompatTest {

    private static Path resolveRepoPath(String rel) {
        Path p = Paths.get(rel);
        if (Files.exists(p)) {
            return p;
        }
        return Paths.get("..").resolve(rel);
    }

    private static String readUtf8(String rel) throws IOException {
        return new String(Files.readAllBytes(resolveRepoPath(rel)), StandardCharsets.UTF_8);
    }

    @Test
    void switchingSportsReleasesSoccerInputAndPrioritizesSkatingHud() throws IOException {
        String root = "common/src/main/java/io/github/hiroaaaa/ballsports/";
        String soccer = readUtf8(root + "sport/soccer/client/SoccerClient.java");
        for (String action : new String[]{"attack", "use", "active"}) {
            int start = soccer.indexOf("boolean " + action + "(MinecraftClient mc)");
            assertTrue(start >= 0 && soccer.substring(start, soccer.indexOf("return false;", start))
                    .contains("!acceptsInput(mc.player)"), action);
        }
        assertTrue(soccer.contains("boolean blocked = !acceptsInput(mc.player)"));
        String hud = readUtf8(root + "core/client/BallSportsHud.java");
        int priority = hud.indexOf("HockeyClient.prefersHockeyHud(client)");
        assertTrue(priority >= 0 && priority < hud.indexOf("drawMatchStaminaBar(")
                && priority < hud.indexOf("SoccerHud.render("));
        String held = readUtf8(root + "mixin/HeldItemRendererMixin.java");
        String animator = readUtf8(root + "sport/hockey/client/HockeyPlayerAnimator.java");
        assertTrue(held.contains("HockeyPlayerAnimator.worldStick("));
        assertTrue(animator.contains("!YsmBridge.hasExplicitYsmModel(mc.player)"));
        assertTrue(animator.contains("ModelTransformationMode.NONE"));
        int skip = held.indexOf("YsmBridge.hasExplicitYsmModel(entity)");
        assertTrue(skip >= 0 && skip < held.indexOf(".applyThirdPersonStick("));
    }

    @Test
    void coreAndOptionalMixinConfigsKeepStrictDefaults() throws IOException {
        String coreJson = readUtf8("common/src/main/resources/ballsports.mixins.json");
        assertTrue(coreJson.contains("\"required\": true"), "core mixins must stay required=true");
        assertTrue(coreJson.contains("\"defaultRequire\": 1"), "core mixins must keep defaultRequire=1");
        assertFalse(coreJson.contains("HeldItemRendererInvoker"), "unused HeldItemRendererInvoker entry must be removed");
        assertFalse(Files.exists(resolveRepoPath("common/src/main/java/io/github/hiroaaaa/ballsports/mixin/HeldItemRendererInvoker.java")),
                "unused HeldItemRendererInvoker.java must be deleted");

        String maidJson = readUtf8("neoforge/src/main/resources/ballsports.maid.mixins.json");
        assertTrue(maidJson.contains("\"required\": false"), "optional maid mixins must stay required=false");
        assertTrue(maidJson.contains("\"defaultRequire\": 0"), "optional maid mixins must keep defaultRequire=0");
        assertTrue(maidJson.contains("MaidMixinPlugin"), "optional maid mixins must stay guarded by MaidMixinPlugin");
    }

    @Test
    void noExclusiveRedirectOrOverwriteInMixins() throws IOException {
        String[] roots = new String[]{
                "common/src/main/java/io/github/hiroaaaa/ballsports/mixin",
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/mixin"
        };
        for (String root : roots) {
            Path dir = resolveRepoPath(root);
            assertTrue(Files.isDirectory(dir), "missing mixin directory: " + root);
            try (Stream<Path> walk = Files.list(dir)) {
                List<Path> files = walk.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
                assertFalse(files.isEmpty(), "expected mixin sources under " + root);
                for (Path file : files) {
                    String src = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                    assertFalse(src.contains("@Redirect"), file.getFileName() + " must not use exclusive @Redirect");
                    assertFalse(src.contains("@Overwrite"), file.getFileName() + " must not use exclusive @Overwrite");
                }
            }
        }
    }

    @Test
    void armAndSwingMixinsUseNonExclusiveInjectsAndGuards() throws IOException {
        String held = readUtf8("common/src/main/java/io/github/hiroaaaa/ballsports/mixin/HeldItemRendererMixin.java");
        assertTrue(held.contains("applySwingOffset(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/util/Arm;F)V"),
                "HeldItemRendererMixin must inject directly on applySwingOffset with full descriptor");
        assertTrue(held.contains("ballsports$firstPersonPaddleStack"),
                "HeldItemRendererMixin must track first-person paddle state with a re-entrant stack");
        assertTrue(held.contains("ballsports$renderItemPushStack"),
                "HeldItemRendererMixin must track renderItem matrix pushes with a re-entrant stack");
        assertTrue(held.contains("if (entity == null || matrices == null)"),
                "HeldItemRendererMixin must guard against null entity/matrices from modded render paths");
        assertFalse(held.contains("HeldItemRendererInvoker"), "HeldItemRendererMixin must not reference HeldItemRendererInvoker");

        String baseball = readUtf8("common/src/main/java/io/github/hiroaaaa/ballsports/mixin/BaseballHeldItemMixin.java");
        assertTrue(baseball.contains("renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/json/ModelTransformationMode;Lnet/minecraft/util/Arm;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V"),
                "BaseballHeldItemMixin must specify full descriptor for renderItem");
        assertTrue(baseball.contains("if (player == null)"),
                "BaseballHeldItemMixin must guard against null entity");

        String playerModel = readUtf8("common/src/main/java/io/github/hiroaaaa/ballsports/mixin/PlayerEntityModelMixin.java");
        assertTrue(playerModel.contains("priority = 1500"));
        assertTrue(playerModel.contains("setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V"));
        assertTrue(playerModel.contains("YsmBridge.hasExplicitYsmModel(player)"));
    }
}
