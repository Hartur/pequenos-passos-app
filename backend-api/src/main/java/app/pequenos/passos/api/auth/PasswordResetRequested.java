package app.pequenos.passos.api.auth;

/** Published inside the transaction that stores a reset code; the email is sent only after it commits. */
record PasswordResetRequested(String email, String code, String resetUrl) {
    @Override public String toString() { return "PasswordResetRequested[redacted]"; }
}
