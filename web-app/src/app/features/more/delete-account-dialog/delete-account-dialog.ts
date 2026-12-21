import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

import { apiCode } from '../../../shared/log-error';
import { PasswordToggle } from '../../../shared/password-toggle/password-toggle';
import { FeatureApi } from '../../feature-api.service';

/** Fecha com `true` depois que a API exclui a conta. */
@Component({
  selector: 'app-delete-account-dialog',
  imports: [ReactiveFormsModule, MatButtonModule, MatDialogModule, MatFormFieldModule, MatInputModule, PasswordToggle],
  templateUrl: './delete-account-dialog.html',
  styleUrl: './delete-account-dialog.scss',
})
export class DeleteAccountDialog {
  private readonly api = inject(FeatureApi);
  private readonly ref = inject<MatDialogRef<DeleteAccountDialog, boolean>>(MatDialogRef);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    password: ['', [Validators.required, Validators.maxLength(72)]],
  });
  protected readonly deleting = signal(false);
  protected readonly passwordVisible = signal(false);
  protected readonly error = signal('');

  protected submit(): void {
    if (this.deleting()) return;
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    this.deleting.set(true);
    this.ref.disableClose = true;
    this.error.set('');
    this.api.deleteAccount(this.form.getRawValue().password).subscribe({
      next: () => this.ref.close(true),
      error: (error: unknown) => {
        this.deleting.set(false);
        this.ref.disableClose = false;
        this.error.set(deletionError(error));
      },
    });
  }
}

function deletionError(error: unknown): string {
  if (apiCode(error) === 'INVALID_CREDENTIALS') return 'A senha não confere.';
  if (error instanceof HttpErrorResponse && error.status === 0) return 'Sem conexão. Tente novamente quando estiver online.';
  return 'Não foi possível excluir a conta. Tente novamente.';
}
