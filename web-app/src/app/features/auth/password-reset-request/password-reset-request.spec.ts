import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { PasswordResetRequest } from './password-reset-request';

describe('PasswordResetRequest', () => {
  let component: PasswordResetRequest;
  let fixture: ComponentFixture<PasswordResetRequest>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PasswordResetRequest],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();

    fixture = TestBed.createComponent(PasswordResetRequest);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('requests a reset and shows neutral confirmation', () => {
    component.form.controls.email.setValue('pessoa@example.com');
    component.submit();
    const http = TestBed.inject(HttpTestingController);
    const request = http.expectOne('/api/v1/auth/password-resets');
    expect(request.request.body).toEqual({ email: 'pessoa@example.com' });
    request.flush(null);
    expect(component.sent()).toBe(true);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('[role="status"]')?.textContent).toContain('código de 5 números');
    http.verify();
  });
});
