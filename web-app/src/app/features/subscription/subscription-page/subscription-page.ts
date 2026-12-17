import { DatePipe } from '@angular/common';
import { Component, DOCUMENT, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { Router, RouterLink } from '@angular/router';
import { Observable, Subject, catchError, forkJoin, of, switchMap } from 'rxjs';

import { ConfirmDialog, ConfirmDialogData } from '../../../shared/confirm-dialog/confirm-dialog';
import { apiCode } from '../../../shared/log-error';
import { reloadTriggers } from '../../../shared/reload-triggers';
import { ActiveHabitChoice, FeatureApi, PlanInfo, Subscription } from '../../feature-api.service';

/**
 * Limites para descrever o plano que a pessoa não tem, pois `/me/plan` só informa o atual.
 * Fonte: docs/produto/planos-e-limites.md.
 */
const PLAN_LIMITS = {
  FREE: { activeHabits: 1, dailyLogsPerHabit: 1 },
  PREMIUM: { activeHabits: 30, dailyLogsPerHabit: 5 },
} as const;

interface State {
  subscription: Subscription;
  plan: PlanInfo;
  choice: ActiveHabitChoice | null;
}

/**
 * Contratação com pagamento simulado. Fica isolada neste componente para ser trocada pelo fluxo do
 * provedor real na etapa de pagamentos.
 */
@Component({
  selector: 'app-subscription-page',
  imports: [DatePipe, RouterLink, MatButtonModule],
  templateUrl: './subscription-page.html',
  styleUrl: './subscription-page.scss',
})
export class SubscriptionPage implements OnInit {
  private readonly api = inject(FeatureApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly document = inject(DOCUMENT);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly state = signal<State | null>(null);
  protected readonly premium = computed(() => this.state()?.plan.plan === 'PREMIUM');
  protected readonly choicePending = computed(() => !!this.state()?.choice?.pending);
  protected readonly plans = computed(() => {
    const plan = this.state()?.plan;
    return (['FREE', 'PREMIUM'] as const).map((id) => {
      const current = plan?.plan === id;
      const limits = current ? plan.limits : PLAN_LIMITS[id];
      return {
        id,
        current,
        name: id === 'FREE' ? 'Gratuito' : 'Premium',
        habits: limits['activeHabits'],
        logs: limits['dailyLogsPerHabit'],
      };
    });
  });

  protected readonly busy = signal(false);
  protected readonly loadError = signal('');
  protected readonly error = signal('');
  protected readonly status = signal('');
  protected readonly restored = signal(false);

  private readonly reloads = new Subject<void>();
  private dialogRef?: MatDialogRef<ConfirmDialog, boolean>;

  constructor() {
    this.reloads
      .pipe(
        switchMap(() => forkJoin({
          subscription: this.api.subscription(),
          plan: this.api.plan(),
          choice: this.api.activeHabitChoice().pipe(catchError(() => of(null))),
        }).pipe(
          catchError(() => {
            this.loadError.set('Não foi possível carregar sua assinatura. Confira sua conexão.');
            return of(null);
          }),
        )),
        takeUntilDestroyed(),
      )
      .subscribe((state) => {
        if (!state) return;
        this.loadError.set('');
        this.state.set(state);
      });
    reloadTriggers(this.document).pipe(takeUntilDestroyed()).subscribe(() => this.reload());
    this.destroyRef.onDestroy(() => this.dialogRef?.close());
  }

  ngOnInit(): void {
    this.reload();
  }

  protected reload(): void {
    this.reloads.next();
  }

  protected subscribe(): void {
    const wasPending = this.choicePending();
    const hadHidden = !!this.state()?.subscription.hiddenHabitCount;
    this.ask(
      {
        title: 'Assinar o Premium?',
        message: 'O pagamento é simulado: nenhuma cobrança é feita e nenhum dado de cartão é pedido. Os limites do Premium passam a valer na hora.',
        confirm: 'Confirmar assinatura',
        destructive: false,
      },
      () => this.api.subscribe(),
      () => {
        // Quem estava preso na escolha do hábito volta direto para o app.
        if (wasPending) {
          void this.router.navigateByUrl('/hoje');
          return;
        }
        this.restored.set(hadHidden);
        this.status.set('Premium ativado. Nenhuma cobrança foi feita.');
      },
    );
  }

  protected cancel(): void {
    this.ask(
      {
        title: 'Cancelar a assinatura?',
        message: 'O Premium continua até o fim do período. Depois, você passa ao plano gratuito e escolhe 1 hábito para seguir; os demais ficam guardados por 3 meses e então são removidos, a menos que você assine novamente.',
        confirm: 'Cancelar assinatura',
      },
      () => this.api.cancelSubscription(),
      () => this.status.set('Assinatura cancelada. O Premium segue ativo até o fim do período.'),
    );
  }

  protected resume(): void {
    this.ask(
      {
        title: 'Desfazer o cancelamento?',
        message: 'A assinatura volta a ser renovada ao fim do período. O pagamento é simulado e nada é cobrado.',
        confirm: 'Desfazer cancelamento',
        destructive: false,
      },
      () => this.api.resumeSubscription(),
      () => this.status.set('Cancelamento desfeito.'),
    );
  }

  private ask(data: ConfirmDialogData, request: () => Observable<Subscription>, done: () => void): void {
    if (this.busy()) return;
    this.error.set('');
    this.status.set('');
    this.dialogRef = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      width: 'calc(100vw - 32px)',
      maxWidth: '460px',
      data,
    });
    this.dialogRef.afterClosed().subscribe((confirmed) => {
      if (!confirmed) return;
      this.busy.set(true);
      request().subscribe({
        next: () => {
          this.busy.set(false);
          done();
          this.reload();
        },
        error: (error: unknown) => {
          this.busy.set(false);
          this.error.set(subscriptionError(error));
          // A recusa costuma indicar que a assinatura mudou em outro lugar.
          this.api.refreshAccount();
          this.reload();
        },
      });
    });
  }
}

function subscriptionError(error: unknown): string {
  switch (apiCode(error)) {
    case 'SUBSCRIPTION_NOT_ACTIVE':
    case 'SUBSCRIPTION_NOT_FOUND':
      return 'Não há assinatura ativa para cancelar.';
    case 'SUBSCRIPTION_NOT_RESUMABLE':
      return 'A assinatura não pode mais ser retomada.';
    case 'SUBSCRIPTION_PERIOD_ENDED':
      return 'O período da assinatura já terminou.';
    case 'PREMIUM_PAYMENT_NOT_APPROVED':
      return 'Não foi possível aprovar a assinatura.';
    default:
      return 'Não foi possível atualizar a assinatura. Tente novamente.';
  }
}
