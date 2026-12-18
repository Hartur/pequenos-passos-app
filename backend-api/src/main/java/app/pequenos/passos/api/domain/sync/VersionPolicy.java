package app.pequenos.passos.api.domain.sync;

/** Optimistic-concurrency rule shared by the write endpoints and the sync protocol. */
public final class VersionPolicy {
    /** An absent expected version means "no check" (the web client does not send versions). */
    public boolean isStale(Long expectedVersion, long currentVersion) {
        return expectedVersion != null && expectedVersion != currentVersion;
    }
}
