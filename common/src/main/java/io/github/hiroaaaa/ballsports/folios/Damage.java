package io.github.hiroaaaa.ballsports.folios;

public final class Damage {
    public enum Type { NORMAL, EXPLOSION, SONIC, POTION, LIGHTNING }
    public final Type type;
    public final boolean ignoresArmor, unblockable;

    public Damage(Type type, boolean ignoresArmor, boolean unblockable) {
        this.type = java.util.Objects.requireNonNull(type);
        this.ignoresArmor = ignoresArmor;
        this.unblockable = unblockable;
    }
}
