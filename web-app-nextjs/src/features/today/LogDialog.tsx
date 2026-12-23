"use client";

import * as Dialog from "@radix-ui/react-dialog";
import { useState, type FormEvent } from "react";
import type { Habit, HabitLog, LogStatus } from "@/client/api/habit-models";
import buttons from "@/shared/button-styles/buttons.module.css";
import dialog from "@/shared/dialog-styles/dialog.module.css";
import { formatNumber, stateOf, statusForQuantity } from "@/shared/records/record-state";
import { LogStatusIcon } from "@/shared/status-icons/LogStatusIcon";
import { ProgressBar } from "@/shared/status-icons/ProgressBar";
import styles from "./LogDialog.module.css";

export interface LogValues {
  status: LogStatus;
  quantity?: number;
  durationMinutes?: number;
  observation?: string;
}

export interface LogDialogProps {
  habit: Habit;
  /** Registro que está sendo corrigido ou complementado, se houver. */
  log?: HabitLog;
  /** Dia do registro, por extenso. */
  when: string;
  save: (values: LogValues) => Promise<unknown>;
  errorMessage: (error: unknown) => string;
  onClose: () => void;
}

interface Choice {
  status: LogStatus;
  label: string;
  /** Parte da meta que a opção preenche. */
  fraction: 0 | 0.5 | 1;
}

/** Com meta, cada opção preenche a quantidade correspondente; sem meta, define o resultado. */
const CHOICES: readonly Choice[] = [
  { status: "NOT_DONE", label: "Não fiz", fraction: 0 },
  { status: "PARTIALLY_DONE", label: "Parcial", fraction: 0.5 },
  { status: "DONE", label: "Completa", fraction: 1 },
];

const MAX_QUANTITY = 999_999_999;
const round = (value: number) => Math.round(value * 1000) / 1000;

/** Texto do campo de quantidade convertido em número; `null` vazio, `NaN` inválido. */
function parseQuantity(text: string): number | null {
  if (text.trim() === "") return null;
  const value = Number(text);
  return Number.isFinite(value) ? value : Number.NaN;
}

/**
 * Complementação opcional de um registro ("Detalhar"). Monte o componente a cada abertura: ele parte
 * do registro recebido. O diálogo do Radix prende o foco e o devolve ao botão que o abriu.
 */
