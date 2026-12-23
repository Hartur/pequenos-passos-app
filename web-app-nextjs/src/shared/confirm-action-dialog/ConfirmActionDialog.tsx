"use client";

import * as AlertDialog from "@radix-ui/react-alert-dialog";
import buttons from "../button-styles/buttons.module.css";
import dialog from "../dialog-styles/dialog.module.css";

export interface ConfirmActionDialogProps {
  open: boolean;
  title: string;
  message: string;
  /** Texto do botão que confirma a ação. */
  confirm: string;
  /** `false` quando a ação não destrói nada; o padrão é o botão de perigo. */
  destructive?: boolean;
  onConfirm: () => void;
  onCancel: () => void;
}

/**
 * Pergunta antes de uma ação (porte do `ConfirmDialog` do Angular). O diálogo de alerta do Radix prende
 * o foco, fecha com Esc, não fecha com clique fora e devolve o foco a quem o abriu.
 */
export function ConfirmActionDialog({ open, title, message, confirm, destructive = true, onConfirm, onCancel }: ConfirmActionDialogProps) {
  return (
    <AlertDialog.Root open={open} onOpenChange={(next) => !next && onCancel()}>
      <AlertDialog.Portal>
        <AlertDialog.Overlay className={dialog.overlay} />
        <AlertDialog.Content className={dialog.content}>
          <div style={{ padding: "20px 24px 12px" }}>
            <AlertDialog.Title className={dialog.title}>{title}</AlertDialog.Title>
          </div>
          <div className={dialog.body}>
            <AlertDialog.Description>{message}</AlertDialog.Description>
          </div>
          <div className={dialog.actions}>
            <AlertDialog.Cancel className={buttons.outlined}>Cancelar</AlertDialog.Cancel>
            <AlertDialog.Action className={destructive ? buttons.danger : buttons.filled} onClick={onConfirm}>
              {confirm}
            </AlertDialog.Action>
          </div>
        </AlertDialog.Content>
      </AlertDialog.Portal>
    </AlertDialog.Root>
  );
}
