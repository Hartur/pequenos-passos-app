import { DatePipe } from '@angular/common';
import { Component, DOCUMENT, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatRadioModule } from '@angular/material/radio';
import { Router, RouterLink } from '@angular/router';
import { EMPTY, Subject, catchError, switchMap } from 'rxjs';

import { Auth } from '../../../core/auth/auth';
import { BrandLogo } from '../../../shared/brand-logo/brand-logo';
import { CategoryIcon } from '../../../shared/category-icon/category-icon';
import { ConfirmDialog, ConfirmDialogData } from '../../../shared/confirm-dialog/confirm-dialog';
import { apiCode } from '../../../shared/log-error';
import { reloadTriggers } from '../../../shared/reload-triggers';
import { ActiveHabitChoice, FeatureApi } from '../../feature-api.service';

@Component({
  selector: 'app-active-habit-page',
  imports: [DatePipe, RouterLink, MatButtonModule, MatRadioModule, BrandLogo, CategoryIcon],
  templateUrl: './active-habit-page.html',
  styleUrl: './active-habit-page.scss',
})
export class ActiveHabitPage implements OnInit {
  private readonly api = inject(FeatureApi);
  private readonly auth = inject(Auth);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly document = inject(DOCUMENT);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly choice = signal<ActiveHabitChoice | null>(null);
  protected readonly selected = signal('');
  protected readonly candidate = computed(() => this.choice()?.candidates.find((item) => item.id === this.selected()));
  protected readonly saving = signal(false);
  protected readonly loadError = signal('');
  protected readonly error = signal('');

  private readonly reloads = new Subject<void>();
  private dialogRef?: MatDialogRef<ConfirmDialog, boolean>;

  constructor() {
    this.reloads
      .pipe(
        switchMap(() => this.api.activeHabitChoice().pipe(
          catchError(() => {
            this.loadError.set('Não foi possível consultar a escolha do hábito.');
            return EMPTY;
          }),
        )),
        takeUntilDestroyed(),
      )
      .subscribe((choice) => {
        this.loadError.set('');
        this.choice.set(choice);
        // A escolha pode ter sido resolvida em outro lugar, inclusive por uma nova assinatura.
        if (!choice.pending) void this.router.navigateByUrl('/hoje');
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

  protected confirmChoice(): void {
    const candidate = this.candidate();
    if (!candidate || this.saving()) return;
    this.error.set('');
    this.dialogRef = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      width: 'calc(100vw - 32px)',
      maxWidth: '460px',
      data: {
        title: `Manter “${candidate.name}”?`,
        message: 'Essa escolha não poderá ser trocada enquanto sua conta estiver no plano gratuito. Os demais hábitos ficarão guardados por 3 meses e depois serão removidos, a menos que você assine novamente.',
        confirm: 'Manter este hábito',
        destructive: false,
      },
    });
    this.dialogRef.afterClosed().subscribe((confirmed) => {
      if (confirmed) this.choose(candidate.id);
    });
  }

  protected logout(): void {
    // `logout` limpa a sessão mesmo quando a API falha.
    const leave = () => void this.router.navigateByUrl('/entrar');
    this.auth.logout().subscribe({ next: leave, error: leave });
  }

  private choose(id: string): void {
    this.saving.set(true);
    this.api.chooseHabit(id).subscribe({
      next: () => void this.router.navigateByUrl('/hoje'),
      error: (error: unknown) => {
        this.saving.set(false);
        if (apiCode(error) === 'ACTIVE_HABIT_ALREADY_CHOSEN') {
          void this.router.navigateByUrl('/hoje');
          return;
        }
        this.error.set('Não foi possível registrar a escolha. Tente novamente.');
        this.reload();
      },
    });
  }
}
