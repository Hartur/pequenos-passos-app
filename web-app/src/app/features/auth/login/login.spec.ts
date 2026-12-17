import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { Login } from './login';

describe('Login', () => {
  async function render() {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const fixture = TestBed.createComponent(Login);
    await fixture.whenStable();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('shows no field errors before the first submission', async () => {
    const { element } = await render();
    expect(element.querySelector('[role="alert"]')).toBeNull();
    expect(element.querySelector('#email')?.getAttribute('aria-invalid')).toBe('false');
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
});
