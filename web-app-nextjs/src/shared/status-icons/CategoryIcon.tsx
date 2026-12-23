import { categoryKind } from "./category";
import styles from "./CategoryIcon.module.css";

/** Quadro decorativo de 44 px; o nome da categoria deve aparecer em texto ao lado. */
export function CategoryIcon({ category }: { category: string | null | undefined }) {
  const kind = categoryKind(category);
  return (
    <span className={styles.icon} data-kind={kind} aria-hidden="true">
      <svg viewBox="0 0 24 24" focusable="false">
        {kind === "reading" && <path d="M3 5h6a3 3 0 0 1 3 3v12a2 2 0 0 0-2-2H3zM21 5h-6a3 3 0 0 0-3 3v12a2 2 0 0 1 2-2h7z" />}
        {kind === "exercise" && <path d="M6 7v10M18 7v10M3 10v4M21 10v4M6 12h12" />}
        {kind === "study" && <path d="M4 20h4L19 9l-4-4L4 16zM14 6l4 4" />}
        {kind === "other" && <path d="M12 3l2.6 5.6 6 .7-4.5 4.1 1.2 6L12 16.4 6.7 19.4l1.2-6L3.4 9.3l6-.7z" />}
      </svg>
    </span>
  );
}
