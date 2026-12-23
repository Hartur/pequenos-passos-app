import { CategoryIcon } from "@/shared/category-icon/CategoryIcon";
import { LogStatusIcon } from "@/shared/status-icons/LogStatusIcon";
import { ProgressBar } from "@/shared/status-icons/ProgressBar";
import { stateOf } from "@/shared/records/record-state";
import blocks from "@/shared/account-blocks/AccountBlocks.module.css";
import { habitMeta, logAmount, progressText } from "./habit-card-text";
import styles from "./HabitCard.module.css";
import type { TodayItem } from "./today-data";

export interface HabitCardProps {
  item: TodayItem;
  /** No Premium há mais de um registro por dia, e o card mostra quantos. */
  premium: boolean;
  busy: boolean;
  /** Dia futuro: o card só mostra, sem permitir registrar. */
  locked: boolean;
  onToggle: () => void;
  onDetail: () => void;
}

/** Card de um hábito do dia: registro em um clique e "Detalhar" para complementar. */
export function HabitCard({ item, premium, busy, locked, onToggle, onDetail }: HabitCardProps) {
  const { habit, logs } = item;
  const log = logs.at(-1);
  const state = stateOf(log?.status);
  const meta = habitMeta(habit);
  const detailDisabled = busy || locked;
  return (
    <article className={styles.card} data-state={state}>
      <div className={styles.identity}>
        <CategoryIcon category={habit.category} />
        <div className={styles.text}>
          <h3 title={habit.name}>{habit.name}</h3>
          {meta && <p>{meta}</p>}
        </div>
      </div>
      <div className={styles.progress}>
        {habit.goal ? <ProgressBar value={logAmount(habit, log) ?? 0} max={habit.goal} /> : null}
        <p className={styles.status} data-testid="habit-status">
          <LogStatusIcon state={state} />
          <span>{progressText(habit, log)}</span>
        </p>
        {premium && logs.length > 0 && (
          <p className={styles.count}>{logs.length === 1 ? "1 registro neste dia" : `${logs.length} registros neste dia`}</p>
        )}
      </div>
      <div className={styles.actions}>
        <button
          type="button"
          className={blocks.stroked}
          aria-disabled={detailDisabled}
          aria-label={`Detalhar ${habit.name}`}
          onClick={() => {
            if (!detailDisabled) onDetail();
          }}
        >
          Detalhar
        </button>
        <button
          type="button"
          className={styles.check}
          disabled={locked}
          aria-disabled={busy || undefined}
          aria-label={`${state === "done" ? "Desmarcar" : "Concluir"} ${habit.name}`}
          onClick={onToggle}
        >
          {state !== "none" && <LogStatusIcon state={state} size={22} />}
        </button>
      </div>
    </article>
  );
}
