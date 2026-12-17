import { Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Observable } from 'rxjs';

import type { Habit, HabitLog } from '../../features/feature-api.service';
import { LogStatusIcon } from '../log-status-icon/log-status-icon';
import { ProgressBar } from '../progress-bar/progress-bar';
import { statusForQuantity, stateOf } from '../record-state';

export interface LogValues {
  status: HabitLog['status'];
  quantity?: number;
  durationMinutes?: number;
  observation?: string;
}

export interface LogDialogData {
  habit: Habit;
  /** Registro que está sendo corrigido ou complementado, se houver. */
  log?: HabitLog;
  /** Dia do registro, por extenso. */
  when: string;
  save: (values: LogValues) => Observable<unknown>;
  errorMessage: (error: unknown) => string;
}

interface Choice {
  status: HabitLog['status'];
  label: string;
  /** Parte da meta que a opção preenche. */
  fraction: 0 | 0.5 | 1;
}

/** Complementação opcional de um registro ("Detalhar"). */
@Component({
  selector: 'app-log-dialog',
  imports: [ReactiveFormsModule, MatButtonModule, MatDialogModule, MatFormFieldModule, MatInputModule, LogStatusIcon, ProgressBar],
  templateUrl: './log-dialog.html',
  styleUrl: './log-dialog.scss',
})
export class LogDialog {
  protected readonly data = inject<LogDialogData>(MAT_DIALOG_DATA);
  private readonly dialog = inject<MatDialogRef<LogDialog>>(MatDialogRef);
  protected readonly goal = this.data.habit.goal;

  protected readonly form = new FormGroup({
    quantity: new FormControl<number | null>(this.data.log?.quantity ?? null, [Validators.min(0), Validators.max(999_999_999)]),
    observation: new FormControl(this.data.log?.observation ?? '', { nonNullable: true, validators: Validators.maxLength(1000) }),
  });

  /** Com meta, a quantidade define o resultado; um registro existente só muda se ela mudar. */
  protected readonly status = signal<HabitLog['status'] | undefined>(this.data.log?.status);
  protected readonly quantity = toSignal(this.form.controls.quantity.valueChanges, { initialValue: this.form.controls.quantity.value });
  protected readonly saving = signal(false);
  protected readonly error = signal('');
  protected readonly stateOf = stateOf;

  /** Com meta, cada opção preenche a quantidade correspondente; sem meta, define o resultado. */
  protected readonly choices: readonly Choice[] = [
    { status: 'NOT_DONE', label: 'Não fiz', fraction: 0 },
    { status: 'PARTIALLY_DONE', label: 'Parcial', fraction: 0.5 },
    { status: 'DONE', label: 'Completa', fraction: 1 },
  ];

  constructor() {
    this.form.controls.quantity.valueChanges.pipe(takeUntilDestroyed()).subscribe((quantity) => {
      if (this.goal) this.status.set(quantity === null ? undefined : statusForQuantity(quantity, this.goal));
    });
  }

  protected step(delta: number): void {
    const next = Math.max(0, (this.form.controls.quantity.value ?? 0) + delta);
    this.form.controls.quantity.setValue(Math.round(next * 1000) / 1000);
  }

  protected choose(choice: Choice): void {
    if (this.goal) this.fill(this.goal, choice.fraction);
    else this.status.set(choice.status);
  }

  private fill(goal: number, fraction: 0 | 0.5 | 1): void {
    let quantity = goal * fraction;
    // Metas inteiras ficam com metade inteira (5 de 9), sem transformar a metade de 1 na meta toda.
    if (fraction === 0.5 && Number.isInteger(goal) && goal > 1) quantity = Math.ceil(quantity);
    this.form.controls.quantity.setValue(Math.round(quantity * 1000) / 1000);
  }

  protected describe(): string {
    const status = this.status();
    if (!status) return 'Informe quanto você fez ou escolha um atalho.';
    if (status === 'DONE') return 'Concluído';
    if (status === 'NOT_DONE') return 'Não realizado';
    const quantity = this.quantity();
    return quantity == null ? 'Parcial' : `Parcial: ${Math.floor((quantity / this.goal!) * 100)}% da meta`;
  }

  protected save(): void {
    const status = this.status();
    if (!status || this.form.invalid || this.saving()) return;
    const { quantity, observation } = this.form.getRawValue();
    this.saving.set(true);
    this.dialog.disableClose = true;
    this.error.set('');
    this.data
      .save({
        status,
        quantity: quantity === null ? undefined : Math.round(quantity * 1000) / 1000,
        // A quantidade, na unidade do hábito, já registra o tempo; a duração antiga é mantida.
        durationMinutes: this.data.log?.durationMinutes,
        observation: observation.trim() || undefined,
      })
      .subscribe({
        next: () => this.dialog.close(),
        error: (error: unknown) => {
          this.saving.set(false);
          this.dialog.disableClose = false;
          this.error.set(this.data.errorMessage(error));
        },
      });
  }
}
