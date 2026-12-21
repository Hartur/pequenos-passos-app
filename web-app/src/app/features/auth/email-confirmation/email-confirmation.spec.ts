import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { EmailConfirmation } from './email-confirmation';

describe('EmailConfirmation', () => {
  async function render(url: string, state?: Record<string, unknown>) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'confirmar-email', component: EmailConfirmation }])],
    });
    const harness = await RouterTestingHarness.create();
    await TestBed.inject(Router).navigateByUrl(url, { state });
    await harness.fixture.whenStable();
    const component = harness.fixture.debugElement.query(d => d.componentInstance instanceof EmailConfirmation).componentInstance as EmailConfirmation;
    return { harness, component, element: harness.routeNativeElement as HTMLElement, http: TestBed.inject(HttpTestingController) };
  }

  it('prefills the e-mail and code from the link', async () => {
    const { component, element } = await render('/confirmar-email?email=pessoa%2Bteste%40example.com&code=01234');
    expect(component.form.getRawValue()).toEqual({ email: 'pessoa+teste@example.com', code: '01234' });
    const code = element.querySelector<HTMLInputElement>('#code')!;
    expect(code.value).toBe('01234');
    expect(code.getAttribute('inputmode')).toBe('numeric');
    expect(code.getAttribute('autocomplete')).toBe('one-time-code');
    expect(code.getAttribute('maxlength')).toBe('5');
  });

  it('starts empty without a link and does not complain about a missing token', async () => {
    const { component, element } = await render('/confirmar-email');
    expect(component.form.getRawValue()).toEqual({ email: '', code: '' });
    expect(element.querySelector('[role="alert"]')).toBeNull();
  });

  it('prefills the e-mail from the navigation state', async () => {
    const { component } = await render('/confirmar-email', { email: 'pessoa@example.com' });
    expect(component.form.getRawValue()).toEqual({ email: 'pessoa@example.com', code: '' });
  });

  it('accepts only five digits, keeping leading zeros', async () => {
    const { component } = await render('/confirmar-email');
    const code = component.form.controls.code;
    for (const invalid of ['', '1234', '123456', '12a45', ' 1234']) {
      code.setValue(invalid);
      expect(code.valid).toBe(false);
    }
    code.setValue('01234');
    expect(code.valid).toBe(true);
  });

  it('prefills a malformed code from the link and marks it invalid on submission', async () => {
    const { component } = await render('/confirmar-email?email=pessoa%40example.com&code=0123');
    expect(component.form.controls.code.value).toBe('0123');
    expect(component.form.controls.code.valid).toBe(false);
  });

  it('explains invalid fields without calling the API', async () => {
    const { harness, component, element, http } = await render('/confirmar-email?email=pessoa%40example.com&code=12');
    component.confirm();
    await harness.fixture.whenStable();
    expect(element.querySelector('#code-error')?.textContent).toContain('5 números');
    expect(element.querySelector('#code')?.getAttribute('aria-describedby')).toBe('code-error');
    http.verify();
  });

  it('sends the e-mail and code and shows the success', async () => {
    const { harness, component, element, http } = await render('/confirmar-email?email=pessoa%40example.com&code=01234');
    component.confirm();
    const request = http.expectOne('/api/v1/auth/email-confirmations/confirm');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ email: 'pessoa@example.com', code: '01234' });
    request.flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    expect(element.querySelector('[role="status"]')?.textContent).toContain('E-mail confirmado');
    expect(element.querySelector('a[href="/entrar"]')).not.toBeNull();
  });

  it('shows the detail returned by the API when the code is rejected', async () => {
    const { harness, component, element, http } = await render('/confirmar-email?email=pessoa%40example.com&code=99999');
    component.confirm();
    http.expectOne('/api/v1/auth/email-confirmations/confirm').flush(
      { code: 'INVALID_EMAIL_CONFIRMATION_CODE', detail: 'Código inválido ou expirado.' },
      { status: 400, statusText: 'Bad Request' });
    await harness.fixture.whenStable();
    expect(element.querySelector('.form-error')?.textContent).toContain('Código inválido ou expirado.');
    expect(component.done()).toBe(false);
  });

  it('resends the code to the informed e-mail with a neutral message', async () => {
    const { harness, component, element, http } = await render('/confirmar-email', { email: 'pessoa@example.com' });
    component.resend();
    const request = http.expectOne('/api/v1/auth/email-confirmations');
    expect(request.request.body).toEqual({ email: 'pessoa@example.com' });
    request.flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    expect(element.querySelector('.form-status')?.textContent).toContain('Se houver uma conta pendente para este e-mail, um novo código chegará em instantes.');
  });

  it('asks for a valid e-mail before resending', async () => {
    const { harness, component, element, http } = await render('/confirmar-email');
    component.resend();
    await harness.fixture.whenStable();
    expect(element.querySelector('#email-error')).not.toBeNull();
    expect(element.querySelector('#code-error')).toBeNull();
    http.verify();
  });
});
