import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { FeatureApi } from '../../feature-api.service';
import { AccessLayout } from '../access-layout/access-layout';

@Component({ selector: 'app-password-reset', imports: [ReactiveFormsModule, RouterLink, AccessLayout], templateUrl: './password-reset.html', styleUrl: './password-reset.scss' })
export class PasswordReset {
  private readonly fb = inject(FormBuilder);
  private readonly api = inject(FeatureApi);
  private readonly router = inject(Router);
  readonly token = inject(ActivatedRoute).snapshot.queryParamMap.get('token') ?? '';
  readonly busy = signal(false);
  readonly done = signal(false);
  readonly error = signal('');
  readonly form = this.fb.nonNullable.group({ password: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]], confirmation: ['', Validators.required] });
  submit(): void {
    if (this.form.invalid || this.form.controls.password.value !== this.form.controls.confirmation.value || !this.token) { this.form.markAllAsTouched(); return; }
    this.busy.set(true); this.error.set('');
    this.api.confirmPasswordReset(this.token, this.form.controls.password.value).subscribe({ next: () => this.done.set(true), error: (err: HttpErrorResponse) => { this.error.set(err.error?.detail || 'O link expirou ou não é válido. Solicite uma nova recuperação de senha.'); this.busy.set(false); }, complete: () => this.busy.set(false) });
  }
  goToLogin(): void { void this.router.navigateByUrl('/entrar'); }
}
