import { STATE_LABELS } from "@/shared/records/record-state";
import { LogStatusIcon } from "@/shared/status-icons/LogStatusIcon";
import type { RecentDay } from "./records-data";
import styles from "./RecordsRecent.module.css";

/** "Últimos dias": cada dia com o estado em texto; sem etiqueta quando nada estava programado. */
export function RecordsRecent({ days }: { days: readonly RecentDay[] }) {
  return (
    <section className={styles.recent} aria-labelledby="recent-title">
      <h2 id="recent-title">Últimos dias</h2>
      <ul>
        {days.map((day) => (
          <li key={day.date}>
            <div className={styles.text}>
              <p className={styles.label}>{day.label}</p>
              <p className={styles.detail}>{day.detail}</p>
            </div>
            {day.state && (
              <span className={styles.tag} data-state={day.state} data-testid="recent-tag">
                <LogStatusIcon state={day.state} />
                {STATE_LABELS[day.state]}
              </span>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}
