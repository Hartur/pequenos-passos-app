import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

import { apiCode } from '../../../shared/log-error';
import { PasswordToggle } from '../../../shared/password-toggle/password-toggle';
import { FeatureApi } from '../../feature-api.service';

/** Fecha com `true` depois que a API troca a senha, o que encerra as sessões. */
@Component({
  selector: 'app-password-dialog',
  imports: [ReactiveFormsModule, MatButtonModule, MatDialogModule, MatFormFieldModule, MatInputModule, PasswordToggle],
  templateUrl: './password-dialog.html',
  styleUrl: './password-dialog.scss',
})
export class PasswordDialog {
  private readonly api = inject(FeatureApi);
  private readonly ref = inject<MatDialogRef<PasswordDialog, boolean>>(MatDialogRef);

  protected readonly form = inject(FormBuilder).nonNullable.group(
    {
      current: ['', [Validators.required, Validators.maxLength(72)]],
      next: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]],
      confirmation: ['', Validators.required],
    },
    { validators: matching },
  );
  protected readonly saving = signal(false);
  protected readonly currentVisible = signal(false);
  // A nova senha e a repetição são mostradas ou ocultadas juntas.
  protected readonly newVisible = signal(false);
  protected readonly error = signal('');

  protected submit(): void {
    if (this.saving()) return;
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const { current, next } = this.form.getRawValue();
    this.saving.set(true);
    this.ref.disableClose = true;
    this.error.set('');
    this.api.changePassword(current, next).subscribe({
      next: () => this.ref.close(true),
      error: (error: unknown) => {
        this.saving.set(false);
        this.ref.disableClose = false;
        this.error.set(passwordError(error));
      },
    });
  }
}

function matching(group: AbstractControl): ValidationErrors | null {
  return group.get('next')?.value === group.get('confirmation')?.value ? null : { mismatch: true };
}

function passwordError(error: unknown): string {
  if (apiCode(error) === 'INVALID_CREDENTIALS') return 'A senha atual não confere.';
  if (error instanceof HttpErrorResponse && error.status === 0) return 'Sem conexão. Tente novamente quando estiver online.';
  return 'Não foi possível alterar a senha. Confira os requisitos e tente novamente.';
}
