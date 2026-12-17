import { inject } from '@angular/core';
import { Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';

/** Código de 5 números enviado por e-mail; zeros à esquerda fazem parte dele. */
export const accessCodeValidators = [Validators.required, Validators.pattern(/^\d{5}$/)];
export const emailValidators = [Validators.required, Validators.email, Validators.maxLength(254)];

/**
 * E-mail e código que chegam pelo link do e-mail (query string) ou, para o e-mail,
 * pelo estado de navegação vindo do cadastro ou do login. Nada é guardado no navegador.
 */
export function initialAccessCodeValues(): { email: string; code: string } {
  const query = inject(ActivatedRoute).snapshot.queryParamMap;
  const state = inject(Router).currentNavigation()?.extras.state ?? globalThis.history?.state;
  const stateEmail = typeof state?.['email'] === 'string' ? state['email'] : '';
  return { email: query.get('email') ?? stateEmail, code: query.get('code') ?? '' };
}
