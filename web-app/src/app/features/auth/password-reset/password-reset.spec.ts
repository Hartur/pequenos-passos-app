import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { PasswordReset } from './password-reset';

describe('PasswordReset', () => {
  async function render(url = '/redefinir-senha?email=pessoa%40example.com&code=01234') {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'redefinir-senha', component: PasswordReset }])],
    });
    const harness = await RouterTestingHarness.create();
    await TestBed.inject(Router).navigateByUrl(url);
    await harness.fixture.whenStable();
    const component = harness.fixture.debugElement.query(d => d.componentInstance instanceof PasswordReset).componentInstance as PasswordReset;
    return { harness, component, element: harness.routeNativeElement as HTMLElement, http: TestBed.inject(HttpTestingController) };
  }

  it('should create', async () => {
    const { component } = await render();
    expect(component).toBeTruthy();
  });

  it('prefills the e-mail and code from the link', async () => {
    const { component } = await render();
    expect(component.form.controls.email.value).toBe('pessoa@example.com');
    expect(component.form.controls.code.value).toBe('01234');
  });

  it('starts empty without a link and lets the person type the code', async () => {
    const { component, element } = await render('/redefinir-senha');
    expect(component.form.controls.email.value).toBe('');
    expect(component.form.controls.code.value).toBe('');
    expect(element.querySelector('#code')).not.toBeNull();
    expect(element.querySelector('[role="alert"]')).toBeNull();
  });

  it('does not submit a code without five digits', async () => {
    const { component, http } = await render('/redefinir-senha?email=pessoa%40example.com&code=0123');
    component.form.controls.password.setValue('SufficientPass123');
    component.form.controls.confirmation.setValue('SufficientPass123');
    component.submit();
    http.verify();
  });

  it('offers a new code when the code is rejected', async () => {
    const { harness, component, element, http } = await render();
    component.form.controls.password.setValue('SufficientPass123');
    component.form.controls.confirmation.setValue('SufficientPass123');
    component.submit();
    http.expectOne('/api/v1/auth/password-resets/confirm').flush(null, { status: 400, statusText: 'Bad Request' });
    await harness.fixture.whenStable();
    expect(element.querySelector('.form-error')?.textContent).toContain('Solicite uma nova recuperação');
    expect(element.querySelector('a[href="/recuperar-senha"]')).not.toBeNull();
  });

  it('shows the detail returned by the API', async () => {
    const { harness, component, element, http } = await render();
    component.form.controls.password.setValue('SufficientPass123');
    component.form.controls.confirmation.setValue('SufficientPass123');
    component.submit();
    http.expectOne('/api/v1/auth/password-resets/confirm').flush(
      { code: 'INVALID_PASSWORD_RESET_CODE', detail: 'Código inválido ou expirado.' }, { status: 400, statusText: 'Bad Request' });
    await harness.fixture.whenStable();
    expect(element.querySelector('.form-error')?.textContent).toContain('Código inválido ou expirado.');
  });

  it('shows and hides the new password and its confirmation together', async () => {
    const { harness, element } = await render();
    const types = () => [element.querySelector<HTMLInputElement>('#password')!.type, element.querySelector<HTMLInputElement>('#confirmation')!.type];
    const toggles = element.querySelectorAll<HTMLButtonElement>('app-password-toggle button');
    expect(toggles.length).toBe(2);
    expect(types()).toEqual(['password', 'password']);
    toggles[1].click();
    await harness.fixture.whenStable();
    expect(types()).toEqual(['text', 'text']);
    expect([...toggles].map(t => t.getAttribute('aria-label'))).toEqual(['Ocultar senhas', 'Ocultar senhas']);
    toggles[0].click();
    await harness.fixture.whenStable();
    expect(types()).toEqual(['password', 'password']);
  });

  it('submits the e-mail, code and new password', async () => {
    const { component, http } = await render();
    component.form.controls.password.setValue('SufficientPass123');
    component.form.controls.confirmation.setValue('SufficientPass123');
    component.submit();
    const request = http.expectOne('/api/v1/auth/password-resets/confirm');
    expect(request.request.body).toEqual({ email: 'pessoa@example.com', code: '01234', newPassword: 'SufficientPass123' });
    request.flush(null);
    expect(component.done()).toBe(true);
    http.verify();
  });
});
