import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Auth } from '../../../core/auth/auth';
import { PasswordToggle } from '../../../shared/password-toggle/password-toggle';
import { AccessLayout } from '../access-layout/access-layout';
import { ResendCode } from '../resend-code/resend-code';

@Component({
  selector: 'app-register',
  imports: [ReactiveFormsModule, RouterLink, AccessLayout, ResendCode, PasswordToggle],
  templateUrl: './register.html',
  styleUrl: './register.scss',
})
export class Register {
  private readonly fb = inject(FormBuilder); private readonly auth = inject(Auth); private readonly router = inject(Router);
  readonly busy = signal(false); readonly passwordVisible = signal(false);
  // Os erros de campo só aparecem após o envio, para não mover os links ao sair de um campo.
  readonly attempted = signal(false); readonly error = signal(''); readonly submitted = signal(false);
  readonly form = this.fb.nonNullable.group({ displayName: ['', [Validators.required, Validators.maxLength(80)]], email: ['', [Validators.required, Validators.email, Validators.maxLength(254)]], password: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]] });
  submit(): void {
    this.attempted.set(true);
    if (this.form.invalid) return;
    this.busy.set(true); this.error.set('');
    this.auth.register({ ...this.form.getRawValue(), timezone: Intl.DateTimeFormat().resolvedOptions().timeZone }).subscribe({
      next: () => this.submitted.set(true),
      error: (err: HttpErrorResponse) => { this.error.set(err.error?.detail || 'Não foi possível criar a conta. Tente novamente.'); this.busy.set(false); },
      complete: () => this.busy.set(false),
    });
  }
}
