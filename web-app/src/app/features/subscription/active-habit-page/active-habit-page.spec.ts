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
import { ActiveHabitPage } from './active-habit-page';

registerLocaleData(localePtBr, 'pt-BR');

describe('ActiveHabitPage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ActiveHabitPage>;
  let element: HTMLElement;
  let navigate: ReturnType<typeof vi.spyOn>;
  const logout = vi.fn(() => of(undefined));

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: Auth, useValue: { logout } },
        { provide: MatDialog, useValue: { open: () => ({ afterClosed: () => of(true), close: () => undefined }) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    fixture = TestBed.createComponent(ActiveHabitPage);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    http.expectOne('/api/v1/me/active-habit').flush({ pending: true, removalAt: '2027-03-10T12:00:00Z', candidates: [{ id: 'a', name: 'Ler', category: 'Leitura' }] });
    await fixture.whenStable();
  });

  const button = (label: string) =>
    [...element.querySelectorAll('button')].find((item) => item.textContent?.trim() === label)!;

  it('offers subscribing, the data request and signing out, without a nested main', () => {
    expect(element.querySelector('a[href="/assinatura"]')).not.toBeNull();
    expect(element.querySelector('a[href="/mais#meus-dados"]')).not.toBeNull();
    expect(element.querySelector('main')).toBeNull();
    expect(element.textContent).toContain('até 10 de março de 2027.');
    button('Sair da conta').click();
    expect(logout).toHaveBeenCalled();
    expect(navigate).toHaveBeenCalledWith('/entrar');
  });

  it('confirms the choice before sending it', async () => {
    expect(button('Confirmar escolha').disabled).toBe(true);
    element.querySelector<HTMLElement>('.candidate')!.click();
    await fixture.whenStable();
    button('Confirmar escolha').click();
    const request = http.expectOne({ method: 'POST', url: '/api/v1/me/active-habit' });
    expect(request.request.body).toEqual({ habitId: 'a' });
    request.flush(null);
    expect(navigate).toHaveBeenCalledWith('/hoje');
  });
});
