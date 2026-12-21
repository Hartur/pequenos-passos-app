import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { FeatureApi } from '../../feature-api.service';
import { AccessLayout } from '../access-layout/access-layout';
import { resendMessages, resendWaitHint } from '../resend-code/resend-code';
import { accessCodeValidators, emailValidators, initialAccessCodeValues } from '../access-code';

@Component({
  selector: 'app-email-confirmation',
  imports: [ReactiveFormsModule, RouterLink, AccessLayout],
  templateUrl: './email-confirmation.html',
  styleUrl: '../register/register.scss',
})
export class EmailConfirmation {
  private readonly api = inject(FeatureApi);
  private readonly initial = initialAccessCodeValues();
  readonly form = inject(FormBuilder).nonNullable.group({
    email: [this.initial.email, emailValidators],
    code: [this.initial.code, accessCodeValidators],
  });
  readonly busy = signal(false);
  readonly resending = signal(false);
  readonly done = signal(false);
  readonly error = signal('');
  readonly resendMessage = signal('');
  // Os erros de campo só aparecem após uma tentativa, como nas demais telas de acesso.
  readonly attempted = signal(false);
  // O reenvio só depende do e-mail, então só ele é validado nesse caso.
  readonly resendAttempted = signal(false);

  confirm(): void {
    this.attempted.set(true);
    this.resendMessage.set('');
    if (this.form.invalid || this.busy() || this.done()) return;
    this.busy.set(true);
    this.error.set('');
    const { email, code } = this.form.getRawValue();
    this.api.confirmEmail(email.trim(), code).subscribe({
      next: () => this.done.set(true),
      error: (err: HttpErrorResponse) => {
        this.error.set(err.error?.detail || 'Não foi possível confirmar o e-mail. O código pode estar errado, expirado ou já ter sido usado. Peça um novo código.');
        this.busy.set(false);
      },
      complete: () => this.busy.set(false),
    });
  }

  resend(): void {
    const email = this.form.controls.email;
    if (email.invalid) { this.resendAttempted.set(true); return; }
    if (this.resending()) return;
    this.resending.set(true);
    this.error.set('');
    this.resendMessage.set('');
    this.api.resendEmailConfirmation(email.value.trim()).subscribe({
      next: () => this.resendMessage.set(`${resendMessages['email-confirmation']} ${resendWaitHint}`),
      error: (err: HttpErrorResponse) => {
        this.error.set(err.error?.detail || 'Não foi possível reenviar o código. Tente novamente.');
        this.resending.set(false);
      },
      complete: () => this.resending.set(false),
    });
  }
}
