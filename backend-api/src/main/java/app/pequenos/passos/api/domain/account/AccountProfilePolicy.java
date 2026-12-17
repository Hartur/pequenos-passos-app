package app.pequenos.passos.api.domain.account;

import java.time.DateTimeException;
import java.time.ZoneId;

/** Profile rules shared by registration and profile updates, free of Spring and persistence. */
public final class AccountProfilePolicy {
    public static final String DEFAULT_TIMEZONE = "UTC";

    /** Timezone for a new account: a missing or blank value falls back to {@link #DEFAULT_TIMEZONE}. */
    public String timezoneForRegistration(String timezone) {
        if (timezone == null || timezone.isBlank()) return DEFAULT_TIMEZONE;
        return parseTimezone(timezone);
    }

    /**
     * Resolves a partial profile update. A null field keeps the current value; a display name
     * is trimmed and cannot be blank; a timezone, when present, must be a valid zone id.
     */
    public Profile applyUpdate(Profile current, String requestedDisplayName, String requestedTimezone) {
        if (requestedDisplayName != null && requestedDisplayName.trim().isEmpty()) {
            throw new AccountProfileViolation(AccountProfileViolation.INVALID_DISPLAY_NAME);
        }
        String displayName = requestedDisplayName == null ? current.displayName() : requestedDisplayName.trim();
        String timezone = requestedTimezone == null ? current.timezone() : parseTimezone(requestedTimezone);
        return new Profile(displayName, timezone);
    }

    /** Strict parse: any value that is not a valid zone id, blank included, is rejected. */
    public String parseTimezone(String timezone) {
        if (timezone == null) throw new AccountProfileViolation(AccountProfileViolation.INVALID_TIMEZONE);
        try {
            return ZoneId.of(timezone).getId();
        } catch (DateTimeException exception) {
            throw new AccountProfileViolation(AccountProfileViolation.INVALID_TIMEZONE);
        }
    }

    public record Profile(String displayName, String timezone) { }
}
