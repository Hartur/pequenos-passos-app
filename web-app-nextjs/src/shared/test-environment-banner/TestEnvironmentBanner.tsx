"use client";

import { useState } from "react";
import styles from "./TestEnvironmentBanner.module.css";

/**
 * Aviso temporário de ambiente de testes, em forma de notificação flutuante.
 * Pode ser fechado e volta a aparecer sempre que a página é carregada (o fechamento não é salvo).
 *
 * Para remover: apague esta pasta e tire `<TestEnvironmentBanner />` de `src/app/layout.tsx`.
 */
export function TestEnvironmentBanner() {
  const [visible, setVisible] = useState(true);
  if (!visible) return null;
  return (
    <section className={styles.notice} role="status" aria-labelledby="test-environment-title">
      <div className={styles.text}>
        <p id="test-environment-title" className={styles.title}>
          Versão de testes
        </p>
        <p>Esta versão serve apenas para testes. Todos os dados podem ser removidos a qualquer momento, sem aviso.</p>
      </div>
      <button
        type="button"
        className={styles.close}
        aria-label="Fechar aviso de versão de testes"
        onClick={() => setVisible(false)}
      >
        <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
          <path d="M6 6l12 12M18 6L6 18" />
        </svg>
      </button>
    </section>
  );
}
