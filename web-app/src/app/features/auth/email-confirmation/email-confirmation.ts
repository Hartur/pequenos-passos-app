import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { FeatureApi } from '../../feature-api.service';
import { AccessLayout } from '../access-layout/access-layout';

@Component({
  selector: 'app-email-confirmation',
  imports: [RouterLink, AccessLayout],
  templateUrl: './email-confirmation.html',
  styleUrl: '../register/register.scss',
})
export class EmailConfirmation {
  private readonly api = inject(FeatureApi);
  readonly token = inject(ActivatedRoute).snapshot.queryParamMap.get('token') ?? '';
  readonly busy = signal(false);
  readonly done = signal(false);
  readonly error = signal('');

  confirm(): void {
    if (!this.token || this.busy() || this.done()) return;
    this.busy.set(true);
    this.error.set('');
    this.api.confirmEmail(this.token).subscribe({
      next: () => this.done.set(true),
      error: (err: HttpErrorResponse) => {
        this.error.set(err.error?.detail || 'O link expirou ou não é válido.');
        this.busy.set(false);
      },
      complete: () => this.busy.set(false),
    });
  }
}
