package app.pequenos.passos.api.auth;

/** Current version of the Termos de Uso e Política de Privacidade that a new account must accept. */
public final class TermsOfUse {
    /** Must match the version published by the web app (TERMS_VERSION) and sent by the Android app. */
    public static final String CURRENT_VERSION = "2026-12-21";

    private TermsOfUse() { }

    public static boolean isCurrent(String version) {
        return CURRENT_VERSION.equals(version);
    }
}
