import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { FeatureApi } from '../../feature-api.service';
import { AccessLayout } from '../access-layout/access-layout';
import { ResendCode } from '../resend-code/resend-code';

@Component({ selector: 'app-password-reset-request', imports: [ReactiveFormsModule, RouterLink, AccessLayout, ResendCode], templateUrl: './password-reset-request.html', styleUrl: './password-reset-request.scss' })
export class PasswordResetRequest {
  private readonly fb = inject(FormBuilder);
  private readonly api = inject(FeatureApi);
  readonly busy = signal(false);
  readonly sent = signal(false);
  readonly error = signal('');
  readonly form = this.fb.nonNullable.group({ email: ['', [Validators.required, Validators.email, Validators.maxLength(254)]] });
  submit(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.busy.set(true); this.error.set('');
    this.api.requestPasswordReset(this.form.controls.email.value).subscribe({ next: () => this.sent.set(true), error: (err: HttpErrorResponse) => { this.error.set(err.error?.detail || 'Não foi possível enviar a solicitação. Tente novamente.'); this.busy.set(false); }, complete: () => this.busy.set(false) });
  }
}
