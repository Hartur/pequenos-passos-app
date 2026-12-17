import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { registerLocaleData } from '@angular/common';
import localePtBr from '@angular/common/locales/pt';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';

import { Auth } from '../../../core/auth/auth';
import { MorePage } from './more-page';

registerLocaleData(localePtBr, 'pt-BR');

describe('MorePage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<MorePage>;
  let element: HTMLElement;
  const auth = { accessToken: signal('t'), clear: vi.fn(), logout: vi.fn(() => of(undefined)) };
  const open = vi.fn(() => ({ afterClosed: () => of(true), close: () => undefined }));

  async function render(options: { pending?: boolean } = {}) {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: Auth, useValue: auth },
        { provide: MatDialog, useValue: { open } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MorePage);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    http.expectOne('/api/v1/me').flush({ id: 'u', email: 'ana@exemplo.com', displayName: 'Ana Souza', timezone: 'America/Sao_Paulo' });
    http.expectOne('/api/v1/me/plan').flush({ plan: 'FREE', limits: { activeHabits: 1, dailyLogsPerHabit: 1 }, usage: { activeHabits: 1, dailyLogs: 0 } });
    http.expectOne('/api/v1/me/subscription').flush({ status: 'EXPIRED', paymentSimulated: true, hiddenHabitCount: 2, removalAt: '2027-03-10T12:00:00Z' });
    http.expectOne('/api/v1/me/active-habit').flush({ pending: !!options.pending, candidates: [] });
    await fixture.whenStable();
  }

  const click = async (label: string) => {
    [...element.querySelectorAll('button')].find((item) => item.textContent?.trim() === label)!.click();
    await fixture.whenStable();
  };

  it('shows the profile, the plan usage and the stored habits', async () => {
    await render();
    const text = element.textContent!.replace(/\s+/g, ' ');
    expect(text).toContain('ana@exemplo.com');
    expect(text).toContain('1 de 1 hábito em uso');
    expect(text).toContain('2 hábitos guardados até 10 de março de 2027.');
    expect(element.querySelector('.plan-link')?.getAttribute('href')).toBe('/assinatura');
    http.verify();
  });

  it('saves the profile from a validated form', async () => {
    await render();
    await click('Editar perfil');
    const [name] = element.querySelectorAll('input');
    name.value = '   ';
    name.dispatchEvent(new Event('input'));
    await click('Salvar perfil');
    http.expectNone({ method: 'PUT', url: '/api/v1/me' });

    name.value = ' Ana ';
    name.dispatchEvent(new Event('input'));
    await click('Salvar perfil');
    const request = http.expectOne({ method: 'PUT', url: '/api/v1/me' });
    expect(request.request.body).toEqual({ displayName: 'Ana', timezone: 'America/Sao_Paulo' });
    request.flush({ id: 'u', email: 'ana@exemplo.com', displayName: 'Ana', timezone: 'America/Sao_Paulo' });
  });

  it('keeps the keyboard focus when the profile form opens and closes', async () => {
    await render();
    document.body.append(element);
    await click('Editar perfil');
    expect(document.activeElement?.getAttribute('formcontrolname')).toBe('displayName');
    await click('Cancelar');
    expect(document.activeElement?.textContent?.trim()).toBe('Editar perfil');
    element.remove();
  });

  it('points back to the pending choice without asking for habits', async () => {
    await render({ pending: true });
    expect(element.querySelector('a[href="/escolher-habito"]')).not.toBeNull();
    expect(element.textContent).toContain('Escolha de hábito pendente');
    http.verify();
  });

  it('ends the session after the account dialog succeeds', async () => {
    await render();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    await click('Excluir conta');
    expect(open).toHaveBeenCalled();
    expect(auth.clear).toHaveBeenCalled();
    expect(navigate).toHaveBeenCalledWith('/entrar');
  });
});
