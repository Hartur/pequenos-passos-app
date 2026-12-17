package app.pequenos.passos.api.domain.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.pequenos.passos.api.domain.account.AccountProfilePolicy.Profile;
import org.junit.jupiter.api.Test;

class AccountProfilePolicyTests {
    private final AccountProfilePolicy policy = new AccountProfilePolicy();
    private final Profile current = new Profile("Ana", "America/Sao_Paulo");

    @Test
    void nullFieldsKeepTheCurrentProfile() {
        assertThat(policy.applyUpdate(current, null, null)).isEqualTo(current);
    }

    @Test
    void displayNameIsTrimmed() {
        assertThat(policy.applyUpdate(current, "  Bia  ", null)).isEqualTo(new Profile("Bia", "America/Sao_Paulo"));
    }

    @Test
    void blankDisplayNameIsRejected() {
        assertViolation(() -> policy.applyUpdate(current, "   ", null), "INVALID_DISPLAY_NAME");
    }

    @Test
    void displayNameIsCheckedBeforeTimezone() {
        assertViolation(() -> policy.applyUpdate(current, "", "Not/AZone"), "INVALID_DISPLAY_NAME");
    }

    @Test
    void validTimezoneReplacesTheCurrentOne() {
        assertThat(policy.applyUpdate(current, null, "Europe/Lisbon")).isEqualTo(new Profile("Ana", "Europe/Lisbon"));
    }

    @Test
    void invalidOrBlankTimezoneIsRejectedOnUpdate() {
        assertViolation(() -> policy.applyUpdate(current, null, "Not/AZone"), "INVALID_TIMEZONE");
        assertViolation(() -> policy.applyUpdate(current, null, ""), "INVALID_TIMEZONE");
        assertViolation(() -> policy.applyUpdate(current, null, "  "), "INVALID_TIMEZONE");
    }

    @Test
    void registrationDefaultsMissingOrBlankTimezoneToUtc() {
        assertThat(policy.timezoneForRegistration(null)).isEqualTo("UTC");
        assertThat(policy.timezoneForRegistration("  ")).isEqualTo("UTC");
        assertThat(policy.timezoneForRegistration("America/Sao_Paulo")).isEqualTo("America/Sao_Paulo");
    }

    @Test
    void registrationRejectsInvalidTimezone() {
        assertViolation(() -> policy.timezoneForRegistration("Not/AZone"), "INVALID_TIMEZONE");
    }

    private void assertViolation(Runnable action, String code) {
        assertThatThrownBy(action::run)
                .isInstanceOf(AccountProfileViolation.class)
                .extracting(error -> ((AccountProfileViolation) error).code())
                .isEqualTo(code);
    }
}