export function LogDialog({ habit, log, when, save, errorMessage, onClose }: LogDialogProps) {
  const goal = habit.goal;
  const [quantityText, setQuantityText] = useState(log?.quantity != null ? String(log.quantity) : "");
  const [observation, setObservation] = useState(log?.observation ?? "");
  // Com meta, a quantidade define o resultado; um registro existente só muda se ela mudar.
  const [status, setStatus] = useState<LogStatus | undefined>(log?.status);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");

  const quantity = parseQuantity(quantityText);
  const invalidQuantity = quantity !== null && (Number.isNaN(quantity) || quantity < 0 || quantity > MAX_QUANTITY);

  function changeQuantity(text: string): void {
    setQuantityText(text);
    if (!goal) return;
    const value = parseQuantity(text);
    setStatus(value === null || Number.isNaN(value) ? undefined : statusForQuantity(value, goal));
  }

  function step(delta: number): void {
    const current = quantity !== null && !Number.isNaN(quantity) ? quantity : 0;
    changeQuantity(String(round(Math.max(0, current + delta))));
  }

  function choose(choice: Choice): void {
    if (!goal) {
      setStatus(choice.status);
      return;
    }
    let value = goal * choice.fraction;
    // Metas inteiras ficam com metade inteira (5 de 9), sem transformar a metade de 1 na meta toda.
    if (choice.fraction === 0.5 && Number.isInteger(goal) && goal > 1) value = Math.ceil(value);
    changeQuantity(String(round(value)));
  }

  function describe(): string {
    if (!status) return "Informe quanto você fez ou escolha um atalho.";
    if (status === "DONE") return "Concluído";
    if (status === "NOT_DONE") return "Não realizado";
    return quantity == null || Number.isNaN(quantity) || !goal ? "Parcial" : `Parcial: ${Math.floor((quantity / goal) * 100)}% da meta`;
  }

  async function submit(event: FormEvent): Promise<void> {
    event.preventDefault();
    if (!status || invalidQuantity || saving) return;
    setSaving(true);
    setError("");
    try {
      await save({
        status,
        quantity: quantity === null ? undefined : round(quantity),
        // A quantidade, na unidade do hábito, já registra o tempo; a duração antiga é mantida.
        durationMinutes: log?.durationMinutes,
        observation: observation.trim() || undefined,
      });
      onClose();
    } catch (failure) {
      setSaving(false);
      setError(errorMessage(failure));
    }
  }

  const amountState = stateOf(status);
  return (
    <Dialog.Root
      open
      onOpenChange={(open) => {
        if (!open && !saving) onClose();
      }}
    >
      <Dialog.Portal>
        <Dialog.Overlay className={dialog.overlay} />
        <Dialog.Content className={dialog.content} aria-describedby={undefined}>
          <form className={styles.form} onSubmit={submit} noValidate>
            <header className={styles.header}>
              <div>
                <Dialog.Title className={`${dialog.title} ${styles.title}`}>{habit.name}</Dialog.Title>
                <p className={styles.when}>
                  {when}
                  {goal ? ` · Meta: ${formatNumber(goal)} ${habit.unit ?? ""}`.trimEnd() : ""}
                </p>
              </div>
              <Dialog.Close className={styles.close} aria-label="Fechar" disabled={saving}>
                <svg viewBox="0 0 24 24" aria-hidden="true">
                  <path d="M6 6l12 12M18 6L6 18" />
                </svg>
              </Dialog.Close>
            </header>

            <div className={dialog.body}>
              <div className={styles.field}>
                <label htmlFor="log-quantity">Quanto você fez?</label>
                <div className={styles.stepper}>
                  <button type="button" className={styles.step} aria-label="Diminuir" onClick={() => step(-1)}>
                    −
                  </button>
                  <div className={styles.value}>
                    <input
                      id="log-quantity"
                      type="number"
                      min={0}
                      inputMode="decimal"
                      value={quantityText}
                      aria-invalid={invalidQuantity || undefined}
                      onChange={(event) => changeQuantity(event.target.value)}
                    />
                    {habit.unit && <span>{habit.unit}</span>}
                  </div>
                  <button type="button" className={styles.step} aria-label="Aumentar" onClick={() => step(1)}>
                    +
                  </button>
                </div>
                {invalidQuantity && <p className={styles.error}>Informe um número de 0 a 999.999.999.</p>}
              </div>

              {goal ? (
                <>
                  <ProgressBar value={quantity !== null && !Number.isNaN(quantity) ? quantity : 0} max={goal} />
                  <p className={styles.status} aria-live="polite" data-state={amountState} data-testid="log-status">
                    <LogStatusIcon state={amountState} />
                    {describe()}
                  </p>
                </>
              ) : null}

              <div className={styles.row} role="group" aria-label="Resultado">
                {CHOICES.map((choice) => (
                  <button
                    key={choice.status}
                    type="button"
                    className={styles.choice}
                    data-state={stateOf(choice.status)}
                    aria-pressed={status === choice.status}
                    onClick={() => choose(choice)}
                  >
                    <LogStatusIcon state={stateOf(choice.status)} />
                    {choice.label}
                  </button>
                ))}
              </div>

              <div className={styles.field}>
                <label htmlFor="log-observation">Observação (opcional)</label>
                <textarea
                  id="log-observation"
                  rows={2}
                  maxLength={1000}
                  value={observation}
                  onChange={(event) => setObservation(event.target.value)}
                />
              </div>
              {error && (
                <p className={styles.error} role="alert">
                  {error}
                </p>
              )}
            </div>

            <div className={dialog.actions}>
              <Dialog.Close className={buttons.outlined} disabled={saving}>
                Cancelar
              </Dialog.Close>
              <button type="submit" className={buttons.filled} disabled={!status || invalidQuantity || saving}>
                {saving ? "Salvando…" : "Salvar registro"}
              </button>
            </div>
          </form>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
