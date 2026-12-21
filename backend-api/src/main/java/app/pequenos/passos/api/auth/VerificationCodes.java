package app.pequenos.passos.api.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Short numeric codes for email confirmation and password reset. Only a hash salted with the token id is stored, and a
 * code is always checked against one account's latest token, never used to find the account.
 */
final class VerificationCodes {
    static final int MAX_FAILED_ATTEMPTS = 5;
    /** Codes an account may receive per flow; each code allows MAX_FAILED_ATTEMPTS guesses, so this caps guessing. */
    static final int MAX_CODES_PER_HOUR = 5;
    static final int MAX_CODES_PER_DAY = 10;

    /** Whether another code may be issued, given how many the account received in the last hour and the last 24 hours. */
    static boolean canIssue(long issuedInLastHour, long issuedInLastDay) {
        return issuedInLastHour < MAX_CODES_PER_HOUR && issuedInLastDay < MAX_CODES_PER_DAY;
    }
    /** Minimum wait after the 1st, 2nd, 3rd and every later code of a sequence. */
    private static final List<Duration> RESEND_WAITS = List.of(
            Duration.ofSeconds(30), Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(10));
    /** A pause longer than this ends the sequence, so the wait starts over at the shortest one. */
    private static final Duration RESEND_RESET = Duration.ofHours(5);

    /** Whether enough time passed to send another code, given when the latest ones were issued, newest first. */
    static boolean resendAllowed(List<Instant> issuedLatestFirst, Instant now) {
        if (issuedLatestFirst.isEmpty()) return true;
        Duration elapsed = Duration.between(issuedLatestFirst.getFirst(), now);
        if (elapsed.compareTo(RESEND_RESET) > 0) return true;
        int sent = 1;
        while (sent < Math.min(issuedLatestFirst.size(), RESEND_WAITS.size())
                && Duration.between(issuedLatestFirst.get(sent), issuedLatestFirst.get(sent - 1)).compareTo(RESEND_RESET) <= 0) {
            sent++;
        }
        return elapsed.compareTo(RESEND_WAITS.get(sent - 1)) >= 0;
    }

    static final long VALIDITY_SECONDS = 1800;
    private static final SecureRandom RANDOM = new SecureRandom();

    private VerificationCodes() { }

    static String generate() { return String.format("%05d", RANDOM.nextInt(100_000)); }

    static String hash(UUID tokenId, String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest((tokenId + ":" + code).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 indisponível.", exception);
        }
    }

    static boolean matches(UUID tokenId, String code, String storedHash) {
        if (code == null || !code.matches("\\d{5}")) return false;
        return MessageDigest.isEqual(hash(tokenId, code).getBytes(StandardCharsets.US_ASCII), storedHash.getBytes(StandardCharsets.US_ASCII));
    }
}
