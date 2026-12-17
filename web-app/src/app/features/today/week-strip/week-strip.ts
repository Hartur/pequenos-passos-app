import { Component, computed, input, output } from '@angular/core';

import { LogStatusIcon } from '../../../shared/log-status-icon/log-status-icon';
import { parseDateKey, RecordState, STATE_LABELS } from '../../../shared/record-state';

@Component({
  selector: 'app-week-strip',
  imports: [LogStatusIcon],
  templateUrl: './week-strip.html',
  styleUrl: './week-strip.scss',
})
export class WeekStrip {
  /** Sete datas aaaa-mm-dd, de segunda a domingo. */
  readonly days = input.required<readonly string[]>();
  readonly states = input<readonly RecordState[]>([]);
  readonly selected = input.required<string>();
  readonly today = input.required<string>();
  readonly pick = output<string>();

  protected readonly legend = (['done', 'partial', 'not-done', 'none'] as const).map((state) => ({ state, label: STATE_LABELS[state] }));

  protected readonly items = computed(() =>
    this.days().map((key, index) => {
      const date = parseDateKey(key);
      const future = key > this.today();
      const state = this.states()[index] ?? 'none';
      const fullDate = date.toLocaleDateString('pt-BR', { weekday: 'long', day: 'numeric', month: 'long' });
      return {
        key,
        future,
        state,
        short: ['Seg', 'Ter', 'Qua', 'Qui', 'Sex', 'Sáb', 'Dom'][index],
        number: date.getDate(),
        label: `${fullDate}, ${future ? 'dia futuro' : STATE_LABELS[state].toLowerCase()}`,
      };
    }),
  );
}
