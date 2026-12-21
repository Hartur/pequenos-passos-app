import { Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';

import { CategoryIcon } from '../../../shared/category-icon/category-icon';
import { LogStatusIcon } from '../../../shared/log-status-icon/log-status-icon';
import { ProgressBar } from '../../../shared/progress-bar/progress-bar';
import { STATE_LABELS, stateOf } from '../../../shared/record-state';
import { TodayItem } from '../today-data';

@Component({
  selector: 'app-habit-card',
  imports: [MatButtonModule, CategoryIcon, LogStatusIcon, ProgressBar],
  templateUrl: './habit-card.html',
  styleUrl: './habit-card.scss',
})
export class HabitCard {
  readonly item = input.required<TodayItem>();
  /** No Premium há mais de um registro por dia, e o card mostra quantos. */
  readonly premium = input(false);
  readonly busy = input(false);
  /** Dia futuro: o card só mostra, sem permitir registrar. */
  readonly locked = input(false);
  readonly toggle = output<void>();
  readonly detail = output<void>();

  protected readonly habit = computed(() => this.item().habit);
  protected readonly log = computed(() => this.item().logs.at(-1));
  protected readonly state = computed(() => stateOf(this.log()?.status));

  protected readonly meta = computed(() => {
    const { category, goal, unit, preferredTime } = this.habit();
    return [category, goal ? `Meta: ${`${goal.toLocaleString('pt-BR')} ${unit ?? ''}`.trim()}` : '', preferredTime?.slice(0, 5)]
      .filter(Boolean)
      .join(' · ');
  });

  /** Quantidade para a barra; `null` quando há um resultado sem quantidade informada. */
  protected readonly amount = computed(() => {
    const log = this.log();
    if (log?.quantity != null) return log.quantity;
    if (log?.status === 'DONE') return this.habit().goal ?? null;
    return log?.status === 'PARTIALLY_DONE' ? null : 0;
  });

  protected readonly progress = computed(() => {
    const { goal, unit } = this.habit();
    const label = STATE_LABELS[this.state()];
    const quantity = this.log()?.quantity;
    if (goal && this.amount() !== null) {
      return `${label} · ${this.amount()!.toLocaleString('pt-BR')} de ${goal.toLocaleString('pt-BR')} ${unit ?? ''}`.trim();
    }
    return quantity != null ? `${label} · ${quantity.toLocaleString('pt-BR')} ${unit ?? ''}`.trim() : label;
  });
}
