"use client";

import { useState, type FormEvent } from "react";
import { changePassword } from "@/client/api/account-api";
import { useApi } from "@/client/auth/AppProviders";
import blocks from "@/shared/account-blocks/AccountBlocks.module.css";
import { AppDialog, DialogClose, dialogStyles } from "@/shared/dialog/AppDialog";
import { PasswordToggle } from "@/shared/password-toggle/PasswordToggle";
import { passwordChangeError } from "./account-errors";
import { isValidNewPassword } from "@/features/auth/validation";

/** Alterar senha (porte do `PasswordDialog` do Angular). `onDone` roda depois que a API troca a senha, o que encerra as sessões. */
export function PasswordDialog({ open, onClose, onDone }: { open: boolean; onClose: () => void; onDone: () => void }) {
  const [saving, setSaving] = useState(false);
  return (
    <AppDialog
      open={open}
      onOpenChange={(next) => !next && onClose()}
      title="Alterar senha"
      description="Depois de alterar, você precisará entrar novamente."
      locked={saving}
    >
      <PasswordForm saving={saving} setSaving={setSaving} onDone={onDone} />
    </AppDialog>
  );
}

function PasswordForm({ saving, setSaving, onDone }: { saving: boolean; setSaving: (saving: boolean) => void; onDone: () => void }) {
  const api = useApi();
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [confirmation, setConfirmation] = useState("");
  const [currentVisible, setCurrentVisible] = useState(false);
  // A nova senha e a repetição são mostradas ou ocultadas juntas.
  const [newVisible, setNewVisible] = useState(false);
  const [attempted, setAttempted] = useState(false);
  const [confirmationTouched, setConfirmationTouched] = useState(false);
  const [error, setError] = useState("");

  const currentInvalid = current.length === 0;
  const nextInvalid = !isValidNewPassword(next);
  const confirmationMissing = confirmation.length === 0;
  const mismatch = next !== confirmation;
  const showMismatch = mismatch && (attempted || confirmationTouched) && !confirmationMissing;

  async function submit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (saving) return;
    setAttempted(true);
    if (currentInvalid || nextInvalid || confirmationMissing || mismatch) return;
    setSaving(true);
    setError("");
    try {
      await changePassword(api, current, next);
      setSaving(false);
      onDone();
    } catch (err) {
      setSaving(false);
      setError(passwordChangeError(err));
    }
  }

  const invalid = (id: string, show: boolean) => ({ "aria-invalid": show, "aria-describedby": show ? `${id}-error` : undefined });
  const newDescribedBy = attempted && nextInvalid ? "new-password-error" : "new-password-hint";

  return (
    <form className={dialogStyles.form} onSubmit={submit} noValidate>
      <div className={blocks.field}>
        <label htmlFor="current-password">Senha atual</label>
        <div className={blocks.passwordField}>
          <input
            id="current-password"
            className={blocks.input}
            type={currentVisible ? "text" : "password"}
            autoComplete="current-password"
            maxLength={72}
            value={current}
            onChange={(event) => setCurrent(event.target.value)}
            {...invalid("current-password", attempted && currentInvalid)}
          />
          <PasswordToggle
            className={blocks.passwordToggle}
            controls="current-password"
            visible={currentVisible}
            onToggle={() => setCurrentVisible((visible) => !visible)}
          />
        </div>
        {attempted && currentInvalid && (
          <p id="current-password-error" className={blocks.fieldError}>
            Informe a senha atual.
          </p>
        )}
      </div>
      <div className={blocks.field}>
        <label htmlFor="new-password">Nova senha</label>
        <div className={blocks.passwordField}>
          <input
            id="new-password"
            className={blocks.input}
            type={newVisible ? "text" : "password"}
            autoComplete="new-password"
            maxLength={72}
            value={next}
            onChange={(event) => setNext(event.target.value)}
            aria-invalid={attempted && nextInvalid}
            aria-describedby={newDescribedBy}
          />
          <PasswordToggle
            className={blocks.passwordToggle}
            controls="new-password new-password-confirmation"
            label="senhas"
            visible={newVisible}
            onToggle={() => setNewVisible((visible) => !visible)}
          />
        </div>
        {attempted && nextInvalid ? (
          <p id="new-password-error" className={blocks.fieldError}>
            Use de 12 a 72 caracteres (letras acentuadas e símbolos contam como mais de um).
          </p>
        ) : (
          <p id="new-password-hint" className={blocks.hint}>
            De 12 a 72 caracteres.
          </p>
        )}
      </div>
      <div className={blocks.field}>
        <label htmlFor="new-password-confirmation">Repita a nova senha</label>
        <div className={blocks.passwordField}>
          <input
            id="new-password-confirmation"
            className={blocks.input}
            type={newVisible ? "text" : "password"}
            autoComplete="new-password"
            maxLength={72}
            value={confirmation}
            onChange={(event) => setConfirmation(event.target.value)}
            onBlur={() => setConfirmationTouched(true)}
            {...invalid("new-password-confirmation", attempted && confirmationMissing)}
          />
          <PasswordToggle
            className={blocks.passwordToggle}
            controls="new-password new-password-confirmation"
            label="senhas"
            visible={newVisible}
            onToggle={() => setNewVisible((visible) => !visible)}
          />
        </div>
        {attempted && confirmationMissing && (
          <p id="new-password-confirmation-error" className={blocks.fieldError}>
            Repita a nova senha.
          </p>
        )}
      </div>
      {showMismatch && (
        <p className={blocks.error} role="alert">
          As senhas não são iguais.
        </p>
      )}
      {error && (
        <p className={blocks.error} role="alert">
          {error}
        </p>
      )}
      <div className={dialogStyles.actions}>
        <DialogClose className={blocks.stroked} disabled={saving}>
          Cancelar
        </DialogClose>
        <button type="submit" className={blocks.button} disabled={saving}>
          Alterar senha
        </button>
      </div>
    </form>
  );
}
