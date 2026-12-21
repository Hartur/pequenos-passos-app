import { Location } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';

import { Login } from './login';

describe('Login', () => {
  async function render() {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'confirmar-email', children: [] }])] });
    const fixture = TestBed.createComponent(Login);
    await fixture.whenStable();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('shows no field errors before the first submission', async () => {
    const { element } = await render();
    expect(element.querySelector('[role="alert"]')).toBeNull();
    expect(element.querySelector('#email')?.getAttribute('aria-invalid')).toBe('false');
  });

  it('shows and hides the password', async () => {
    const { fixture, element } = await render();
    const input = element.querySelector<HTMLInputElement>('#password')!;
    expect(input.type).toBe('password');
    element.querySelector<HTMLButtonElement>('app-password-toggle button')!.click();
    await fixture.whenStable();
    expect(input.type).toBe('text');
  });

  it('explains the invalid fields on submission, without calling the API', async () => {
    const { fixture, element } = await render();
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(element.querySelector('#email')?.getAttribute('aria-describedby')).toBe('email-error');
    expect(element.querySelector('#email-error')?.getAttribute('role')).toBe('alert');
    expect(element.querySelector('#password-error')?.textContent).toBe('Informe sua senha.');
    TestBed.inject(HttpTestingController).verify();
  });

  it('offers the e-mail confirmation when the account is not confirmed', async () => {
    const { fixture, element } = await render();
    fixture.componentInstance.form.setValue({ email: 'pessoa@example.com', password: 'SufficientPass123' });
    fixture.componentInstance.submit();
    TestBed.inject(HttpTestingController).expectOne('/api/v1/auth/login').flush(
      { code: 'EMAIL_NOT_CONFIRMED', detail: 'Confirme seu e-mail antes de entrar.' }, { status: 403, statusText: 'Forbidden' });
    await fixture.whenStable();
    expect(element.querySelector('.form-error')?.textContent).toContain('Confirme seu e-mail antes de entrar.');
    const link = element.querySelector<HTMLAnchorElement>('a[href="/confirmar-email"]')!;
    expect(link).not.toBeNull();
    link.click();
    await fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/confirmar-email');
    expect((TestBed.inject(Location).getState() as { email?: string }).email).toBe('pessoa@example.com');
  });

  it('does not offer the e-mail confirmation for other refusals', async () => {
    const { fixture, element } = await render();
    fixture.componentInstance.form.setValue({ email: 'pessoa@example.com', password: 'WrongPass12345' });
    fixture.componentInstance.submit();
    TestBed.inject(HttpTestingController).expectOne('/api/v1/auth/login').flush(
      { code: 'INVALID_CREDENTIALS', detail: 'E-mail ou senha incorretos.' }, { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();
    expect(element.querySelector('a[href="/confirmar-email"]')).toBeNull();
  });
});
