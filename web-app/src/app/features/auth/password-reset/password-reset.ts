import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { FeatureApi } from '../../feature-api.service';
import { PasswordToggle } from '../../../shared/password-toggle/password-toggle';
import { AccessLayout } from '../access-layout/access-layout';
import { ResendCode } from '../resend-code/resend-code';
import { accessCodeValidators, emailValidators, initialAccessCodeValues } from '../access-code';

@Component({ selector: 'app-password-reset', imports: [ReactiveFormsModule, RouterLink, AccessLayout, ResendCode, PasswordToggle], templateUrl: './password-reset.html', styleUrl: './password-reset.scss' })
export class PasswordReset {
  private readonly fb = inject(FormBuilder);
  private readonly api = inject(FeatureApi);
  private readonly router = inject(Router);
  private readonly initial = initialAccessCodeValues();
  readonly busy = signal(false);
  readonly done = signal(false);
  readonly error = signal('');
  // Um só estado para a nova senha e a confirmação: mostrar ou ocultar vale para os dois campos.
  readonly passwordsVisible = signal(false);
  readonly form = this.fb.nonNullable.group({
    email: [this.initial.email, emailValidators],
    code: [this.initial.code, accessCodeValidators],
    password: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]],
    confirmation: ['', Validators.required],
  });
  submit(): void {
    if (this.form.invalid || this.form.controls.password.value !== this.form.controls.confirmation.value) { this.form.markAllAsTouched(); return; }
    this.busy.set(true); this.error.set('');
    const { email, code, password } = this.form.getRawValue();
    this.api.confirmPasswordReset(email.trim(), code, password).subscribe({ next: () => this.done.set(true), error: (err: HttpErrorResponse) => { this.error.set(err.error?.detail || 'O código está errado, expirou ou já foi usado. Solicite uma nova recuperação de senha.'); this.busy.set(false); }, complete: () => this.busy.set(false) });
  }
  goToLogin(): void { void this.router.navigateByUrl('/entrar'); }
}
