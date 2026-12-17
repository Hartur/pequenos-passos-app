package app.pequenos.passos.api.auth;

/** Published inside the transaction that stores a confirmation code; the email is sent only after it commits. */
record EmailConfirmationRequested(String email, String code, String confirmationUrl) {
    @Override public String toString() { return "EmailConfirmationRequested[redacted]"; }
}
