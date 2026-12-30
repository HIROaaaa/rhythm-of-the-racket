package io.github.hiroaaaa.ballsports.core.client;

import net.minecraft.client.MinecraftClient;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Coordinates in-game suppression of third-party mod HUD overlays while preserving
 * 100% of vanilla {@code minecraft:*} layers and all {@code ballsports:*} HUDs.
 *
 * <p>Uses detector callback registration so {@code core} holds zero references to any
 * concrete {@code sport.*} package.
 */
public final class ThirdPartyHudSuppressor {

    public static final String GAME_PINGPONG = "pingpong";
    public static final String GAME_BADMINTON = "badminton";
    public static final String GAME_VOLLEYBALL = "volleyball";
    public static final String GAME_BASEBALL = "baseball";
    public static final String GAME_BILLIARDS = "billiards";
    public static final String GAME_SOCCER = "soccer";
    public static final String GAME_MAHJONG = "mahjong";
    public static final String GAME_CARD = "card";
    public static final String GAME_XIANGQI = "xiangqi";
    public static final String GAME_AEROPLANE = "aeroplane";
    public static final String GAME_MONOPOLY = "monopoly";
    public static final String GAME_STARLIGHT = "starlight";
    public static final String GAME_WHACAMOLE = "whacamole";
    public static final String GAME_MOLEROULETTE = "moleroulette";

    /** Canonical IDs covering all 14 games (6 ball sports, 6 card/board games, 2 arcade games). */
    public static final List<String> ALL_GAME_IDS = Collections.unmodifiableList(Arrays.asList(
            GAME_PINGPONG,
            GAME_BADMINTON,
            GAME_VOLLEYBALL,
            GAME_BASEBALL,
            GAME_BILLIARDS,
            GAME_SOCCER,
            GAME_MAHJONG,
            GAME_CARD,
            GAME_XIANGQI,
            GAME_AEROPLANE,
            GAME_MONOPOLY,
            GAME_STARLIGHT,
            GAME_WHACAMOLE,
            GAME_MOLEROULETTE
    ));

    private static final String VANILLA_NS = "minecraft";
    private static final String SELF_NS = "ballsports";

    private static final Map<String, Predicate<MinecraftClient>> DETECTORS =
            new LinkedHashMap<String, Predicate<MinecraftClient>>();
    private static final HideGuiBracket HIDE_GUI_BRACKET = new HideGuiBracket();
    private static final FrameCache FRAME_CACHE = new FrameCache();

    private ThirdPartyHudSuppressor() {
    }

    /**
     * Per-frame suppression cache so 15-30+ {@code RenderGuiLayerEvent.Pre} calls and both
     * {@code RenderGuiEvent.Pre}/{@code Post} hooks evaluate the 14 game detectors at most once.
     */
    public static final class FrameCache {
        private boolean valid;
        private boolean anyGameActive;
        private boolean suppressed;

        public boolean begin(boolean settingEnabled, boolean hasScreen, BooleanSupplier activeEvaluator) {
            boolean active = false;
            if (settingEnabled && !hasScreen && activeEvaluator != null) {
                active = activeEvaluator.getAsBoolean();
            }
            this.anyGameActive = active;
            this.suppressed = shouldSuppress(settingEnabled, hasScreen, active);
            this.valid = true;
            return this.suppressed;
        }

        public boolean isValid() {
            return valid;
        }

        public boolean isAnyGameActive() {
            return valid && anyGameActive;
        }

        public boolean isSuppressed(boolean settingEnabled, boolean hasScreen) {
            return valid && settingEnabled && !hasScreen && suppressed;
        }

        public void clear() {
            this.valid = false;
            this.anyGameActive = false;
            this.suppressed = false;
        }
    }

    /**
     * Stateful, exception-safe bracket that temporarily forces {@code hideGui = true}
     * around third-party render listeners and restores the exact original F1 value.
     */
    public static final class HideGuiBracket {
        private boolean active;
        private boolean savedHideGui;

        /**
         * Enters the suppression bracket if {@code shouldSuppress} is true.
         * Idempotent: calling twice while active preserves the original {@code savedHideGui}.
         *
         * @return the {@code hideGui} value that should be written to client options
         */
        public boolean begin(boolean shouldSuppress, boolean currentHideGui) {
            if (!shouldSuppress) {
                return active ? restore(currentHideGui) : currentHideGui;
            }
            if (!active) {
                savedHideGui = currentHideGui;
                active = true;
            }
            return true;
        }

        /**
         * Exits the bracket if active and returns the exact saved {@code hideGui} value.
         * When inactive, returns {@code currentHideGui} untouched.
         */
        public boolean restore(boolean currentHideGui) {
            if (!active) {
                return currentHideGui;
            }
            boolean prev = savedHideGui;
            active = false;
            savedHideGui = false;
            return prev;
        }

