"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { errorMessage, isApiError } from "@/client/api/api-error";
import { useApi } from "@/client/auth/AppProviders";
import { RedirectIfSignedIn } from "@/client/auth/RedirectIfSignedIn";
import { PasswordToggle } from "@/shared/password-toggle/PasswordToggle";
import { useResetOnHide } from "@/shared/reset-on-hide";
import { setHandoffEmail } from "./email-handoff";
import { fieldErrorProps } from "./field";
import { isValidEmail } from "./validation";
import styles from "./AccessForm.module.css";

/** Tela Entrar. Ao entrar, `RedirectIfSignedIn` leva ao `returnUrl` validado ou a Hoje. */
export function LoginForm() {
  const api = useApi();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [passwordVisible, setPasswordVisible] = useState(false);
  // Os erros de campo só aparecem após o envio, para não mover os links ao sair de um campo.
  const [attempted, setAttempted] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [emailNotConfirmed, setEmailNotConfirmed] = useState(false);
  // Ao sair da tela (inclusive depois de entrar), o App Router a guarda oculta: nada de senha nem envio preso.
  useResetOnHide(() => {
    setPassword("");
    setPasswordVisible(false);
    setAttempted(false);
    setBusy(false);
    setError("");
    setEmailNotConfirmed(false);
  });

  const emailInvalid = !isValidEmail(email);
  const passwordInvalid = password.length === 0;
  const showEmailError = attempted && emailInvalid;
  const showPasswordError = attempted && passwordInvalid;

  async function submit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    setAttempted(true);
    if (emailInvalid || passwordInvalid || busy) return;
    setBusy(true);
    setError("");
    setEmailNotConfirmed(false);
    try {
      await api.login({ email, password });
    } catch (err) {
      setEmailNotConfirmed(isApiError(err, 403, "EMAIL_NOT_CONFIRMED"));
      setError(errorMessage(err, "Não foi possível entrar. Confira seus dados e tente novamente."));
      setBusy(false);
    }
  }

  return (
    <section className={styles.section} aria-labelledby="login-title">
      <RedirectIfSignedIn />
      <p className={styles.eyebrow}>Bem-vinda(o) de volta</p>
      <h1 id="login-title">Entre na sua conta</h1>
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
          {...fieldErrorProps("email", showEmailError)}
        />
        {showEmailError && (
          <p id="email-error" className={styles.alert} role="alert">
            Informe um e-mail válido.
          </p>
        )}
        <div className={styles.labelRow}>
          <label htmlFor="password">Senha</label>
          <Link href="/recuperar-senha">Esqueci minha senha</Link>
        </div>
        <div className={styles.passwordField}>
          <input
            id="password"
            className={styles.input}
            type={passwordVisible ? "text" : "password"}
            autoComplete="current-password"
            required
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            {...fieldErrorProps("password", showPasswordError)}
          />
          <PasswordToggle
            className={styles.passwordToggle}
            controls="password"
            visible={passwordVisible}
            onToggle={() => setPasswordVisible((visible) => !visible)}
          />
        </div>
        {showPasswordError && (
          <p id="password-error" className={styles.alert} role="alert">
            Informe sua senha.
          </p>
        )}
        <button type="submit" className={styles.button} disabled={busy}>
          {busy ? "Entrando…" : "Entrar"}
        </button>
      </form>
      {error && (
        <p className={`${styles.alert} ${styles.formError}`} role="alert">
          {error}
        </p>
      )}
      {emailNotConfirmed && (
        <Link href="/confirmar-email" onClick={() => setHandoffEmail(email)}>
          Confirmar e-mail com o código
        </Link>
      )}
      <p className={styles.switch}>
        Ainda não tem conta? <Link href="/cadastro">Criar conta</Link>
      </p>
    </section>
  );
}
