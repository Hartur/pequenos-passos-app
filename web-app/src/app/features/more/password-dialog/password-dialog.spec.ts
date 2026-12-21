import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MatDialogRef } from '@angular/material/dialog';
import { vi } from 'vitest';

import { PasswordDialog } from './password-dialog';

describe('PasswordDialog', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<PasswordDialog>;
  let element: HTMLElement;
  const close = vi.fn();

  beforeEach(async () => {
    close.mockClear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: MatDialogRef, useValue: { close } }],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PasswordDialog);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  });

  async function submit(current: string, next: string, confirmation = next) {
    const inputs = element.querySelectorAll('input');
    [current, next, confirmation].forEach((value, index) => {
      inputs[index].value = value;
      inputs[index].dispatchEvent(new Event('input'));
    });
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
  }

  it('hides what is typed', () => {
    expect([...element.querySelectorAll('input')].map((input) => input.type)).toEqual(['password', 'password', 'password']);
  });

  it('shows the current password on its own and the new password together with its repetition', async () => {
    const types = () => [...element.querySelectorAll('input')].map((input) => input.type);
    const toggles = element.querySelectorAll<HTMLButtonElement>('app-password-toggle button');
    toggles[0].click();
    await fixture.whenStable();
    expect(types()).toEqual(['text', 'password', 'password']);
    toggles[2].click();
    await fixture.whenStable();
    expect(types()).toEqual(['text', 'text', 'text']);
    toggles[1].click();
    await fixture.whenStable();
    expect(types()).toEqual(['text', 'password', 'password']);
  });

  it('does not send a short or unconfirmed password', async () => {
    await submit('atual', 'curta');
    await submit('atual', 'senha-bem-longa', 'outra-senha-longa');
    http.expectNone('/api/v1/me/password');
    expect(element.textContent).toContain('As senhas não são iguais.');
  });

  it('keeps the dialog open when the current password is wrong', async () => {
    await submit('errada', 'senha-bem-longa');
    http.expectOne('/api/v1/me/password').flush({ code: 'INVALID_CREDENTIALS' }, { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();
    expect(element.querySelector('[role="alert"]')?.textContent).toContain('A senha atual não confere.');
    expect(close).not.toHaveBeenCalled();
  });

  it('closes after the password changes', async () => {
    await submit('atual', 'senha-bem-longa');
    const request = http.expectOne('/api/v1/me/password');
    expect(request.request.body).toEqual({ currentPassword: 'atual', newPassword: 'senha-bem-longa' });
    request.flush(null);
    expect(close).toHaveBeenCalledWith(true);
  });
});
