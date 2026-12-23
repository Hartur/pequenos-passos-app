import { categoryKind } from "./category-kind";
import styles from "./CategoryIcon.module.css";

const PATHS = {
  reading: "M3 5h6a3 3 0 0 1 3 3v12a2 2 0 0 0-2-2H3zM21 5h-6a3 3 0 0 0-3 3v12a2 2 0 0 1 2-2h7z",
  exercise: "M6 7v10M18 7v10M3 10v4M21 10v4M6 12h12",
  study: "M4 20h4L19 9l-4-4L4 16zM14 6l4 4",
  other: "M12 3l2.6 5.6 6 .7-4.5 4.1 1.2 6L12 16.4 6.7 19.4l1.2-6L3.4 9.3l6-.7z",
} as const;

/** Quadro decorativo de 44 px (porte do `CategoryIcon` do Angular); o nome da categoria deve aparecer em texto ao lado. */
export function CategoryIcon({ category }: { category: string | null | undefined }) {
  const kind = categoryKind(category);
  return (
    <span className={[styles.icon, styles[kind]].filter(Boolean).join(" ")} aria-hidden="true">
      <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
        <path d={PATHS[kind]} />
      </svg>
    </span>
  );
}
