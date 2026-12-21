import { Location } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';

import { TERMS_VERSION } from '../../legal/terms-version';
import { Register } from './register';

describe('Register', () => {
  async function render() {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'confirmar-email', children: [] }])] });
    const fixture = TestBed.createComponent(Register);
    await fixture.whenStable();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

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
    expect(element.querySelector('[role="alert"]')).toBeNull();
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(element.querySelectorAll('[role="alert"]').length).toBe(4);
    expect(element.querySelector('#acceptTerms')?.getAttribute('aria-invalid')).toBe('true');
    expect(element.querySelector('#acceptTerms')?.getAttribute('aria-describedby')).toBe('acceptTerms-error');
    expect(element.querySelector('#password')?.getAttribute('aria-describedby')).toBe('password-error');
    TestBed.inject(HttpTestingController).verify();
  });

  it('does not create the account until the terms are accepted', async () => {
    const { fixture, element } = await render();
    fixture.componentInstance.form.patchValue({ displayName: 'Pessoa', email: 'pessoa@example.com', password: 'SufficientPass123' });
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(element.querySelector('#acceptTerms-error')?.textContent).toContain('aceite os Termos de Uso');
    expect(element.querySelectorAll('[role="alert"]').length).toBe(1);
    TestBed.inject(HttpTestingController).verify();

    element.querySelector<HTMLInputElement>('#acceptTerms')!.click();
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(element.querySelector('#acceptTerms-error')).toBeNull();
    TestBed.inject(HttpTestingController).expectOne('/api/v1/auth/register').flush(null);
  });

  it('links to the terms in a new tab, so the filled form is kept', async () => {
    const { element } = await render();
    const link = element.querySelector<HTMLAnchorElement>('label[for="acceptTerms"] a')!;
    expect(link.getAttribute('href')).toBe('/termos');
    expect(link.target).toBe('_blank');
    expect(link.rel).toContain('noopener');
  });

  it('warns about the e-mail confirmation after creating the account', async () => {
    const { fixture, element } = await render();
    fixture.componentInstance.form.setValue({ displayName: 'Pessoa', email: 'pessoa@example.com', password: 'SufficientPass123', acceptTerms: true });
    fixture.componentInstance.submit();
    const request = TestBed.inject(HttpTestingController).expectOne('/api/v1/auth/register');
    expect(request.request.body).toEqual(expect.objectContaining({ displayName: 'Pessoa', email: 'pessoa@example.com', acceptedTermsVersion: TERMS_VERSION }));
    expect(request.request.body).not.toHaveProperty('acceptTerms');
    request.flush(null);
    await fixture.whenStable();
    expect(element.querySelector('[role="status"]')?.textContent).toContain('código de 5 números');
    expect(element.querySelector('[role="status"]')?.textContent).toContain('Confirme seu e-mail antes de entrar.');
    const link = element.querySelector<HTMLAnchorElement>('a[href="/confirmar-email"]')!;
    expect(link).not.toBeNull();
    link.click();
    await fixture.whenStable();
    const router = TestBed.inject(Router);
    expect(router.url).toBe('/confirmar-email');
    expect((TestBed.inject(Location).getState() as { email?: string }).email).toBe('pessoa@example.com');
  });
});
