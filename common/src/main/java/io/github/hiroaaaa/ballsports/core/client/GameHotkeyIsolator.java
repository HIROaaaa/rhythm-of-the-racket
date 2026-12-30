package io.github.hiroaaaa.ballsports.core.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.GameOptionsScreen;
import net.minecraft.client.gui.screen.option.KeybindsScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.option.KeyBinding;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Coordinates exclusive in-game hotkey dispatch for Rhythm of the Racket.
 *
 * <p>Uses callback/matcher registration (mirroring {@link ThirdPartyHudSuppressor}) so
 * {@code core} retains zero dependencies on concrete {@code sport.*} packages.
 * Dynamically resolves rebound {@link KeyBinding} keys, enforces strict safety bypasses
 * (ESC, F1-F12, chat, pause, options/keybinds, focused text inputs), tracks isolated keys
 * symmetrically across PRESS/REPEAT/RELEASE to prevent stuck keys, and clears residual
 * pressed state on conflicting non-mod bindings without invoking their click handlers.</p>
 */
public final class GameHotkeyIsolator {
    public static final String MOD_KEY_CATEGORY = "key.categories.ballsports";

    public static final int ACTION_RELEASE = GLFW.GLFW_RELEASE;
    public static final int ACTION_PRESS = GLFW.GLFW_PRESS;
    public static final int ACTION_REPEAT = GLFW.GLFW_REPEAT;

    @FunctionalInterface
    public interface KeyMatcher<C> {
        boolean matches(C ctx, int keyCode, int scanCode, int modifiers);
    }

    @FunctionalInterface
    public interface KeyAction<C> {
        boolean execute(C ctx, int keyCode, int scanCode, int action, int modifiers);
    }

    /** One registered mod hotkey rule paired with its dynamic matcher and exclusive action. */
    public static final class Rule<C> {
        public final String id;
        public final boolean allowRepeat;
        public final boolean screenCapable;
        public final KeyMatcher<C> matcher;
        public final KeyAction<C> action;

        public Rule(String id, boolean allowRepeat, boolean screenCapable,
                    KeyMatcher<C> matcher, KeyAction<C> action) {
            this.id = id;
            this.allowRepeat = allowRepeat;
            this.screenCapable = screenCapable;
            this.matcher = matcher;
            this.action = action;
        }
    }

    /** Pure, Minecraft-free state machine powering both production hooks and headless unit tests. */
    public static final class Engine<C> {
        private final List<Rule<C>> rules = new ArrayList<Rule<C>>();
        private final Map<Integer, Rule<C>> isolatedKeys = new HashMap<Integer, Rule<C>>();

        public synchronized void register(Rule<C> rule) {
            if (rule == null || rule.id == null || rule.matcher == null || rule.action == null) {
                return;
            }
            for (int i = 0; i < rules.size(); i++) {
                if (rules.get(i).id.equals(rule.id)) {
                    rules.set(i, rule);
                    return;
                }
            }
            rules.add(rule);
        }

        public synchronized void clearRules() {
            rules.clear();
            isolatedKeys.clear();
        }

        public synchronized List<String> registeredRuleIds() {
            List<String> out = new ArrayList<String>(rules.size());
            for (int i = 0; i < rules.size(); i++) {
                out.add(rules.get(i).id);
            }
            return Collections.unmodifiableList(out);
        }

        public synchronized boolean isKeyIsolated(int keyCode) {
            return isolatedKeys.containsKey(Integer.valueOf(keyCode));
        }

        public synchronized int isolatedCount() {
            return isolatedKeys.size();
        }

        public synchronized void reset() {
            isolatedKeys.clear();
        }

        // A release can arrive after a world switch or a table removal, before the next tick.
        synchronized void revalidate(C ctx, int key, int scan, int mods) {
            Rule<C> held = isolatedKeys.get(key);
            if (held != null && !held.matcher.matches(ctx, key, scan, mods)) isolatedKeys.remove(key);
        }

