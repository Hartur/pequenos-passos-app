"use client";

import { useState } from "react";
import { errorMessage } from "@/client/api/api-error";
import { useApi } from "@/client/auth/AppProviders";
import { resendSuccessMessage, type ResendPurpose } from "./resend-messages";
import { isValidEmail } from "./validation";
import styles from "./AccessForm.module.css";

/**
 * Botão que pede um novo e-mail com código. O intervalo entre envios é aplicado só pela API; a tela
 * não faz contagem regressiva. Com o e-mail inválido, não chama a API e pede para marcar o campo.
 */
export function ResendCode({ email, purpose, onInvalidEmail }: { email: string; purpose: ResendPurpose; onInvalidEmail?: () => void }) {
  const api = useApi();
  const [resending, setResending] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  async function resend(): Promise<void> {
    const address = email.trim();
    if (!isValidEmail(address)) {
      onInvalidEmail?.();
      return;
    }
    if (resending) return;
    setResending(true);
    setMessage("");
    setError("");
    try {
      await (purpose === "password-reset" ? api.requestPasswordReset(address) : api.resendEmailConfirmation(address));
      setMessage(resendSuccessMessage(purpose));
    } catch (err) {
      setError(errorMessage(err, "Não foi possível reenviar o e-mail. Tente novamente."));
    } finally {
      setResending(false);
    }
  }

  return (
    <>
      <button type="button" className={`${styles.button} ${styles.secondary}`} onClick={resend} disabled={resending}>
        {resending ? "Reenviando…" : "Reenviar e-mail"}
      </button>
      {message && (
        <p className={`${styles.status} ${styles.formStatus}`} role="status">
          {message}
        </p>
      )}
      {error && (
        <p className={`${styles.alert} ${styles.formError}`} role="alert">
          {error}
        </p>
      )}
    </>
  );
}
