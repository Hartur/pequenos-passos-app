"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { errorMessage } from "@/client/api/api-error";
import { useApi } from "@/client/auth/AppProviders";
import { PasswordToggle } from "@/shared/password-toggle/PasswordToggle";
import { useResetOnHide } from "@/shared/reset-on-hide";
import { BackToLogin } from "./BackToLogin";
import { fieldErrorProps } from "./field";
import { useInitialAccessCodeValues } from "./initial-values";
import { ResendCode } from "./ResendCode";
import { isValidAccessCode, isValidEmail, isValidNewPassword } from "./validation";
import styles from "./AccessForm.module.css";

type Field = "email" | "code" | "password" | "confirmation";

/** Tela Criar nova senha: e-mail e código pelo link ou digitados, e a nova senha com confirmação. */
export function PasswordResetForm() {
  const api = useApi();
  const router = useRouter();
  const initial = useInitialAccessCodeValues();
  const [values, setValues] = useState<Record<Field, string>>({ ...initial, password: "", confirmation: "" });
  const [touched, setTouched] = useState<Record<Field, boolean>>({ email: false, code: false, password: false, confirmation: false });
  // Um só estado para a nova senha e a confirmação: mostrar ou ocultar vale para os dois campos.
  const [passwordsVisible, setPasswordsVisible] = useState(false);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const [error, setError] = useState("");
  // A tela fica guardada oculta ao sair dela: ao voltar, as senhas digitadas e o resultado anterior somem.
  useResetOnHide(() => {
    setValues((current) => ({ ...current, password: "", confirmation: "" }));
    setTouched({ email: false, code: false, password: false, confirmation: false });
    setPasswordsVisible(false);
    setBusy(false);
    setDone(false);
    setError("");
  });

  const invalid: Record<Field, boolean> = {
    email: !isValidEmail(values.email),
    code: !isValidAccessCode(values.code),
    password: !isValidNewPassword(values.password),
    confirmation: values.confirmation.length === 0,
  };
  const mismatch = values.password !== values.confirmation;
  const show = (field: Field) => touched[field] && invalid[field];
  const showMismatch = touched.confirmation && mismatch;

  const update = (field: Field) => (event: { target: { value: string } }) =>
    setValues((current) => ({ ...current, [field]: event.target.value }));
  const touch = (field: Field) => () => setTouched((current) => ({ ...current, [field]: true }));

  async function submit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (Object.values(invalid).some(Boolean) || mismatch) {
      setTouched({ email: true, code: true, password: true, confirmation: true });
      return;
    }
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      await api.confirmPasswordReset(values.email.trim(), values.code, values.password);
      setDone(true);
    } catch (err) {
      setError(errorMessage(err, "O código está errado, expirou ou já foi usado. Solicite uma nova recuperação de senha."));
    } finally {
      setBusy(false);
    }
  }

  const toggle = (
    <PasswordToggle
      className={styles.passwordToggle}
      controls="password confirmation"
      label="senhas"
      visible={passwordsVisible}
      onToggle={() => setPasswordsVisible((visible) => !visible)}
    />
  );

  return (
    <section className={styles.section} aria-labelledby="reset-title">
      {!done && <BackToLogin />}
      <p className={styles.eyebrow}>Acesso à conta</p>
      <h1 id="reset-title">Criar nova senha</h1>
      {done ? (
        <>
          <p className={styles.status} role="status">
            Senha redefinida. Você já pode entrar com a nova senha.
          </p>
          <button type="button" className={styles.button} onClick={() => router.push("/entrar")}>
            Ir para entrar
          </button>
        </>
      ) : (
        <>
          <p>Informe o código de 5 números que enviamos para o seu e-mail e escolha a nova senha.</p>
          <form className={styles.form} onSubmit={submit} noValidate>
            <label htmlFor="email">E-mail</label>
            <input
              id="email"
              className={styles.input}
              type="email"
              autoComplete="email"
              required
              value={values.email}
              onChange={update("email")}
              onBlur={touch("email")}
              {...fieldErrorProps("email", show("email"))}
            />
            {show("email") && (
              <p id="email-error" className={styles.alert} role="alert">
                Informe um e-mail válido.
              </p>
            )}
            <label htmlFor="code">Código de recuperação</label>
            <input
              id="code"
              className={styles.input}
              type="text"
              inputMode="numeric"
              autoComplete="one-time-code"
              pattern="[0-9]{5}"
              maxLength={5}
              required
              value={values.code}
              onChange={update("code")}
              onBlur={touch("code")}
              {...fieldErrorProps("code", show("code"))}
            />
            {show("code") && (
              <p id="code-error" className={styles.alert} role="alert">
                O código tem 5 números.
              </p>
            )}
            <label htmlFor="password">Nova senha (mínimo de 12 caracteres)</label>
            <div className={styles.passwordField}>
              <input
                id="password"
                className={styles.input}
                type={passwordsVisible ? "text" : "password"}
                autoComplete="new-password"
                required
                value={values.password}
                onChange={update("password")}
                onBlur={touch("password")}
                {...fieldErrorProps("password", show("password"))}
              />
              {toggle}
            </div>
            {show("password") && (
              <p id="password-error" className={styles.alert} role="alert">
                A senha precisa ter entre 12 e 72 caracteres (letras acentuadas e símbolos contam como mais de um).
              </p>
            )}
            <label htmlFor="confirmation">Confirme a nova senha</label>
            <div className={styles.passwordField}>
              <input
                id="confirmation"
                className={styles.input}
                type={passwordsVisible ? "text" : "password"}
                autoComplete="new-password"
                required
                value={values.confirmation}
                onChange={update("confirmation")}
                onBlur={touch("confirmation")}
                {...fieldErrorProps("confirmation", showMismatch)}
              />
              {toggle}
            </div>
            {showMismatch && (
              <p id="confirmation-error" className={styles.alert} role="alert">
                As senhas não coincidem.
              </p>
            )}
            <button type="submit" className={styles.button} disabled={busy}>
              {busy ? "Salvando…" : "Redefinir senha"}
            </button>
          </form>
          {error && (
            <>
              <p className={`${styles.alert} ${styles.formError}`} role="alert">
                {error}
              </p>
              <Link href="/recuperar-senha">Solicitar novo código</Link>
            </>
          )}
          <ResendCode email={values.email} purpose="password-reset" onInvalidEmail={touch("email")} />
        </>
      )}
    </section>
  );
}
