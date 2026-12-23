import Link from "next/link";
import styles from "./AccessForm.module.css";

export function BackToLogin() {
  return (
    <Link className={styles.backLink} href="/entrar">
      <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
        <path d="M15 5l-7 7 7 7" />
      </svg>
      Voltar para entrar
    </Link>
  );
}
