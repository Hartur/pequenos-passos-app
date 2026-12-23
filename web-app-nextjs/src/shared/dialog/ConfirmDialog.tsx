"use client";

import blocks from "../account-blocks/AccountBlocks.module.css";
import { AppDialog, DialogClose, dialogStyles } from "./AppDialog";

export interface ConfirmDialogData {
  title: string;
  message: string;
  /** Texto do botão que confirma a ação. */
  confirm: string;
  /** `false` quando a ação não destrói nada; o padrão é o botão de perigo. */
  destructive?: boolean;
}

/** Pergunta de confirmação (porte do `ConfirmDialog` do Angular). `data` nulo mantém o diálogo fechado. */
export function ConfirmDialog({
  data,
  onConfirm,
  onClose,
}: {
  data: ConfirmDialogData | null;
  onConfirm: () => void;
  onClose: () => void;
}) {
  return (
    <AppDialog
      open={data !== null}
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={data?.title ?? ""}
      description={data?.message ?? ""}
    >
      <div className={dialogStyles.actions}>
        <DialogClose className={blocks.stroked}>Cancelar</DialogClose>
        <button
          type="button"
          className={data?.destructive === false ? blocks.button : `${blocks.button} ${blocks.danger}`}
          onClick={onConfirm}
        >
          {data?.confirm}
        </button>
      </div>
    </AppDialog>
  );
}
