"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { errorMessage } from "@/client/api/api-error";
import { useApi } from "@/client/auth/AppProviders";
import { RedirectIfSignedIn } from "@/client/auth/RedirectIfSignedIn";
import { TERMS_VERSION } from "@/features/legal/terms-version";
import { PasswordToggle } from "@/shared/password-toggle/PasswordToggle";
import { useResetOnHide } from "@/shared/reset-on-hide";
import { setHandoffEmail } from "./email-handoff";
import { fieldErrorProps } from "./field";
import { ResendCode } from "./ResendCode";
import { isValidDisplayName, isValidEmail, isValidNewPassword } from "./validation";
import styles from "./AccessForm.module.css";

/** Tela Criar conta, com o aceite obrigatório dos Termos de Uso e da Política de Privacidade. */
export function RegisterForm() {
  const api = useApi();
  const [displayName, setDisplayName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [acceptTerms, setAcceptTerms] = useState(false);
  const [passwordVisible, setPasswordVisible] = useState(false);
  // Os erros de campo só aparecem após o envio, para não mover os links ao sair de um campo.
  const [attempted, setAttempted] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [submitted, setSubmitted] = useState(false);
  // A tela fica guardada oculta ao sair dela: ao voltar, o formulário reaparece sem a senha.
  useResetOnHide(() => {
    setPassword("");
    setPasswordVisible(false);
    setAttempted(false);
    setBusy(false);
    setError("");
    setSubmitted(false);
  });

  const invalid = {
    displayName: !isValidDisplayName(displayName),
    email: !isValidEmail(email),
    password: !isValidNewPassword(password),
    acceptTerms: !acceptTerms,
  };
  const show = (field: keyof typeof invalid) => attempted && invalid[field];

  async function submit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    setAttempted(true);
    if (Object.values(invalid).some(Boolean) || busy) return;
    setBusy(true);
    setError("");
    try {
      // A API registra a versão aceita; a marcação em si não é enviada.
      await api.register({
        displayName,
        email,
        password,
        timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
        acceptedTermsVersion: TERMS_VERSION,
      });
      setSubmitted(true);
    } catch (err) {
      setError(errorMessage(err, "Não foi possível criar a conta. Tente novamente."));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className={styles.section} aria-labelledby="register-title">
      <RedirectIfSignedIn />
      <p className={styles.eyebrow}>Comece no seu ritmo</p>
      <h1 id="register-title">Crie sua conta</h1>
      {submitted ? (
        <>
          <p className={styles.status} role="status">
            Conta criada. Enviamos um código de 5 números para o e-mail informado. Confirme seu e-mail antes de entrar.
          </p>
          <Link className={styles.primaryLink} href="/confirmar-email" onClick={() => setHandoffEmail(email)}>
            Confirmar e-mail
          </Link>
          <ResendCode email={email} purpose="email-confirmation" />
        </>
      ) : (
        <form className={styles.form} onSubmit={submit} noValidate>
          <label htmlFor="displayName">Como podemos chamar você?</label>
          <input
            id="displayName"
            className={styles.input}
            autoComplete="name"
            required
            value={displayName}
            onChange={(event) => setDisplayName(event.target.value)}
            {...fieldErrorProps("displayName", show("displayName"))}
          />
          {show("displayName") && (
            <p id="displayName-error" className={styles.alert} role="alert">
              Informe um nome com até 80 caracteres.
            </p>
          )}
          <label htmlFor="email">E-mail</label>
          <input
            id="email"
            className={styles.input}
            type="email"
            autoComplete="email"
            required
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            {...fieldErrorProps("email", show("email"))}
          />
          {show("email") && (
            <p id="email-error" className={styles.alert} role="alert">
              Informe um e-mail válido.
            </p>
          )}
          <label htmlFor="password">Senha (mínimo de 12 caracteres)</label>
          <div className={styles.passwordField}>
            <input
              id="password"
              className={styles.input}
              type={passwordVisible ? "text" : "password"}
              autoComplete="new-password"
              required
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              {...fieldErrorProps("password", show("password"))}
            />
            <PasswordToggle
              className={styles.passwordToggle}
              controls="password"
              visible={passwordVisible}
              onToggle={() => setPasswordVisible((visible) => !visible)}
            />
          </div>
          {show("password") && (
            <p id="password-error" className={styles.alert} role="alert">
              A senha precisa ter entre 12 e 72 caracteres (letras acentuadas e símbolos contam como mais de um).
            </p>
          )}
          <div className={styles.terms}>
            <input
              id="acceptTerms"
              type="checkbox"
              required
              checked={acceptTerms}
              onChange={(event) => setAcceptTerms(event.target.checked)}
              {...fieldErrorProps("acceptTerms", show("acceptTerms"))}
            />
            <label htmlFor="acceptTerms">
              Li e aceito os{" "}
              <a href="/termos" target="_blank" rel="noopener">
                Termos de Uso e a Política de Privacidade<span className="sr-only"> (abre em nova aba)</span>
              </a>
            </label>
          </div>
          {show("acceptTerms") && (
            <p id="acceptTerms-error" className={styles.alert} role="alert">
              Para criar a conta, aceite os Termos de Uso e a Política de Privacidade.
            </p>
          )}
          <button type="submit" className={styles.button} disabled={busy}>
            {busy ? "Criando…" : "Criar conta"}
          </button>
        </form>
      )}
      {error && (
        <p className={`${styles.alert} ${styles.formError}`} role="alert">
          {error}
        </p>
      )}
      <p className={styles.switch}>
        Já tem conta? <Link href="/entrar">Entrar</Link>
      </p>
    </section>
  );
}
