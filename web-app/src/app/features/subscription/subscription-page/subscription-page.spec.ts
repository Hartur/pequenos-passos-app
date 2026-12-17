import { ComponentFixture, TestBed } from '@angular/core/testing';
import { registerLocaleData } from '@angular/common';
import localePtBr from '@angular/common/locales/pt';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';

import type { Subscription } from '../../feature-api.service';
import { SubscriptionPage } from './subscription-page';

registerLocaleData(localePtBr, 'pt-BR');

describe('SubscriptionPage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<SubscriptionPage>;
  let element: HTMLElement;
  let confirmed: boolean;
  const open = vi.fn(() => ({ afterClosed: () => of(confirmed), close: () => undefined }));
  const free: Subscription = { status: '', paymentSimulated: true, hiddenHabitCount: 0 };
  const active: Subscription = { status: 'ACTIVE', periodEndAt: '2027-01-16T12:00:00Z', cancelAtPeriodEnd: false, paymentSimulated: true, hiddenHabitCount: 0 };

  async function answer(plan: 'FREE' | 'PREMIUM', subscription: Subscription, pending = false) {
    http.expectOne('/api/v1/me/subscription').flush(subscription);
    http.expectOne('/api/v1/me/plan').flush({ plan, limits: plan === 'FREE' ? { activeHabits: 1, dailyLogsPerHabit: 1 } : { activeHabits: 30, dailyLogsPerHabit: 5 }, usage: {} });
    http.expectOne('/api/v1/me/active-habit').flush({ pending, candidates: [] });
    await fixture.whenStable();
  }

  async function render(plan: 'FREE' | 'PREMIUM', subscription: Subscription, pending = false) {
    open.mockClear();
    confirmed = true;
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: MatDialog, useValue: { open } }],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(SubscriptionPage);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    await answer(plan, subscription, pending);
  }

  const text = () => element.textContent!.replace(/\s+/g, ' ');
  const click = async (label: string) => {
    [...element.querySelectorAll('button')].find((item) => item.textContent?.trim() === label)!.click();
    await fixture.whenStable();
  };

  it('states the simulated payment before any confirmation and asks for no card data', async () => {
    await render('FREE', free);
    expect(text()).toContain('nenhuma cobrança é feita');
    expect(text()).toContain('Até 30 hábitos ativos');
    expect(text()).not.toMatch(/ilimitad|R\$|lembrete|backup/i);
    expect(element.querySelector('input')).toBeNull();
    expect(open).not.toHaveBeenCalled();
  });

  it('does nothing when the confirmation is dismissed', async () => {
    await render('FREE', free);
    confirmed = false;
    await click('Assinar Premium');
    expect(open).toHaveBeenCalledWith(expect.anything(), expect.objectContaining({ data: expect.objectContaining({ message: expect.stringContaining('simulado') }) }));
    http.expectNone({ method: 'POST', url: '/api/v1/me/subscription' });
  });

  it('subscribes and updates plan and limits in place', async () => {
    await render('FREE', { ...free, status: 'EXPIRED', hiddenHabitCount: 2, removalAt: '2027-03-10T12:00:00Z' });
    expect(text()).toContain('2 hábitos guardados até 10 de março de 2027.');
    await click('Assinar Premium');
    http.expectOne({ method: 'POST', url: '/api/v1/me/subscription' }).flush(active);
    await answer('PREMIUM', active);
    expect(text()).toContain('Você está no plano Premium.');
    expect(text()).toContain('Válida até 16 de janeiro de 2027');
    expect(text()).toContain('voltaram como arquivados');
  });

  it('sends the person back to the app when the choice was pending', async () => {
    await render('FREE', { ...free, status: 'EXPIRED' }, true);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    await click('Assinar Premium');
    http.expectOne({ method: 'POST', url: '/api/v1/me/subscription' }).flush(active);
    expect(navigate).toHaveBeenCalledWith('/hoje');
    await answer('PREMIUM', active);
  });

  it('cancels and undoes the cancellation', async () => {
    const canceled = { ...active, status: 'CANCELED', cancelAtPeriodEnd: true };
    await render('PREMIUM', active);
    await click('Cancelar assinatura');
    http.expectOne('/api/v1/me/subscription/cancel').flush(canceled);
    await answer('PREMIUM', canceled);
    expect(text()).toContain('Cancelada. O Premium vale até 16 de janeiro de 2027.');

    await click('Desfazer cancelamento');
    http.expectOne('/api/v1/me/subscription/resume').flush(active);
    await answer('PREMIUM', active);
    expect(text()).toContain('Cancelamento desfeito.');
  });

  it('reloads and explains a refusal', async () => {
    await render('PREMIUM', active);
    await click('Cancelar assinatura');
    http.expectOne('/api/v1/me/subscription/cancel').flush({ code: 'SUBSCRIPTION_PERIOD_ENDED' }, { status: 409, statusText: 'Conflict' });
    await answer('FREE', { ...free, status: 'EXPIRED' });
    expect(element.querySelector('[role="alert"]')?.textContent).toContain('já terminou');
  });
});
