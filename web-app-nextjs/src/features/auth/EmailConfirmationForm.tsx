"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { errorMessage } from "@/client/api/api-error";
import { useApi } from "@/client/auth/AppProviders";
import { useResetOnHide } from "@/shared/reset-on-hide";
import { BackToLogin } from "./BackToLogin";
import { fieldErrorProps } from "./field";
import { useInitialAccessCodeValues } from "./initial-values";
import { resendSuccessMessage } from "./resend-messages";
import { isValidAccessCode, isValidEmail } from "./validation";
import styles from "./AccessForm.module.css";

/** Tela Confirmar e-mail: e-mail e código pelo link ou digitados, com reenvio do código. */
export function EmailConfirmationForm() {
  const api = useApi();
  const initial = useInitialAccessCodeValues();
  const [email, setEmail] = useState(initial.email);
  const [code, setCode] = useState(initial.code);
  const [busy, setBusy] = useState(false);
  const [resending, setResending] = useState(false);
  const [done, setDone] = useState(false);
  const [error, setError] = useState("");
  const [resendMessage, setResendMessage] = useState("");
  // Os erros de campo só aparecem após uma tentativa, como nas demais telas de acesso.
  const [attempted, setAttempted] = useState(false);
  // O reenvio só depende do e-mail, então só ele é validado nesse caso.
  const [resendAttempted, setResendAttempted] = useState(false);
  // A tela fica guardada oculta ao sair dela: ao voltar, não traz um envio preso nem o resultado anterior.
  useResetOnHide(() => {
    setBusy(false);
    setResending(false);
    setDone(false);
    setError("");
    setResendMessage("");
    setAttempted(false);
    setResendAttempted(false);
  });

  const emailInvalid = !isValidEmail(email);
  const codeInvalid = !isValidAccessCode(code);
  const showEmailError = (attempted || resendAttempted) && emailInvalid;
  const showCodeError = attempted && codeInvalid;

  async function confirm(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    setAttempted(true);
    setResendMessage("");
    if (emailInvalid || codeInvalid || busy || done) return;
    setBusy(true);
    setError("");
    try {
      await api.confirmEmail(email.trim(), code);
      setDone(true);
    } catch (err) {
      setError(
        errorMessage(
          err,
          "Não foi possível confirmar o e-mail. O código pode estar errado, expirado ou já ter sido usado. Peça um novo código.",
        ),
      );
    } finally {
      setBusy(false);
    }
  }

  async function resend(): Promise<void> {
    if (emailInvalid) {
      setResendAttempted(true);
      return;
    }
    if (resending) return;
    setResending(true);
    setError("");
    setResendMessage("");
    try {
      await api.resendEmailConfirmation(email.trim());
      setResendMessage(resendSuccessMessage("email-confirmation"));
    } catch (err) {
      setError(errorMessage(err, "Não foi possível reenviar o código. Tente novamente."));
    } finally {
      setResending(false);
    }
  }

  return (
    <section className={styles.section} aria-labelledby="confirmation-title">
      {!done && <BackToLogin />}
      <p className={styles.eyebrow}>Acesso à conta</p>
      <h1 id="confirmation-title">Confirmar e-mail</h1>
      {done ? (
        <>
          <p className={styles.status} role="status">
            E-mail confirmado. Você já pode entrar na sua conta.
          </p>
          <Link className={styles.primaryLink} href="/entrar">
            Ir para entrar
          </Link>
        </>
      ) : (
        <>
          <p>Informe o código de 5 números que enviamos para o seu e-mail.</p>
          <form className={styles.form} onSubmit={confirm} noValidate>
            <label htmlFor="email">E-mail</label>
            <input
              id="email"
              className={styles.input}
              type="email"
              autoComplete="email"
              required
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              {...fieldErrorProps("email", showEmailError)}
            />
            {showEmailError && (
              <p id="email-error" className={styles.alert} role="alert">
                Informe um e-mail válido.
              </p>
            )}
            <label htmlFor="code">Código de confirmação</label>
            <input
              id="code"
              className={styles.input}
              type="text"
              inputMode="numeric"
              autoComplete="one-time-code"
              pattern="[0-9]{5}"
              maxLength={5}
              required
              value={code}
              onChange={(event) => setCode(event.target.value)}
              {...fieldErrorProps("code", showCodeError)}
            />
            {showCodeError && (
              <p id="code-error" className={styles.alert} role="alert">
                O código tem 5 números.
              </p>
            )}
            <button type="submit" className={styles.button} disabled={busy}>
              {busy ? "Confirmando…" : "Confirmar e-mail"}
            </button>
          </form>
          {error && (
            <p className={`${styles.alert} ${styles.formError}`} role="alert">
              {error}
            </p>
          )}
          <button type="button" className={`${styles.button} ${styles.secondary}`} onClick={resend} disabled={resending}>
            {resending ? "Reenviando…" : "Reenviar código"}
          </button>
          {resendMessage && (
            <p className={`${styles.status} ${styles.formStatus}`} role="status">
              {resendMessage}
            </p>
          )}
        </>
      )}
    </section>
  );
}
