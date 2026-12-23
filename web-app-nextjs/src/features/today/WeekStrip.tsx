import { LogStatusIcon } from "@/shared/status-icons/LogStatusIcon";
import { parseDateKey, STATE_LABELS, type RecordState } from "@/shared/records/record-state";
import styles from "./WeekStrip.module.css";

const SHORT_DAYS = ["Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom"];
const LEGEND: RecordState[] = ["done", "partial", "not-done", "none"];

export interface WeekStripProps {
  /** Sete datas aaaa-mm-dd, de segunda a domingo. */
  days: readonly string[];
  states: readonly RecordState[];
  selected: string;
  today: string;
  onPick: (day: string) => void;
}

/** Faixa da semana: cada dia diz o estado em texto (rótulo), ícone e cor; dias futuros só se veem. */
export function WeekStrip({ days, states, selected, today, onPick }: WeekStripProps) {
  return (
    <div className={styles.strip}>
      <div className={styles.days} role="group" aria-label="Dia da semana">
        {days.map((key, index) => {
          const date = parseDateKey(key);
          const future = key > today;
          const state = states[index] ?? "none";
          const fullDate = date.toLocaleDateString("pt-BR", { weekday: "long", day: "numeric", month: "long" });
          return (
            <button
              key={key}
              type="button"
              className={`${styles.day} ${key === selected ? styles.selected : ""}`}
              aria-label={`${fullDate}, ${future ? "dia futuro" : STATE_LABELS[state].toLowerCase()}`}
              aria-pressed={key === selected}
              data-state={future ? "future" : state}
              onClick={() => onPick(key)}
            >
              <span className={styles.short}>{SHORT_DAYS[index]}</span>
              <span className={styles.number}>{date.getDate()}</span>
              <span className={styles.mark}>{!future && <LogStatusIcon state={state} />}</span>
            </button>
          );
        })}
      </div>
      <ul className={styles.legend}>
        {LEGEND.map((state) => (
          <li key={state} data-state={state}>
            <LogStatusIcon state={state} />
            {STATE_LABELS[state]}
          </li>
        ))}
      </ul>
    </div>
  );
}