        public boolean isActive() {
            return active;
        }

        public void reset() {
            active = false;
            savedHideGui = false;
        }
    }

    public static synchronized void registerDetector(String gameId, Predicate<MinecraftClient> detector) {
        if (gameId == null || gameId.trim().isEmpty() || detector == null) {
            return;
        }
        DETECTORS.put(gameId.trim().toLowerCase(Locale.ROOT), detector);
    }

    public static synchronized Set<String> registeredGameIds() {
        return Collections.unmodifiableSet(new LinkedHashSet<String>(DETECTORS.keySet()));
    }

    public static synchronized void clearDetectorsForTest() {
        DETECTORS.clear();
        HIDE_GUI_BRACKET.reset();
        FRAME_CACHE.clear();
    }

    public static Set<String> normalizeAllowNamespaces(Collection<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> out = new LinkedHashSet<String>();
        for (String entry : raw) {
            if (entry == null) {
                continue;
            }
            String trimmed = entry.trim().toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out.isEmpty() ? Collections.<String>emptySet() : Collections.unmodifiableSet(out);
    }

    /** Pure activation predicate: requires setting enabled, no open screen, and an active game. */
    public static boolean shouldSuppress(boolean settingEnabled, boolean hasScreen, boolean anyGameActive) {
        return settingEnabled && !hasScreen && anyGameActive;
    }

    /** Pure GuiLayer filter: always preserves {@code minecraft}, {@code ballsports}, and user allowlist. */
    public static boolean shouldCancelLayer(String namespace, boolean suppressed, Set<String> allowNamespaces) {
        if (!suppressed || namespace == null) {
            return false;
        }
        String ns = namespace.trim().toLowerCase(Locale.ROOT);
        if (ns.isEmpty() || VANILLA_NS.equals(ns) || SELF_NS.equals(ns)) {
            return false;
        }
        return allowNamespaces == null || !allowNamespaces.contains(ns);
    }

    public static synchronized boolean isAnyGameActive(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.world == null) {
            return false;
        }
        for (Predicate<MinecraftClient> detector : DETECTORS.values()) {
            if (detector.test(mc)) {
                return true;
            }
        }
        return false;
    }

    /** Evaluates all 14 game detectors once for the current render frame and caches the result. */
    public static void beginFrame(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.world == null) {
            FRAME_CACHE.begin(false, true, null);
            return;
        }
        FRAME_CACHE.begin(
                BallSportsClientSettings.isHideThirdPartyHudInGame(),
                mc.currentScreen != null,
                () -> isAnyGameActive(mc));
    }

    /** Invalidates the per-frame suppression cache at frame end / disconnect / reset. */
    public static void endFrame() {
        FRAME_CACHE.clear();
    }

    public static boolean isCachedFrameActive() {
        return FRAME_CACHE.isAnyGameActive();
    }

    public static boolean isSuppressed(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.world == null || mc.currentScreen != null) {
            return false;
        }
        if (FRAME_CACHE.isValid()) {
            return FRAME_CACHE.isSuppressed(BallSportsClientSettings.isHideThirdPartyHudInGame(), false);
        }
        return shouldSuppress(
                BallSportsClientSettings.isHideThirdPartyHudInGame(),
                false,
                isAnyGameActive(mc));
    }

    public static boolean shouldCancelLayer(MinecraftClient mc, String namespace) {
        if (!isSuppressed(mc)) {
            return false;
        }
        return shouldCancelLayer(namespace, true, BallSportsClientSettings.getThirdPartyHudAllowNamespaces());
    }

    /** Enters a {@code hideGui} suppression bracket for third-party render event handlers. */
    public static void beginHideGuiBracket(MinecraftClient mc) {
        if (mc == null || mc.options == null) {
            return;
        }
        boolean next = HIDE_GUI_BRACKET.begin(isSuppressed(mc), mc.options.hudHidden);
        if (mc.options.hudHidden != next) {
            mc.options.hudHidden = next;
        }
    }

    /** Ends the {@code hideGui} suppression bracket and restores the player's original F1 state. */
    public static void endHideGuiBracket(MinecraftClient mc) {
        if (mc == null || mc.options == null) {
            HIDE_GUI_BRACKET.reset();
            return;
        }
        if (!HIDE_GUI_BRACKET.isActive()) {
            return;
        }
        boolean restored = HIDE_GUI_BRACKET.restore(mc.options.hudHidden);
        if (mc.options.hudHidden != restored) {
            mc.options.hudHidden = restored;
        }
    }

    /** Safety fallback invoked at end-of-frame, end-of-tick, world switch, and disconnect. */
    public static void forceRestore(MinecraftClient mc) {
        endHideGuiBracket(mc);
        FRAME_CACHE.clear();
    }

    public static boolean isBracketActive() {
        return HIDE_GUI_BRACKET.isActive();
    }
}
