import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, input, linkedSignal, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';

import { CategoryIcon } from '../../../shared/category-icon/category-icon';
import { Habit } from '../../feature-api.service';
import { WEEKDAYS, activeDays, daysLabel, goalLabel } from '../habit-form';

@Component({
  selector: 'app-habit-list-card',
  imports: [NgTemplateOutlet, RouterLink, MatButtonModule, CategoryIcon],
  templateUrl: './habit-list-card.html',
  styleUrl: './habit-list-card.scss',
  host: { '[class.editing]': 'editing()' },
})
export class HabitListCard {
  readonly habit = input.required<Habit>();
  /** Modo "Remover vários": o card inteiro vira um botão de seleção. */
  readonly bulk = input(false);
  readonly selected = input(false);
  /** Aberto no painel: a edição rápida fica oculta para não haver duas versões. */
  readonly editing = input(false);
  readonly busy = input(false);

  readonly pick = output<void>();
  readonly dayToggle = output<number>();
  readonly goalChange = output<number | undefined>();
  readonly edit = output<void>();
  readonly archive = output<void>();
  readonly remove = output<void>();

  protected readonly weekdays = WEEKDAYS;
  protected readonly days = computed(() => activeDays(this.habit()));
  protected readonly meta = computed(() => [this.habit().category, goalLabel(this.habit())].filter(Boolean).join(' · '));
  protected readonly daysText = computed(() => daysLabel(this.habit()));
  /** Volta ao valor salvo sempre que o hábito é recarregado. */
  protected readonly goal = linkedSignal({ source: this.habit, computation: (habit) => String(habit.goal ?? '') });
  protected readonly invalidGoal = signal(false);

  protected changeGoal(field: HTMLInputElement): void {
    const value = field.value === '' ? undefined : Math.round(Number(field.value) * 1000) / 1000;
    const invalid = field.validity.badInput || (value !== undefined && !(value >= 0.001 && value <= 999_999_999));
    this.invalidGoal.set(invalid);
    if (invalid || this.busy() || value === (this.habit().goal ?? undefined)) {
      field.value = this.goal();
      return;
    }
    this.goal.set(field.value);
    this.goalChange.emit(value);
  }
}
