import { Component, DOCUMENT, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { RouterLink } from '@angular/router';
import { EMPTY, Observable, Subject, catchError, filter, finalize, fromEvent, merge, switchMap, tap } from 'rxjs';

import { AccountSummary } from '../../../core/account/account-summary';
import { LogDialog, LogDialogData, LogValues } from '../../../shared/log-dialog/log-dialog';
import { apiCode, logErrorMessage } from '../../../shared/log-error';
import { LogStatusIcon } from '../../../shared/log-status-icon/log-status-icon';
import { dateKey, parseDateKey, stateOf, weekOf } from '../../../shared/record-state';
import { FeatureApi, Habit, HabitLog } from '../../feature-api.service';
import { HabitCard } from '../habit-card/habit-card';
import { TodayData, TodayItem, TodaySnapshot } from '../today-data';
import { WeekStrip } from '../week-strip/week-strip';

const capitalize = (text: string) => text.charAt(0).toUpperCase() + text.slice(1);
const addDays = (key: string, amount: number) => {
  const date = parseDateKey(key);
  date.setDate(date.getDate() + amount);
  return dateKey(date);
};
/** O ano só aparece quando não é o atual. */
const longDate = (key: string) => {
  const date = parseDateKey(key);
  const year = date.getFullYear() === new Date().getFullYear() ? undefined : 'numeric';
  return capitalize(date.toLocaleDateString('pt-BR', { weekday: 'long', day: 'numeric', month: 'long', year }));
};

@Component({
  selector: 'app-today-page',
  imports: [RouterLink, MatButtonModule, MatProgressSpinnerModule, HabitCard, LogStatusIcon, WeekStrip],
  templateUrl: './today-page.html',
  styleUrl: './today-page.scss',
})
export class TodayPage implements OnInit {
  private readonly api = inject(FeatureApi);
  private readonly source = inject(TodayData);
  private readonly dialog = inject(MatDialog);
  protected readonly account = inject(AccountSummary);

  protected readonly today = signal(dateKey(new Date()));
  protected readonly selected = signal(this.today());
  private readonly snapshot = signal<TodaySnapshot | null>(null);
  protected readonly loadError = signal('');
  protected readonly actionError = signal('');
  private readonly busy = signal<ReadonlySet<string>>(new Set());
  /** Ids de registros novos ainda não confirmados: repetir a ação não cria outro registro. */
  private readonly draftIds = new Map<string, string>();
  private readonly reloads = new Subject<void>();
  private dialogRef?: MatDialogRef<LogDialog>;

  /** Só o que corresponde ao dia em foco, para nunca registrar na data errada. */
  protected readonly view = computed(() => {
    const snapshot = this.snapshot();
    return snapshot?.date === this.selected() ? snapshot : null;
  });
  protected readonly week = computed(() => weekOf(this.selected()));
  /** Vazio enquanto os dados carregados forem de outra semana. */
  protected readonly weekStates = computed(() => {
    const snapshot = this.snapshot();
    return snapshot && this.week().includes(snapshot.date) ? this.source.weekStates(snapshot, this.week()) : [];
  });
  protected readonly currentWeek = computed(() => this.week().includes(this.today()));
  protected readonly weekLabel = computed(() => {
    const week = this.week();
    return new Intl.DateTimeFormat('pt-BR', { day: 'numeric', month: 'long', year: 'numeric' })
      .formatRange(parseDateKey(week[0]), parseDateKey(week[6]));
  });
  protected readonly hasActiveHabits = computed(() => !!this.view()?.habits.some((habit) => !habit.archivedAt));

  protected readonly dateLabel = computed(() => longDate(this.today()));
  protected readonly selectedLabel = computed(() => longDate(this.selected()).toLowerCase());
  protected readonly greeting = computed(() => {
    this.snapshot(); // a saudação acompanha o horário da última carga
    const hour = new Date().getHours();
    const greeting = hour < 12 ? 'Bom dia' : hour < 18 ? 'Boa tarde' : 'Boa noite';
    const firstName = this.account.name()?.split(/\s+/)[0];
    return firstName ? `${greeting}, ${firstName}` : greeting;
  });

  protected readonly summary = computed(() => {
    const states = (this.view()?.items ?? []).map((item) => stateOf(item.logs.at(-1)?.status));
    const count = (wanted: string) => states.filter((state) => state === wanted).length;
    const done = count('done');
    const partial = count('partial');
    const notDone = count('not-done');
    const none = count('none');
    return {
      states,
      title: `${done} de ${states.length} ${states.length === 1 ? 'concluído' : 'concluídos'}`,
      details: [
        partial ? `${partial} ${partial === 1 ? 'parcial' : 'parciais'}` : '',
        notDone ? `${notDone} ${notDone === 1 ? 'não realizado' : 'não realizados'}` : '',
        none ? `${none} sem registro` : '',
      ].filter(Boolean).join(' · '),
    };
  });

  constructor() {
    this.reloads
      .pipe(
        // Trocar de dia cancela a carga anterior.
        switchMap(() => this.source.load(this.selected()).pipe(
          catchError(() => {
            this.loadError.set('Não foi possível carregar os dados. Confira sua conexão.');
            return EMPTY;
          }),
        )),
        takeUntilDestroyed(),
      )
      .subscribe((snapshot) => {
        this.loadError.set('');
        this.snapshot.set(snapshot);
      });

    const document = inject(DOCUMENT);
    const tabShown = fromEvent(document, 'visibilitychange').pipe(filter(() => document.visibilityState === 'visible'));
    const reconnected = document.defaultView ? fromEvent(document.defaultView, 'online') : EMPTY;
    merge(tabShown, reconnected).pipe(takeUntilDestroyed()).subscribe(() => this.reload());

    inject(DestroyRef).onDestroy(() => this.dialogRef?.close());
  }

  ngOnInit(): void {
    this.reload();
  }

  protected reload(): void {
    const now = dateKey(new Date());
    // Depois da meia-noite, quem estava em "hoje" continua em hoje.
    if (now !== this.today()) {
      if (this.selected() === this.today()) this.selected.set(now);
      this.today.set(now);
    }
    this.loadError.set('');
    this.reloads.next();
  }

  protected selectDay(day: string): void {
    this.actionError.set('');
    this.selected.set(day);
    this.reload();
  }

  /** Mantém o dia da semana, sem passar de hoje. */
  protected changeWeek(direction: -1 | 1): void {
    if (direction === 1 && this.currentWeek()) return;
    const day = addDays(this.selected(), direction * 7);
    this.selectDay(day > this.today() ? this.today() : day);
  }

  protected isBusy(habit: Habit): boolean {
    return this.busy().has(this.key(habit, this.selected()));
  }

  /** Conclui o hábito ou, se já concluído, exclui o registro. */
  protected toggle({ habit, logs }: TodayItem): void {
    const date = this.selected();
    if (this.isBusy(habit)) return;
    this.actionError.set('');
    const last = logs.at(-1);
    if (last?.status === 'DONE') {
      this.remove(habit, last);
      return;
    }
    // A API substitui o registro inteiro: os detalhes já informados são reenviados.
    this.write(habit, date, last, {
      status: 'DONE',
      quantity: habit.goal ? Math.max(last?.quantity ?? 0, habit.goal) : last?.quantity,
      durationMinutes: last?.durationMinutes,
      observation: last?.observation,
    }).subscribe({ error: (error: unknown) => this.actionError.set(logErrorMessage(error)) });
  }

  protected openDetail({ habit, logs }: TodayItem): void {
    const date = this.selected();
    const log = logs.at(-1);
    this.actionError.set('');
    this.dialogRef = this.dialog.open<LogDialog, LogDialogData>(LogDialog, {
      width: 'calc(100vw - 32px)',
      maxWidth: '460px',
      data: {
        habit,
        log,
        when: date === this.today() ? 'Hoje' : longDate(date),
        save: (values) => this.write(habit, date, log, values),
        errorMessage: logErrorMessage,
      },
    });
  }

  private write(habit: Habit, date: string, current: HabitLog | undefined, values: LogValues): Observable<HabitLog> {
    const key = this.key(habit, date);
    const id = current?.id ?? this.draftIds.get(key) ?? crypto.randomUUID();
    if (!current) this.draftIds.set(key, id);
    this.setBusy(key, true);
    return this.api
      .saveLog(habit.id, {
        ...values,
        id,
        date,
        occurredAt: current?.occurredAt,
        timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
      })
      .pipe(
        tap({
          next: (log) => {
            this.draftIds.delete(key);
            this.updateLogs(habit, date, (logs) =>
              logs.some((entry) => entry.id === log.id) ? logs.map((entry) => (entry.id === log.id ? log : entry)) : [...logs, log]);
          },
          // A recusa indica que os dados mudaram em outro lugar.
          error: (error: unknown) => {
            if (apiCode(error) === 'PLAN_LIMIT_DAILY_LOGS' || apiCode(error) === 'HABIT_ARCHIVED') this.reload();
          },
        }),
        finalize(() => this.setBusy(key, false)),
      );
  }

  private remove(habit: Habit, log: HabitLog): void {
    const key = this.key(habit, log.date);
    const removed = () => this.updateLogs(habit, log.date, (logs) => logs.filter((entry) => entry.id !== log.id));
    this.setBusy(key, true);
    this.api.deleteLog(habit.id, log.id).pipe(finalize(() => this.setBusy(key, false))).subscribe({
      next: removed,
      error: (error: unknown) => {
        // Já excluído em outra aba: o resultado é o mesmo.
        if (apiCode(error) === 'HABIT_LOG_NOT_FOUND') removed();
        else this.actionError.set(logErrorMessage(error));
      },
    });
  }

  /** Atualiza a tela de imediato e recarrega, para o relatório da semana acompanhar. */
  private updateLogs(habit: Habit, date: string, change: (logs: HabitLog[]) => HabitLog[]): void {
    this.snapshot.update((snapshot) => snapshot?.date !== date ? snapshot : {
      ...snapshot,
      items: snapshot.items.map((item) => (item.habit.id === habit.id ? { ...item, logs: change(item.logs) } : item)),
    });
    this.reload();
  }

  private key(habit: Habit, date: string): string {
    return `${habit.id}:${date}`;
  }

  private setBusy(key: string, busy: boolean): void {
    this.busy.update((current) => {
      const next = new Set(current);
      if (busy) next.add(key);
      else next.delete(key);
      return next;
    });
  }
}
