import styles from "./NavIcon.module.css";

export type NavIconName = "today" | "habits" | "records" | "more";

/** Ícones de navegação do desenho: traço de 1,8 em grade de 24. */
export function NavIcon({ name }: { name: NavIconName }) {
  return (
    <svg className={styles.icon} viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      {name === "today" && (
        <>
          <circle cx="12" cy="12" r="4" />
          <path d="M12 2.5v2M12 19.5v2M4.6 4.6L6 6M18 18l1.4 1.4M2.5 12h2M19.5 12h2M4.6 19.4L6 18M18 6l1.4-1.4" />
        </>
      )}
      {name === "habits" && <path d="M9 6h11M9 12h11M9 18h11M4 6h.5M4 12h.5M4 18h.5" />}
      {name === "records" && <path d="M5 20v-6M12 20V5M19 20v-10" />}
      {name === "more" && <path className={styles.dots} d="M5 12h.01M12 12h.01M19 12h.01" />}
    </svg>
  );
}
