"use client";

import styles from "./OfflineNotice.module.css";
import { useOnline } from "./useReloadOnReturn";

/** Aviso discreto sem conexão: nada é guardado no navegador para enviar depois. */
export function OfflineNotice({ message }: { message: string }) {
  const online = useOnline();
  return (
    <p className={styles.notice} role="status" hidden={online}>
      {online ? "" : message}
    </p>
  );
}
