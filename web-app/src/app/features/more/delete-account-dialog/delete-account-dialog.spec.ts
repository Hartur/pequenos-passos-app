import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MatDialogRef } from '@angular/material/dialog';
import { vi } from 'vitest';

import { DeleteAccountDialog } from './delete-account-dialog';

describe('DeleteAccountDialog', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<DeleteAccountDialog>;
  let element: HTMLElement;
  const close = vi.fn();

  beforeEach(async () => {
    close.mockClear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: MatDialogRef, useValue: { close } }],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(DeleteAccountDialog);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  });

  async function submit(password: string) {
    const input = element.querySelector('input')!;
    input.value = password;
    input.dispatchEvent(new Event('input'));
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
  }

  it('requires the password, in a password field', async () => {
    expect(element.querySelector('input')!.type).toBe('password');
    await submit('');
    http.expectNone('/api/v1/me');
  });

  it('shows and hides the password', async () => {
    element.querySelector<HTMLButtonElement>('app-password-toggle button')!.click();
    await fixture.whenStable();
    expect(element.querySelector('input')!.type).toBe('text');
  });

  it('deletes the account and closes', async () => {
    await submit('minha-senha');
    const request = http.expectOne({ method: 'DELETE', url: '/api/v1/me' });
    expect(request.request.body).toEqual({ password: 'minha-senha' });
    request.flush(null);
    expect(close).toHaveBeenCalledWith(true);
  });
});
