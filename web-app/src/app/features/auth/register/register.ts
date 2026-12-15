import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Auth } from '../../../core/auth/auth';

@Component({
  selector: 'app-register',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './register.html',
  styleUrl: './register.scss',
})
export class Register {
  private readonly fb = inject(FormBuilder); private readonly auth = inject(Auth); private readonly router = inject(Router);
  readonly busy = signal(false); readonly error = signal('');
  readonly form = this.fb.nonNullable.group({ displayName: ['', [Validators.required, Validators.maxLength(80)]], email: ['', [Validators.required, Validators.email, Validators.maxLength(254)]], password: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]] });
  submit(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.busy.set(true); this.error.set('');
    this.auth.register({ ...this.form.getRawValue(), timezone: Intl.DateTimeFormat().resolvedOptions().timeZone }).subscribe({
      next: () => void this.router.navigateByUrl('/hoje'),
      error: (err: HttpErrorResponse) => { this.error.set(err.error?.detail || 'Não foi possível criar a conta. Tente novamente.'); this.busy.set(false); },
      complete: () => this.busy.set(false),
    });
  }
  unavailable(): void { globalThis.alert('A confirmação de e-mail ainda não foi desenvolvida.'); }
}
