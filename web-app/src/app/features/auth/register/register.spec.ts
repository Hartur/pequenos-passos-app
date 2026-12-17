import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { Register } from './register';

describe('Register', () => {
  async function render() {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const fixture = TestBed.createComponent(Register);
    await fixture.whenStable();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('explains the invalid fields on submission, without calling the API', async () => {
    const { fixture, element } = await render();
    expect(element.querySelector('[role="alert"]')).toBeNull();
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(element.querySelectorAll('[role="alert"]').length).toBe(3);
    expect(element.querySelector('#password')?.getAttribute('aria-describedby')).toBe('password-error');
    TestBed.inject(HttpTestingController).verify();
  });

  it('warns about the e-mail confirmation after creating the account', async () => {
    const { fixture, element } = await render();
    fixture.componentInstance.form.setValue({ displayName: 'Pessoa', email: 'pessoa@example.com', password: 'SufficientPass123' });
    fixture.componentInstance.submit();
    TestBed.inject(HttpTestingController).expectOne('/api/v1/auth/register').flush(null);
    await fixture.whenStable();
    expect(element.querySelector('[role="status"]')?.textContent).toContain('Confirme seu e-mail antes de entrar.');
  });
});
