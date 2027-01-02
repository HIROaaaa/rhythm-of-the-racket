package io.github.hiroaaaa.ballsports.folios.api;

@Experimental
public final class FolioId {
    public final String namespace, path;

    public FolioId(String namespace, String path) {
        if (!namespace.matches("[a-z0-9_.-]+") || !path.matches("[a-z0-9_./-]+")) {
            throw new IllegalArgumentException(namespace + ":" + path);
        }
        this.namespace = namespace;
        this.path = path;
    }

    @Override public String toString() { return namespace + ":" + path; }
    @Override public int hashCode() { return 31 * namespace.hashCode() + path.hashCode(); }
    @Override public boolean equals(Object obj) {
        if (!(obj instanceof FolioId)) return false;
        FolioId other = (FolioId) obj;
        return namespace.equals(other.namespace) && path.equals(other.path);
    }
}
