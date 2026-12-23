"use client";

import { useState, type FormEvent } from "react";
import { deleteAccount } from "@/client/api/account-api";
import { useApi } from "@/client/auth/AppProviders";
import blocks from "@/shared/account-blocks/AccountBlocks.module.css";
import { AppDialog, DialogClose, dialogStyles } from "@/shared/dialog/AppDialog";
import { PasswordToggle } from "@/shared/password-toggle/PasswordToggle";
import { accountDeletionError } from "./account-errors";

/** Excluir conta com a senha (porte do `DeleteAccountDialog` do Angular). `onDone` roda depois que a API exclui a conta. */
export function DeleteAccountDialog({ open, onClose, onDone }: { open: boolean; onClose: () => void; onDone: () => void }) {
  const [deleting, setDeleting] = useState(false);
  return (
    <AppDialog
      open={open}
      onOpenChange={(next) => !next && onClose()}
      title="Excluir conta"
      description="Seus dados pessoais, hábitos e registros serão removidos. Não é possível desfazer."
      locked={deleting}
    >
      <DeleteAccountForm deleting={deleting} setDeleting={setDeleting} onDone={onDone} />
    </AppDialog>
  );
}

function DeleteAccountForm({
  deleting,
  setDeleting,
  onDone,
}: {
  deleting: boolean;
  setDeleting: (deleting: boolean) => void;
  onDone: () => void;
}) {
  const api = useApi();
  const [password, setPassword] = useState("");
  const [visible, setVisible] = useState(false);
  const [attempted, setAttempted] = useState(false);
  const [error, setError] = useState("");
  const showRequired = attempted && password.length === 0;

  async function submit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (deleting) return;
    setAttempted(true);
    if (password.length === 0) return;
    setDeleting(true);
    setError("");
    try {
      await deleteAccount(api, password);
      setDeleting(false);
      onDone();
    } catch (err) {
      setDeleting(false);
      setError(accountDeletionError(err));
    }
  }

  return (
    <form className={dialogStyles.form} onSubmit={submit} noValidate>
      <div className={blocks.field}>
        <label htmlFor="delete-account-password">Confirme sua senha</label>
        <div className={blocks.passwordField}>
          <input
            id="delete-account-password"
            className={blocks.input}
            type={visible ? "text" : "password"}
            autoComplete="current-password"
            maxLength={72}
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            aria-invalid={showRequired}
            aria-describedby={showRequired ? "delete-account-password-error" : undefined}
          />
          <PasswordToggle
            className={blocks.passwordToggle}
            controls="delete-account-password"
            visible={visible}
            onToggle={() => setVisible((value) => !value)}
          />
        </div>
        {showRequired && (
          <p id="delete-account-password-error" className={blocks.fieldError}>
            Informe sua senha.
          </p>
        )}
      </div>
      {error && (
        <p className={blocks.error} role="alert">
          {error}
        </p>
      )}
      <div className={dialogStyles.actions}>
        <DialogClose className={blocks.stroked} disabled={deleting}>
          Cancelar
        </DialogClose>
        <button type="submit" className={`${blocks.button} ${blocks.danger}`} disabled={deleting}>
          Excluir conta
        </button>
      </div>
    </form>
  );
}
