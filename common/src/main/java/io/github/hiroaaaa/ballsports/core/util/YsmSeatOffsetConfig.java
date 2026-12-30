package io.github.hiroaaaa.ballsports.core.util;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Thread-safe, server-safe store for optional per-model YSM seat Y-offset overrides.
 *
 * <p>Populated on the client from {@code config/ballsports-client.json} ({@code ysmSeatYOffsets}).
 * Dedicated servers never load client settings, so overrides stay empty and automatic scaling applies.
 */
public final class YsmSeatOffsetConfig {
    public static final double MIN_OFFSET = -1.5D;
    public static final double MAX_OFFSET = 1.5D;
    public static final String PLAYER_KEY = "player";
    public static final String MAID_KEY = "maid";
    public static final String WILDCARD_KEY = "*";

    private static volatile Map<String, Double> overrides = Collections.emptyMap();

    private YsmSeatOffsetConfig() {
    }

    /** Normalizes a model ID key for resilient matching across separators, case, and {@code .ysm} suffix. */
    public static String normalizeKey(String rawKey) {
        if (rawKey == null) {
            return "";
        }
        String k = rawKey.trim().toLowerCase(Locale.ROOT).replace('\\', '/');
        while (k.endsWith(".ysm")) {
            k = k.substring(0, k.length() - 4);
        }
        return k.trim();
    }

    public static double clampOffset(double value) {
        if (!Double.isFinite(value)) {
            return 0.0D;
        }
        return Math.max(MIN_OFFSET, Math.min(MAX_OFFSET, value));
    }

    /** Returns a mutable sanitized copy suitable for config persistence and JSON serialization. */
    public static Map<String, Double> sanitize(Map<String, Double> raw) {
        Map<String, Double> clean = new LinkedHashMap<String, Double>();
        if (raw == null || raw.isEmpty()) {
            return clean;
        }
        for (Map.Entry<String, Double> entry : raw.entrySet()) {
            String key = normalizeKey(entry.getKey());
            Double val = entry.getValue();
            if (key.isEmpty() || val == null || !Double.isFinite(val)) {
                continue;
            }
            clean.put(key, Double.valueOf(clampOffset(val.doubleValue())));
        }
        return clean;
    }

    public static void setOverrides(Map<String, Double> raw) {
        Map<String, Double> clean = sanitize(raw);
        overrides = clean.isEmpty()
                ? Collections.<String, Double>emptyMap()
                : Collections.unmodifiableMap(clean);
    }

    public static Map<String, Double> snapshot() {
        return overrides;
    }

    public static void clear() {
        overrides = Collections.emptyMap();
    }

    /**
     * Resolves an optional custom Y offset for an active YSM entity.
     * Priority: exact normalized model ID -> basename after {@code /} or {@code :} -> role ({@code player}/{@code maid}) -> {@code *}.
     */
    public static double lookup(String modelId, boolean isPlayer, boolean ysmActive) {
        if (!ysmActive) {
            return 0.0D;
        }
        Map<String, Double> map = overrides;
        if (map.isEmpty()) {
            return 0.0D;
        }
        String norm = normalizeKey(modelId);
        if (!norm.isEmpty()) {
            Double exact = map.get(norm);
            if (exact != null) {
                return exact.doubleValue();
            }
            int slash = norm.lastIndexOf('/');
            int colon = norm.lastIndexOf(':');
            int cut = Math.max(slash, colon);
            if (cut >= 0 && cut + 1 < norm.length()) {
                Double base = map.get(norm.substring(cut + 1));
                if (base != null) {
                    return base.doubleValue();
                }
            }
        }
        Double role = map.get(isPlayer ? PLAYER_KEY : MAID_KEY);
        if (role != null) {
            return role.doubleValue();
        }
        Double wildcard = map.get(WILDCARD_KEY);
        return wildcard != null ? wildcard.doubleValue() : 0.0D;
    }
}
