import styles from "./ProgressBar.module.css";

export function progressPercent(value: number, max: number): number {
  return max > 0 ? Math.min(100, Math.max(0, Math.round((value / max) * 100))) : 0;
}

/** Barra decorativa de 8 px; a quantidade deve aparecer em texto ao lado. */
export function ProgressBar({ value, max }: { value: number; max: number }) {
  const percent = progressPercent(value, max);
  return (
    <div className={styles.bar} aria-hidden="true">
      <div
        className={`${styles.fill} ${percent >= 100 ? styles.complete : ""}`}
        data-empty={percent === 0}
        style={{ width: `${percent}%` }}
      />
    </div>
  );
}
