"use client";

import * as Dialog from "@radix-ui/react-dialog";
import { useRef, type ReactNode } from "react";
import styles from "./AppDialog.module.css";

/**
 * Diálogo modal das telas (Radix Dialog): prende o foco, fecha com Esc ou clique fora, devolve o foco
 * a quem abriu e torna o resto da página inerte. Sem `Dialog.Trigger`, o Radix não sabe a quem devolver
 * o foco; por isso o elemento focado ao abrir é guardado e recebe o foco ao fechar. Com `locked` (enquanto salva), não fecha por Esc nem
 * por clique fora, como o `disableClose` do Angular.
 */
export function AppDialog({
  open,
  onOpenChange,
  title,
  description,
  locked = false,
  children,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: string;
  /** Texto que explica o diálogo, lido pelos leitores de tela ao abrir. */
  description: ReactNode;
  locked?: boolean;
  children: ReactNode;
}) {
  const returnFocus = useRef<HTMLElement | null>(null);
  return (
    <Dialog.Root
      open={open}
      onOpenChange={(next) => {
        if (!locked || next) onOpenChange(next);
      }}
    >
      <Dialog.Portal>
        <Dialog.Overlay className={styles.overlay} />
        <Dialog.Content
          className={styles.content}
          onOpenAutoFocus={() => {
            returnFocus.current = document.activeElement instanceof HTMLElement ? document.activeElement : null;
          }}
          onCloseAutoFocus={(event) => {
            event.preventDefault();
            if (returnFocus.current?.isConnected) returnFocus.current.focus();
            returnFocus.current = null;
          }}
          onEscapeKeyDown={(event) => locked && event.preventDefault()}
          onInteractOutside={(event) => locked && event.preventDefault()}
        >
          <Dialog.Title className={styles.title}>{title}</Dialog.Title>
          <Dialog.Description className={styles.description}>{description}</Dialog.Description>
          {children}
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}

/** Botão que fecha o diálogo sem confirmar. */
export const DialogClose = Dialog.Close;

export const dialogStyles = styles;