        public synchronized boolean handleScreenKeyPressed(C ctx, int keyCode, int scanCode, int modifiers,
                                                           boolean bypassScreen, boolean focusedInput,
                                                           Runnable clearConflicts) {
            if (shouldBypassFlags(keyCode, bypassScreen, focusedInput)) {
                return false;
            }
            revalidate(ctx, keyCode, scanCode, modifiers);
            Integer box = Integer.valueOf(keyCode);
            if (isolatedKeys.containsKey(box)) {
                return true;
            }
            for (int i = 0; i < rules.size(); i++) {
                Rule<C> r = rules.get(i);
                if (!r.screenCapable) {
                    continue;
                }
                if (r.matcher.matches(ctx, keyCode, scanCode, modifiers)) {
                    if (r.action.execute(ctx, keyCode, scanCode, ACTION_PRESS, modifiers)) {
                        isolatedKeys.put(box, r);
                        if (clearConflicts != null) {
                            clearConflicts.run();
                        }
                        return true;
                    }
                }
            }
            return false;
        }

        public synchronized boolean handleScreenKeyReleased(int keyCode, Runnable clearConflicts) {
            if (isolatedKeys.remove(Integer.valueOf(keyCode)) != null) {
                if (clearConflicts != null) {
                    clearConflicts.run();
                }
                return true;
            }
            return false;
        }

        public synchronized boolean handleKeyEvent(C ctx, int keyCode, int scanCode, int action, int modifiers,
                                                   boolean bypassScreen, boolean focusedInput,
                                                   Runnable clearConflicts) {
            revalidate(ctx, keyCode, scanCode, modifiers);
            Integer box = Integer.valueOf(keyCode);
            if (action == ACTION_RELEASE) {
                if (isolatedKeys.remove(box) != null) {
                    if (clearConflicts != null) {
                        clearConflicts.run();
                    }
                    return true;
                }
                return false;
            }
            if (action == ACTION_REPEAT) {
                if (!isolatedKeys.containsKey(box)) {
                    return false;
                }
                if (!shouldBypassFlags(keyCode, bypassScreen, focusedInput)) {
                    for (int i = 0; i < rules.size(); i++) {
                        Rule<C> r = rules.get(i);
                        if (r.allowRepeat && r.matcher.matches(ctx, keyCode, scanCode, modifiers)) {
                            r.action.execute(ctx, keyCode, scanCode, ACTION_REPEAT, modifiers);
                            break;
                        }
                    }
                }
                return true;
            }
            if (action != ACTION_PRESS) {
                return false;
            }
            if (shouldBypassFlags(keyCode, bypassScreen, focusedInput)) {
                return false;
            }
            for (int i = 0; i < rules.size(); i++) {
                Rule<C> r = rules.get(i);
                if (r.matcher.matches(ctx, keyCode, scanCode, modifiers)) {
                    if (r.action.execute(ctx, keyCode, scanCode, ACTION_PRESS, modifiers)) {
                        isolatedKeys.put(box, r);
                        if (clearConflicts != null) {
                            clearConflicts.run();
                        }
                        return true;
                    }
                }
            }
            return false;
        }
    }

    private static final Engine<MinecraftClient> ENGINE = new Engine<MinecraftClient>();

    private GameHotkeyIsolator() {
    }

    /** Always lets ESC and F1-F12 pass straight through to vanilla/OS features. */
    public static boolean isAlwaysAllowedKey(int keyCode) {
        return keyCode == GLFW.GLFW_KEY_ESCAPE
                || (keyCode >= GLFW.GLFW_KEY_F1 && keyCode <= GLFW.GLFW_KEY_F12);
    }

    /** Pure bypass predicate covering safety keys, protected screens, and focused text inputs. */
    public static boolean shouldBypassFlags(int keyCode, boolean bypassScreen, boolean focusedInput) {
        return isAlwaysAllowedKey(keyCode) || bypassScreen || focusedInput;
    }

