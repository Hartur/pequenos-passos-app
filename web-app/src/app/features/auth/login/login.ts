import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Auth } from '../../../core/auth/auth';
import { HttpErrorResponse } from '@angular/common/http';
import { PasswordToggle } from '../../../shared/password-toggle/password-toggle';
import { AccessLayout } from '../access-layout/access-layout';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, RouterLink, AccessLayout, PasswordToggle],
  templateUrl: './login.html',
  styleUrl: './login.scss',
})
export class Login {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(Auth);
  private readonly router = inject(Router);
  readonly busy = signal(false);
  // Os erros de campo só aparecem após o envio, para não mover os links ao sair de um campo.
  readonly attempted = signal(false);
  readonly error = signal('');
  readonly emailNotConfirmed = signal(false);
  readonly passwordVisible = signal(false);
  readonly form = this.fb.nonNullable.group({ email: ['', [Validators.required, Validators.email]], password: ['', Validators.required] });

  submit(): void {
    this.attempted.set(true);
    if (this.form.invalid) return;
    this.busy.set(true); this.error.set(''); this.emailNotConfirmed.set(false);
    this.auth.login(this.form.getRawValue()).subscribe({
      next: () => { const returnUrl = new URLSearchParams(globalThis.location.search).get('returnUrl') || '/hoje'; void this.router.navigateByUrl(returnUrl); },
      error: (err: HttpErrorResponse) => {
        this.emailNotConfirmed.set(err.status === 403 && err.error?.code === 'EMAIL_NOT_CONFIRMED');
        this.error.set(err.error?.detail || 'Não foi possível entrar. Confira seus dados e tente novamente.'); this.busy.set(false); },
      complete: () => this.busy.set(false),
    });
  }
}
