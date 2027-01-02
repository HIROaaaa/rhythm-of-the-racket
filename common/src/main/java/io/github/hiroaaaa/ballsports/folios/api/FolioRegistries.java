package io.github.hiroaaaa.ballsports.folios.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Separate namespaces per content kind. The host supplies definition types. */
@Experimental
public final class FolioRegistries<C, K, S, D, M> {
    public final Registry<C> creatures = new Registry<>();
    public final Registry<K> cards = new Registry<>();
    public final Registry<S> skills = new Registry<>();
    public final Registry<D> dimensions = new Registry<>();
    public final Registry<M> modes = new Registry<>();

    public static final class Registry<T> {
        private final Map<FolioId, T> entries = new LinkedHashMap<>();

        public void register(FolioId id, T definition) {
            if (entries.putIfAbsent(Objects.requireNonNull(id), Objects.requireNonNull(definition)) != null) {
                throw new IllegalArgumentException("Duplicate definition " + id);
            }
        }

        public T require(FolioId id) {
            T value = entries.get(id);
            if (value == null) throw new IllegalArgumentException("Unknown definition " + id);
            return value;
        }
    }
}
