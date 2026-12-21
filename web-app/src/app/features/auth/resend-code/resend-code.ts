import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, signal } from '@angular/core';
import { FormControl } from '@angular/forms';
import { FeatureApi } from '../../feature-api.service';

export type ResendPurpose = 'email-confirmation' | 'password-reset';

/** A API responde igual quando não envia, então a mensagem não afirma que o e-mail saiu. */
export const resendMessages: Record<ResendPurpose, string> = {
  'email-confirmation': 'Pedido recebido. Se houver uma conta pendente para este e-mail, um novo código chegará em instantes.',
  'password-reset': 'Pedido recebido. Se houver uma conta para este e-mail, um novo código chegará em instantes.',
};
export const resendWaitHint = 'Entre um envio e outro há um intervalo, que começa em 30 segundos e aumenta a cada envio.';

/** Botão que pede um novo e-mail com código. O intervalo entre envios é aplicado pela API. */
@Component({
  selector: 'app-resend-code',
  templateUrl: './resend-code.html',
  styleUrl: '../register/register.scss',
})
export class ResendCode {
  private readonly api = inject(FeatureApi);
  readonly email = input.required<FormControl<string>>();
  readonly purpose = input.required<ResendPurpose>();
  readonly resending = signal(false);
  readonly message = signal('');
  readonly error = signal('');

  resend(): void {
    const email = this.email();
    if (email.invalid) { email.markAsTouched(); return; }
    if (this.resending()) return;
    this.resending.set(true);
    this.message.set('');
    this.error.set('');
    const address = email.value.trim();
    const request = this.purpose() === 'password-reset'
      ? this.api.requestPasswordReset(address)
      : this.api.resendEmailConfirmation(address);
    request.subscribe({
      next: () => this.message.set(`${resendMessages[this.purpose()]} ${resendWaitHint}`),
      error: (err: HttpErrorResponse) => {
        this.error.set(err.error?.detail || 'Não foi possível reenviar o e-mail. Tente novamente.');
        this.resending.set(false);
      },
      complete: () => this.resending.set(false),
    });
  }
}
