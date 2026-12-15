import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Auth } from '../../../core/auth/auth';
import { HttpErrorResponse } from '@angular/common/http';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './login.html',
  styleUrl: './login.scss',
})
export class Login {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(Auth);
  private readonly router = inject(Router);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly form = this.fb.nonNullable.group({ email: ['', [Validators.required, Validators.email]], password: ['', Validators.required] });

  submit(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.busy.set(true); this.error.set('');
    this.auth.login(this.form.getRawValue()).subscribe({
      next: () => { const returnUrl = new URLSearchParams(globalThis.location.search).get('returnUrl') || '/hoje'; void this.router.navigateByUrl(returnUrl); },
      error: (err: HttpErrorResponse) => { this.error.set(err.error?.detail || 'Não foi possível entrar. Confira seus dados e tente novamente.'); this.busy.set(false); },
      complete: () => this.busy.set(false),
    });
  }

  unavailable(feature: string): void { globalThis.alert(`${feature} ainda não foi desenvolvido.`); }
}
