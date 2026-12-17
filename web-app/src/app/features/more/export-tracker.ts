import { Injectable, effect, inject, signal } from '@angular/core';

import { Auth } from '../../core/auth/auth';
import { ExportRequest } from '../feature-api.service';

/**
 * Solicitação de dados em andamento. Fica só em memória, para sobreviver à troca de tela;
 * a API não lista solicitações anteriores.
 */
@Injectable({ providedIn: 'root' })
export class ExportTracker {
  readonly request = signal<ExportRequest | null>(null);

  constructor() {
    const auth = inject(Auth);
    effect(() => {
      if (auth.accessToken() === null) this.request.set(null);
    });
  }
}
