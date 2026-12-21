import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { FormControl } from '@angular/forms';

import { emailValidators } from '../access-code';
import { ResendCode, ResendPurpose } from './resend-code';

describe('ResendCode', () => {
  async function render(purpose: ResendPurpose, email = 'pessoa@example.com') {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const fixture = TestBed.createComponent(ResendCode);
    const control = new FormControl(email, { nonNullable: true, validators: emailValidators });
    fixture.componentRef.setInput('email', control);
    fixture.componentRef.setInput('purpose', purpose);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const click = async () => { element.querySelector('button')!.click(); await fixture.whenStable(); };
    return { fixture, control, element, click, http: TestBed.inject(HttpTestingController) };
  }

  it.each([
    ['email-confirmation', '/api/v1/auth/email-confirmations'],
    ['password-reset', '/api/v1/auth/password-resets'],
  ] as const)('asks for a new %s e-mail and explains the wait', async (purpose, url) => {
    const { fixture, element, click, http } = await render(purpose, 'pessoa@example.com');
    await click();
    expect(element.querySelector('button')!.disabled).toBe(true);
    const request = http.expectOne(url);
    expect(request.request.body).toEqual({ email: 'pessoa@example.com' });
    request.flush(null, { status: 204, statusText: 'No Content' });
    await fixture.whenStable();
    expect(element.querySelector('[role="status"]')?.textContent).toContain('começa em 30 segundos');
    expect(element.querySelector('button')!.disabled).toBe(false);
  });

  it('does not call the API with an invalid e-mail and marks the field', async () => {
    const { control, click, http } = await render('password-reset', 'pessoa');
    await click();
    expect(control.touched).toBe(true);
    http.verify();
  });

  it('shows the failure returned by the API and allows trying again', async () => {
    const { fixture, element, click, http } = await render('password-reset');
    await click();
    http.expectOne('/api/v1/auth/password-resets').flush({ detail: 'Muitas solicitações.' }, { status: 429, statusText: 'Too Many Requests' });
    await fixture.whenStable();
    expect(element.querySelector('[role="alert"]')?.textContent).toContain('Muitas solicitações.');
    expect(element.querySelector('button')!.disabled).toBe(false);
  });
});
