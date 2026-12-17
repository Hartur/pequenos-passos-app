import { DatePipe } from '@angular/common';
import { Component, DOCUMENT, DestroyRef, ElementRef, Injector, OnInit, afterNextRender, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, catchError, forkJoin, merge, of, switchMap } from 'rxjs';

import { Auth } from '../../../core/auth/auth';
import { apiCode } from '../../../shared/log-error';
import { reloadTriggers } from '../../../shared/reload-triggers';
import { UserAvatar } from '../../../shared/user-avatar/user-avatar';
import { FeatureApi, PlanInfo, Profile, Subscription } from '../../feature-api.service';
import { DataExport } from '../data-export/data-export';
import { DeleteAccountDialog } from '../delete-account-dialog/delete-account-dialog';
import { PasswordDialog } from '../password-dialog/password-dialog';

@Component({
  selector: 'app-more-page',
  imports: [DatePipe, ReactiveFormsModule, RouterLink, MatButtonModule, MatFormFieldModule, MatInputModule, UserAvatar, DataExport],
  templateUrl: './more-page.html',
  styleUrl: './more-page.scss',
})
export class MorePage implements OnInit {
  private readonly api = inject(FeatureApi);
  private readonly auth = inject(Auth);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly dialog = inject(MatDialog);
  private readonly document = inject(DOCUMENT);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly profile = signal<Profile | null>(null);
  protected readonly plan = signal<PlanInfo | null>(null);
  protected readonly subscription = signal<Subscription | null>(null);
  protected readonly choicePending = signal(false);
  protected readonly loadError = signal('');
  protected readonly status = signal('');

  protected readonly editing = signal(false);
  protected readonly saving = signal(false);
  protected readonly profileError = signal('');
  protected readonly form = inject(FormBuilder).nonNullable.group({
    displayName: ['', [Validators.required, Validators.pattern(/.*\S.*/), Validators.maxLength(80)]],
    timezone: ['', [Validators.required, Validators.maxLength(64)]],
  });

  private readonly dataHeading = viewChild.required<ElementRef<HTMLElement>>('dataHeading');
  private readonly nameInput = viewChild<ElementRef<HTMLInputElement>>('nameInput');
  private readonly editButton = viewChild<string, ElementRef<HTMLButtonElement>>('editButton', { read: ElementRef });
  private readonly injector = inject(Injector);
  private readonly reloads = new Subject<void>();
  private dialogRef?: MatDialogRef<unknown, boolean>;

  constructor() {
    this.reloads
      .pipe(
        switchMap(() => forkJoin({
          profile: this.api.profile().pipe(catchError(() => of(null))),
          plan: this.api.plan().pipe(catchError(() => of(null))),
          subscription: this.api.subscription().pipe(catchError(() => of(null))),
          choice: this.api.activeHabitChoice().pipe(catchError(() => of(null))),
        })),
        takeUntilDestroyed(),
      )
      .subscribe(({ profile, plan, subscription, choice }) => {
        // Uma falha ao recarregar mantém o que já estava na tela.
        if (profile) this.profile.set(profile);
        if (plan) this.plan.set(plan);
        if (subscription) this.subscription.set(subscription);
        if (choice) this.choicePending.set(choice.pending);
        this.loadError.set(profile && plan && subscription ? '' : 'Não foi possível carregar todas as informações da conta.');
      });
    merge(this.api.accountChanged, reloadTriggers(this.document))
      .pipe(takeUntilDestroyed())
      .subscribe(() => this.reload());
    afterNextRender(() => {
      if (this.route.snapshot.fragment === 'meus-dados') this.dataHeading().nativeElement.focus();
    });
    this.destroyRef.onDestroy(() => this.dialogRef?.close());
  }

  ngOnInit(): void {
    this.reload();
  }

  protected reload(): void {
    this.reloads.next();
  }

  protected edit(): void {
    const profile = this.profile();
    if (!profile) return;
    this.status.set('');
    this.profileError.set('');
    this.form.reset({ displayName: profile.displayName ?? '', timezone: profile.timezone });
    this.editing.set(true);
    this.focusAfterRender(this.nameInput);
  }

  protected stopEditing(): void {
    this.editing.set(false);
    this.focusAfterRender(this.editButton);
  }

  /** O formulário e o botão se substituem na tela: sem isso o foco do teclado se perde. */
  private focusAfterRender(target: () => ElementRef<HTMLElement> | undefined): void {
    afterNextRender(() => target()?.nativeElement.focus(), { injector: this.injector });
  }

  protected saveProfile(): void {
    if (this.saving()) return;
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const { displayName, timezone } = this.form.getRawValue();
    this.saving.set(true);
    this.profileError.set('');
    this.api.updateProfile(displayName.trim(), timezone.trim()).subscribe({
      next: (profile) => {
        this.saving.set(false);
        this.profile.set(profile);
        this.stopEditing();
        this.status.set('Perfil atualizado.');
      },
      error: (error: unknown) => {
        this.saving.set(false);
        this.profileError.set(apiCode(error) === 'INVALID_TIMEZONE'
          ? 'Fuso horário inválido. Use um nome como America/Sao_Paulo.'
          : 'Não foi possível atualizar o perfil.');
      },
    });
  }

  protected changePassword(): void {
    this.openAccountDialog(PasswordDialog);
  }

  protected deleteAccount(): void {
    this.openAccountDialog(DeleteAccountDialog);
  }

  protected logout(): void {
    // `logout` limpa a sessão mesmo quando a API falha.
    const leave = () => void this.router.navigateByUrl('/entrar');
    this.auth.logout().subscribe({ next: leave, error: leave });
  }

  /** As duas ações encerram a sessão quando concluídas. */
  private openAccountDialog(component: typeof PasswordDialog | typeof DeleteAccountDialog): void {
    this.dialogRef = this.dialog.open<PasswordDialog | DeleteAccountDialog, unknown, boolean>(component, {
      width: 'calc(100vw - 32px)',
      maxWidth: '460px',
    });
    this.dialogRef.afterClosed().subscribe((done) => {
      if (!done) return;
      this.auth.clear();
      void this.router.navigateByUrl('/entrar');
    });
  }
}
