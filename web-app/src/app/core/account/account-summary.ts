import { DOCUMENT, Injectable, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { EMPTY, catchError, filter, forkJoin, fromEvent, merge, of, startWith, switchMap } from 'rxjs';
import { FeatureApi, PlanInfo, Profile } from '../../features/feature-api.service';
import { Auth } from '../auth/auth';

/** Nome e plano da pessoa logada, para a navegação. Limpa ao sair e recarrega quando mudam. */
@Injectable({ providedIn: 'root' })
export class AccountSummary {
  private readonly api = inject(FeatureApi);
  private readonly auth = inject(Auth);
  private readonly document = inject(DOCUMENT);

  private readonly profile = signal<Profile | null>(null);
  private readonly plan = signal<PlanInfo | null>(null);
  private readonly loading = signal(true);

  readonly name = computed(() => this.profile()?.displayName?.trim() || null);
  readonly nameLabel = computed(() => {
    if (this.name()) return this.name()!;
    if (this.profile()) return 'Sua conta';
    return this.loading() ? 'Carregando…' : 'Conta indisponível';
  });
  readonly planLabel = computed(() => {
    const plan = this.plan();
    if (plan) return plan.plan === 'PREMIUM' ? 'Plano Premium' : 'Plano Gratuito';
    return this.loading() ? '' : 'Plano indisponível';
  });

  readonly premium = computed(() => this.plan()?.plan === 'PREMIUM');

  constructor() {
    // Depende só de estar logado: a renovação do token não recarrega os dados.
    const signedIn = computed(() => this.auth.accessToken() !== null);
    const tabShown = fromEvent(this.document, 'visibilitychange')
      .pipe(filter(() => this.document.visibilityState === 'visible'));
    const reconnected = this.document.defaultView ? fromEvent(this.document.defaultView, 'online') : EMPTY;

    toObservable(signedIn).pipe(
      switchMap((active) => {
        this.profile.set(null);
        this.plan.set(null);
        this.loading.set(true);
        if (!active) return EMPTY;
        return merge(this.api.accountChanged, tabShown, reconnected).pipe(
          startWith(null),
          switchMap(() => forkJoin({
            profile: this.api.profile().pipe(catchError(() => of(null))),
            plan: this.api.plan().pipe(catchError(() => of(null))),
          })),
        );
      }),
      takeUntilDestroyed(),
    ).subscribe(({ profile, plan }) => {
      // Uma falha ao recarregar mantém o que já estava na tela.
      if (profile) this.profile.set(profile);
      if (plan) this.plan.set(plan);
      this.loading.set(false);
    });
  }
}
