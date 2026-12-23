"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { errorMessage } from "@/client/api/api-error";
import { useApi } from "@/client/auth/AppProviders";
import { useResetOnHide } from "@/shared/reset-on-hide";
import { RedirectIfSignedIn } from "@/client/auth/RedirectIfSignedIn";
import { BackToLogin } from "./BackToLogin";
import { setHandoffEmail } from "./email-handoff";
import { fieldErrorProps } from "./field";
import { ResendCode } from "./ResendCode";
import { isValidEmail } from "./validation";
import styles from "./AccessForm.module.css";

/** Tela Recuperar senha: pede o código por e-mail, com resposta neutra. */
export function PasswordResetRequestForm() {
  const api = useApi();
  const [email, setEmail] = useState("");
  const [touched, setTouched] = useState(false);
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState(false);
  const [error, setError] = useState("");
  // A tela fica guardada oculta ao sair dela: ao voltar, o pedido pode ser feito de novo.
  useResetOnHide(() => {
    setTouched(false);
    setBusy(false);
    setSent(false);
    setError("");
  });

  const emailInvalid = !isValidEmail(email);
  const showEmailError = touched && emailInvalid;

  async function submit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (emailInvalid) {
      setTouched(true);
      return;
    }
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      await api.requestPasswordReset(email);
      setSent(true);
    } catch (err) {
      setError(errorMessage(err, "Não foi possível enviar a solicitação. Tente novamente."));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className={styles.section} aria-labelledby="reset-request-title">
      <RedirectIfSignedIn />
      <BackToLogin />
      <p className={styles.eyebrow}>Acesso à conta</p>
      <h1 id="reset-request-title">Recuperar senha</h1>
      {sent ? (
        <>
          <p className={styles.status} role="status">
            Se houver uma conta associada a esse e-mail, enviaremos um código de 5 números para redefinir sua senha.
          </p>
          <Link className={styles.primaryLink} href="/redefinir-senha" onClick={() => setHandoffEmail(email)}>
            Já tenho o código
          </Link>
          <ResendCode email={email} purpose="password-reset" onInvalidEmail={() => setTouched(true)} />
        </>
      ) : (
        <>
          <p>Informe seu e-mail para receber um código de redefinição.</p>
          <form className={styles.form} onSubmit={submit} noValidate>
            <label htmlFor="email">E-mail</label>
            <input
              id="email"
              className={styles.input}
              type="email"
              autoComplete="email"
              required
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              onBlur={() => setTouched(true)}
              {...fieldErrorProps("email", showEmailError)}
            />
            {showEmailError && (
              <p id="email-error" className={styles.alert} role="alert">
                Informe um e-mail válido.
              </p>
            )}
            <button type="submit" className={styles.button} disabled={busy}>
              {busy ? "Enviando…" : "Enviar código"}
            </button>
          </form>
          {error && (
            <p className={`${styles.alert} ${styles.formError}`} role="alert">
              {error}
            </p>
          )}
        </>
      )}
    </section>
  );
}
