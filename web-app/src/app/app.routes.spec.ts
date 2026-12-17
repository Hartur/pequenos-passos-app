import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { NEVER, of } from 'rxjs';

import { routes } from './app.routes';
import { Auth } from './core/auth/auth';
import { FeatureApi } from './features/feature-api.service';

describe('rotas com a escolha do hábito pendente', () => {
  beforeEach(() => {
    const api = new Proxy(
      { accountChanged: NEVER, activeHabitChoice: () => of({ pending: true, candidates: [] }) },
      { get: (target, key) => (key in target ? target[key as keyof typeof target] : () => NEVER) },
    );
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        { provide: Auth, useValue: { accessToken: signal('token'), refresh: () => of(true) } },
        { provide: FeatureApi, useValue: api },
      ],
    });
  });

  async function visit(url: string) {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    return TestBed.inject(Router).url;
  }

  // Regressão: o guard de /mais devolvia a pessoa à escolha, sem poder assinar, pedir os dados ou sair.
  for (const url of ['/mais', '/assinatura']) {
    it(`permite abrir ${url}`, async () => {
      expect(await visit(url)).toBe(url);
    });
  }

  for (const url of ['/hoje', '/habitos', '/habitos/abc', '/registros']) {
    it(`continua exigindo a escolha em ${url}`, async () => {
      expect(await visit(url)).toBe('/escolher-habito');
    });
  }
});