    /** Never intercept keys inside chat, pause menu, options, or keybinding configuration screens. */
    public static boolean isBypassScreen(Screen screen) {
        if (screen == null) {
            return false;
        }
        return screen instanceof ChatScreen
                || screen instanceof GameMenuScreen
                || screen instanceof KeybindsScreen
                || screen instanceof OptionsScreen
                || screen instanceof GameOptionsScreen;
    }

    /** Never intercept keys while any TextFieldWidget has active keyboard focus. */
    public static boolean hasFocusedTextInput(Screen screen) {
        if (screen == null) {
            return false;
        }
        Element focused = screen.getFocused();
        return focused instanceof TextFieldWidget && ((TextFieldWidget) focused).isFocused();
    }

    /** Dynamic KeyBinding match helper respecting player key remaps in vanilla Controls. */
    public static boolean matchesKeyBinding(KeyBinding binding, int keyCode, int scanCode) {
        return binding != null && !binding.isUnbound() && binding.matchesKey(keyCode, scanCode);
    }

    public static void registerRule(String id, boolean allowRepeat, boolean screenCapable,
                                    KeyMatcher<MinecraftClient> matcher,
                                    KeyAction<MinecraftClient> action) {
        ENGINE.register(new Rule<MinecraftClient>(id, allowRepeat, screenCapable, matcher, action));
    }

    public static void registerTableRule(String id, boolean repeat, boolean screen,
                                         KeyMatcher<MinecraftClient> matcher, KeyAction<MinecraftClient> action) {
        registerRule(id, repeat, screen, (mc, key, scan, mods) ->
                TableSeatAccess.current(mc) != null
                && !matchesKeyBinding(mc.options.chatKey, key, scan)
                && !matchesKeyBinding(mc.options.commandKey, key, scan)
                && matcher.matches(mc, key, scan, mods), action);
    }

    public static boolean onScreenKeyPressed(MinecraftClient mc, Screen screen,
                                             int keyCode, int scanCode, int modifiers) {
        if (mc == null) {
            return false;
        }
        return ENGINE.handleScreenKeyPressed(
                mc, keyCode, scanCode, modifiers,
                isBypassScreen(screen), hasFocusedTextInput(screen),
                () -> clearConflictingKeyBindings(mc, keyCode, scanCode));
    }

    public static boolean onScreenKeyReleased(MinecraftClient mc, Screen screen,
                                              int keyCode, int scanCode, int modifiers) {
        if (mc == null) {
            return false;
        }
        ENGINE.revalidate(mc, keyCode, scanCode, modifiers);
        return ENGINE.handleScreenKeyReleased(
                keyCode,
                () -> clearConflictingKeyBindings(mc, keyCode, scanCode));
    }

    public static boolean onKeyboardEvent(MinecraftClient mc, int keyCode, int scanCode,
                                          int action, int modifiers) {
        if (mc == null || mc.player == null || mc.world == null) {
            return false;
        }
        Screen screen = mc.currentScreen;
        return ENGINE.handleKeyEvent(
                mc, keyCode, scanCode, action, modifiers,
                isBypassScreen(screen), hasFocusedTextInput(screen),
                () -> clearConflictingKeyBindings(mc, keyCode, scanCode));
    }

    public static boolean isKeyIsolated(int keyCode) {
        return ENGINE.isKeyIsolated(keyCode);
    }

    public static void reset() {
        ENGINE.reset();
    }

    /** Clears pressed/queued state solely on conflicting non-mod KeyBindings without firing click(). */
    public static void clearConflictingKeyBindings(MinecraftClient mc, int keyCode, int scanCode) {
        if (mc == null || mc.options == null || mc.options.allKeys == null) {
            return;
        }
        KeyBinding[] all = mc.options.allKeys;
        for (int i = 0; i < all.length; i++) {
            KeyBinding kb = all[i];
            if (kb == null || kb.isUnbound()) {
                continue;
            }
            if (MOD_KEY_CATEGORY.equals(kb.getCategory())) {
                continue;
            }
            if (kb.matchesKey(keyCode, scanCode)) {
                kb.setPressed(false);
                while (kb.wasPressed()) {
                    // Drain stale click counter without invoking third-party handlers.
                }
            }
        }
    }
}
