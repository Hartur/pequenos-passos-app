import { Component, ElementRef, OnInit, afterNextRender, inject, input, output, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDatepickerModule } from '@angular/material/datepicker';

import { provideDatepicker } from '../../../shared/datepicker';
import { dateKey, parseDateKey } from '../../../shared/record-state';
import { Habit } from '../../feature-api.service';
import {
  CATEGORY_CHOICES, CategoryChoice, HabitWrite, UNIT_SUGGESTIONS, WEEKDAYS,
  activeDays, categoryChoiceOf, resolveCategory, scheduleOf, toHabitWrite, toggledDays,
} from '../habit-form';

/** Painel de criação e edição. Recrie o componente para trocar de hábito. */
@Component({
  selector: 'app-habit-editor',
  imports: [ReactiveFormsModule, MatButtonModule, MatDatepickerModule],
  providers: [provideDatepicker()],
  templateUrl: './habit-editor.html',
  styleUrl: './habit-editor.scss',
})
export class HabitEditor implements OnInit {
  /** `null` cria um hábito. */
  readonly habit = input<Habit | null>(null);
  readonly saving = input(false);
  readonly error = input('');
  readonly save = output<HabitWrite>();
  readonly cancel = output<void>();
  readonly remove = output<void>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly heading = viewChild.required<ElementRef<HTMLElement>>('heading');

  protected readonly categories = CATEGORY_CHOICES;
  protected readonly units = UNIT_SUGGESTIONS;
  protected readonly weekdays = WEEKDAYS;

  protected readonly form = new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(80)] }),
    otherCategory: new FormControl('', { nonNullable: true, validators: Validators.maxLength(40) }),
    goal: new FormControl<number | null>(null, [Validators.min(0.001), Validators.max(999_999_999)]),
    unit: new FormControl('', { nonNullable: true, validators: Validators.maxLength(40) }),
    description: new FormControl('', { nonNullable: true, validators: Validators.maxLength(500) }),
    context: new FormControl('', { nonNullable: true, validators: Validators.maxLength(500) }),
    startDate: new FormControl<Date | null>(null, Validators.required),
  });
  protected readonly name = toSignal(this.form.controls.name.valueChanges, { initialValue: '' });
  protected readonly category = signal<CategoryChoice>('');
  protected readonly days = signal<number[]>(WEEKDAYS.map((day) => day.id));
  protected readonly submitted = signal(false);

  constructor() {
    afterNextRender(() => this.focus());
  }

  ngOnInit(): void {
    const habit = this.habit();
    this.category.set(categoryChoiceOf(habit?.category));
    if (habit) this.days.set(activeDays(habit));
    this.form.setValue({
      name: habit?.name ?? '',
      otherCategory: this.category() === 'Outro' && habit?.category !== 'Outro' ? (habit?.category ?? '') : '',
      goal: habit?.goal ?? null,
      unit: habit?.unit ?? '',
      description: habit?.description ?? '',
      context: habit?.context ?? '',
      startDate: parseDateKey(habit?.startDate ?? dateKey(new Date())),
    });
  }

  /** Em uma coluna o painel pode estar fora da janela. */
  focus(): void {
    const heading = this.heading().nativeElement;
    const { top, bottom } = heading.getBoundingClientRect();
    // 64 px: cabeçalho fixo do celular. Só rola se o título não estiver à vista.
    if (top < 64 || bottom > window.innerHeight || top === bottom) {
      this.host.nativeElement.scrollIntoView?.({ block: 'start' });
    }
    heading.focus({ preventScroll: true });
  }

  protected pickCategory(choice: CategoryChoice): void {
    this.category.update((current) => (current === choice ? '' : choice));
  }

  protected toggleDay(day: number): void {
    this.days.update((days) => toggledDays(days, day));
  }

  protected everyDay(): void {
    this.days.set(WEEKDAYS.map((day) => day.id));
  }

  /** Texto que o navegador não entende chega ao formulário como vazio e apagaria a meta. */
  protected readonly badGoal = signal(false);

  protected submit(): void {
    this.submitted.set(true);
    if (this.saving() || this.form.invalid || this.badGoal() || !this.days().length) return;
    const value = this.form.getRawValue();
    const habit = this.habit();
    this.save.emit({
      // Horário e outros campos sem controle no painel seguem como estão.
      ...(habit ? toHabitWrite(habit) : {}),
      name: value.name.trim(),
      category: resolveCategory(this.category(), value.otherCategory, habit?.category),
      goal: value.goal === null ? undefined : Math.round(value.goal * 1000) / 1000,
      unit: value.unit.trim(),
      description: value.description.trim(),
      context: value.context.trim(),
      startDate: dateKey(value.startDate!),
      ...scheduleOf(this.days()),
    });
  }
}
