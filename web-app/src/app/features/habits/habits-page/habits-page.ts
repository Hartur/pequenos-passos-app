import { Component, DOCUMENT, DestroyRef, ElementRef, Injector, OnInit, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { EMPTY, Observable, Subject, catchError, concatMap, forkJoin, from, map, of, switchMap, toArray } from 'rxjs';

import { AccountSummary } from '../../../core/account/account-summary';
import { CategoryIcon } from '../../../shared/category-icon/category-icon';
import { ConfirmDialog, ConfirmDialogData } from '../../../shared/confirm-dialog/confirm-dialog';
import { WindowSize } from '../../../shared/layout/window-size';
import { apiCode } from '../../../shared/log-error';
import { reloadTriggers } from '../../../shared/reload-triggers';
import { FeatureApi, Habit, PlanInfo } from '../../feature-api.service';
import { HabitEditor } from '../habit-editor/habit-editor';
import { HabitWrite, activeDays, habitErrorMessage, limitMessage, scheduleOf, toHabitWrite, toggledDays, withGoal } from '../habit-form';
import { HabitListCard } from '../habit-list-card/habit-list-card';

/** O que o painel está editando; `key` recria o formulário a cada abertura. */
interface EditorTarget { id: string | null; key: number; }

@Component({
  selector: 'app-habits-page',
  imports: [RouterLink, MatButtonModule, MatProgressSpinnerModule, CategoryIcon, HabitEditor, HabitListCard],
  templateUrl: './habits-page.html',
  styleUrl: './habits-page.scss',
})
export class HabitsPage implements OnInit {
  private readonly api = inject(FeatureApi);
  private readonly dialog = inject(MatDialog);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly document = inject(DOCUMENT);
  private readonly injector = inject(Injector);
  private readonly destroyRef = inject(DestroyRef);
  private readonly windowSize = inject(WindowSize).current;
  protected readonly account = inject(AccountSummary);

  private readonly habits = signal<Habit[] | null>(null);
  private readonly plan = signal<PlanInfo | null>(null);
  protected readonly loaded = computed(() => this.habits() !== null);
  protected readonly active = computed(() => (this.habits() ?? []).filter((habit) => !habit.archivedAt));
  protected readonly archived = computed(() => (this.habits() ?? []).filter((habit) => !!habit.archivedAt));
  protected readonly countLabel = computed(() => {
    const count = this.active().length;
    return [`${count} ${count === 1 ? 'hábito ativo' : 'hábitos ativos'}`, this.account.planLabel()].filter(Boolean).join(' · ');
  });
  protected readonly freeLimit = computed(() => {
    const plan = this.plan();
    return plan?.plan === 'FREE' ? plan.limits['activeHabits'] : null;
  });

  protected readonly loadError = signal('');
  protected readonly error = signal('');
  protected readonly status = signal('');
  protected readonly limitNotice = signal('');

  protected readonly bulk = signal(false);
  protected readonly selected = signal<ReadonlySet<string>>(new Set());
  protected readonly deleting = signal(false);
  protected readonly busy = signal<ReadonlySet<string>>(new Set());

  protected readonly target = signal<EditorTarget | null>(null);
  protected readonly editingHabit = computed(() => this.active().find((habit) => habit.id === this.target()?.id) ?? null);
  protected readonly saving = signal(false);
  protected readonly editorError = signal('');
  protected readonly twoColumns = computed(() => this.windowSize() === 'expanded' && !!this.target());

  private readonly editor = viewChild(HabitEditor);
  private readonly heading = viewChild.required<ElementRef<HTMLElement>>('heading');
  private readonly createButton = viewChild.required<string, ElementRef<HTMLButtonElement>>('create', { read: ElementRef });
  private opener: HTMLElement | null = null;
  private nextKey = 0;
  /** Pedido vindo da URL (`?novo` ou `?editar=id`), atendido depois da carga. */
  private pending: { create: boolean; edit: string | null } | null = null;
  private readonly reloads = new Subject<void>();
  private dialogRef?: MatDialogRef<ConfirmDialog>;

  constructor() {
    this.reloads
      .pipe(
        switchMap(() => forkJoin({ habits: this.api.habits(), plan: this.api.plan().pipe(catchError(() => of(null))) }).pipe(
          catchError(() => {
            this.loadError.set('Não foi possível carregar seus hábitos. Confira sua conexão.');
            return EMPTY;
          }),
        )),
        takeUntilDestroyed(),
      )
      .subscribe(({ habits, plan }) => {
        this.loadError.set('');
        this.habits.set(habits);
        if (plan) this.plan.set(plan);
        this.dropMissingTarget();
        this.applyPending();
      });
    reloadTriggers(this.document).pipe(takeUntilDestroyed()).subscribe(() => this.reload());
    this.destroyRef.onDestroy(() => this.dialogRef?.close());
  }

  ngOnInit(): void {
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((params) => {
      const create = params.has('novo');
      const edit = params.get('editar');
      if (!create && !edit) return;
      this.pending = { create, edit };
      // Recarregar a página não deve reabrir o painel.
      void this.router.navigate([], { relativeTo: this.route, queryParams: {}, replaceUrl: true });
      this.applyPending();
    });
    this.reload();
  }

  protected reload(): void {
    this.loadError.set('');
    this.reloads.next();
  }

  protected openCreate(): void {
    this.clearMessages();
    const limit = this.plan()?.limits['activeHabits'];
    if (limit !== undefined && this.active().length >= limit) {
      this.limitNotice.set(limitMessage(limit));
      return;
    }
    this.open(null);
  }

  protected openEdit(habit: Habit): void {
    this.clearMessages();
    if (this.target()?.id === habit.id) this.editor()?.focus();
    else this.open(habit.id);
  }

  protected closeEditor(): void {
    this.target.set(null);
    const opener = this.opener;
    this.afterRender(() => (opener?.isConnected && opener !== this.document.body ? opener : this.createButton().nativeElement).focus());
  }

  protected save(write: HabitWrite): void {
    this.saving.set(true);
    this.editorError.set('');
    const key = this.target()?.key;
    this.api.saveHabit(write).subscribe({
      next: (habit) => {
        this.saving.set(false);
        this.replace(habit);
        this.status.set(`Hábito “${habit.name}” salvo.`);
        if (this.target()?.key === key) this.closeEditor();
        this.reload();
      },
      error: (error: unknown) => {
        this.saving.set(false);
        this.editorError.set(this.refusal(error, 'Não foi possível salvar. Confira os dados e tente novamente.'));
      },
    });
  }

  protected toggleDay(habit: Habit, day: number): void {
    const days = toggledDays(activeDays(habit), day);
    if (!days.length) {
      this.clearMessages();
      this.error.set('Um hábito precisa de ao menos um dia da semana.');
      return;
    }
    this.quickSave(habit, { ...toHabitWrite(habit), ...scheduleOf(days) });
  }

  protected changeGoal(habit: Habit, goal: number | undefined): void {
    this.quickSave(habit, withGoal(habit, goal));
  }

  protected archive(habit: Habit): void {
    this.act(habit, this.api.archiveHabit(habit.id), `“${habit.name}” foi arquivado.`, 'Não foi possível arquivar o hábito.');
  }

  protected unarchive(habit: Habit): void {
    this.act(habit, this.api.unarchiveHabit(habit.id), `“${habit.name}” foi reativado.`, 'Não foi possível reativar o hábito.');
  }

  protected toggleBulk(): void {
    this.clearMessages();
    this.bulk.update((bulk) => !bulk);
    this.selected.set(new Set());
    if (this.bulk()) this.target.set(null);
  }

  protected toggleSelected(id: string): void {
    this.selected.update((current) => toggledSet(current, id, !current.has(id)));
  }

  protected removeSelected(): void {
    this.confirmRemoval(this.active().filter((habit) => this.selected().has(habit.id)));
  }

  protected removeEditing(): void {
    const habit = this.editingHabit();
    if (habit) this.confirmRemoval([habit]);
  }

  protected confirmRemoval(habits: Habit[]): void {
    if (!habits.length || this.deleting()) return;
    this.clearMessages();
    const one = habits.length === 1;
    this.dialogRef = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      width: 'calc(100vw - 32px)',
      maxWidth: '460px',
      data: {
        title: one ? `Excluir “${habits[0].name}”?` : `Excluir ${habits.length} hábitos?`,
        message: `${one ? 'O hábito e os registros dele' : 'Os hábitos e os registros deles'} serão removidos. Não é possível desfazer.`,
        confirm: one ? 'Excluir hábito' : `Excluir ${habits.length} hábitos`,
      },
    }) as MatDialogRef<ConfirmDialog>;
    this.dialogRef.afterClosed().subscribe((confirmed) => {
      if (confirmed) this.remove(habits.map((habit) => habit.id));
    });
  }

  private remove(ids: string[]): void {
    this.deleting.set(true);
    from(ids)
      .pipe(
        // Um de cada vez: a API serializa as alterações da conta, e uma falha não interrompe as demais.
        concatMap((id) => this.api.deleteHabit(id).pipe(
          map(() => ({ id, removed: true })),
          catchError((error: unknown) => of({ id, removed: apiCode(error) === 'HABIT_NOT_FOUND' })),
        )),
        toArray(),
      )
      .subscribe((results) => {
        this.deleting.set(false);
        const removed = new Set(results.filter((result) => result.removed).map((result) => result.id));
        const failed = ids.length - removed.size;
        this.habits.update((habits) => habits?.filter((habit) => !removed.has(habit.id)) ?? null);
        this.bulk.set(false);
        this.selected.set(new Set());
        if (this.target()?.id && removed.has(this.target()!.id!)) this.target.set(null);
        if (failed) {
          this.error.set(ids.length === 1
            ? 'Não foi possível excluir o hábito. A lista foi atualizada.'
            : `Não foi possível excluir ${failed} de ${ids.length} hábitos. A lista foi atualizada.`);
        } else {
          this.status.set(ids.length === 1 ? 'Hábito excluído.' : `${ids.length} hábitos excluídos.`);
        }
        this.afterRender(() => this.heading().nativeElement.focus());
        this.reload();
      });
  }

  private open(id: string | null): void {
    this.opener = this.document.activeElement as HTMLElement | null;
    this.bulk.set(false);
    this.selected.set(new Set());
    this.editorError.set('');
    this.saving.set(false);
    this.target.set({ id, key: ++this.nextKey });
  }

  private applyPending(): void {
    if (!this.pending || !this.loaded()) return;
    const { create, edit } = this.pending;
    this.pending = null;
    if (create) {
      this.openCreate();
      return;
    }
    const habit = this.active().find((item) => item.id === edit);
    if (habit) this.openEdit(habit);
  }

  /** O hábito em edição pode ter sido excluído ou arquivado em outro lugar. */
  private dropMissingTarget(): void {
    if (this.target()?.id && !this.editingHabit()) {
      this.target.set(null);
      this.error.set('O hábito que estava em edição não está mais entre os ativos.');
    }
  }

  private quickSave(habit: Habit, write: HabitWrite): void {
    this.act(habit, this.api.saveHabit(write), `“${habit.name}” atualizado.`, 'Não foi possível salvar a alteração.');
  }

  private act(habit: Habit, request: Observable<Habit>, done: string, fallback: string): void {
    if (this.busy().has(habit.id)) return;
    this.clearMessages();
    this.busy.update((current) => toggledSet(current, habit.id, true));
    request.subscribe({
      next: (updated) => {
        this.busy.update((current) => toggledSet(current, habit.id, false));
        // O painel não edita arquivados: fecha antes, para nunca virar criação.
        if (updated.archivedAt && this.target()?.id === updated.id) {
          this.target.set(null);
          this.afterRender(() => this.heading().nativeElement.focus());
        }
        this.replace(updated);
        this.status.set(done);
        this.reload();
      },
      error: (error: unknown) => {
        this.busy.update((current) => toggledSet(current, habit.id, false));
        const message = this.refusal(error, fallback);
        (apiCode(error) === 'PLAN_LIMIT_ACTIVE_HABITS' ? this.limitNotice : this.error).set(message);
        // Descarta o que a tela mostrava a mais que o salvo.
        this.habits.update((habits) => habits?.map((item) => (item.id === habit.id ? { ...item } : item)) ?? null);
        this.reload();
      },
    });
  }

  private refusal(error: unknown, fallback: string): string {
    // A recusa por limite indica que o plano ou o uso mudaram em outro lugar.
    if (apiCode(error) === 'PLAN_LIMIT_ACTIVE_HABITS') {
      this.api.refreshAccount();
      this.reload();
    }
    return habitErrorMessage(error, fallback);
  }

  private replace(habit: Habit): void {
    this.habits.update((habits) => {
      if (!habits) return habits;
      return habits.some((item) => item.id === habit.id)
        ? habits.map((item) => (item.id === habit.id ? habit : item))
        : [...habits, habit];
    });
  }

  private clearMessages(): void {
    this.error.set('');
    this.status.set('');
    this.limitNotice.set('');
  }

  private afterRender(action: () => void): void {
    afterNextRender(action, { injector: this.injector });
  }
}

function toggledSet(set: ReadonlySet<string>, value: string, present: boolean): ReadonlySet<string> {
  const next = new Set(set);
  if (present) next.add(value);
  else next.delete(value);
  return next;
}
