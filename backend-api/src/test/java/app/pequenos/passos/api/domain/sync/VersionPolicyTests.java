package app.pequenos.passos.api.domain.sync;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VersionPolicyTests {
    private final VersionPolicy policy = new VersionPolicy();

    @Test
    void absentExpectedVersionIsNeverStale() {
        assertThat(policy.isStale(null, 7)).isFalse();
    }

    @Test
    void matchingVersionIsNotStale() {
        assertThat(policy.isStale(3L, 3)).isFalse();
    }

    @Test
    void differentVersionIsStaleInBothDirections() {
        assertThat(policy.isStale(2L, 3)).isTrue();
        assertThat(policy.isStale(4L, 3)).isTrue();
    }
}
