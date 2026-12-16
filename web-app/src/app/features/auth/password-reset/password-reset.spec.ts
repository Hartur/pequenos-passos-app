import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';

import { PasswordReset } from './password-reset';

describe('PasswordReset', () => {
  let component: PasswordReset;
  let fixture: ComponentFixture<PasswordReset>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PasswordReset],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: { get: () => 'reset-token' } } } }],
    }).compileComponents();

    fixture = TestBed.createComponent(PasswordReset);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('submits the reset token and new password', () => {
    component.form.controls.password.setValue('SufficientPass123');
    component.form.controls.confirmation.setValue('SufficientPass123');
    component.submit();
    const http = TestBed.inject(HttpTestingController);
    const request = http.expectOne('/api/v1/auth/password-resets/confirm');
    expect(request.request.body).toEqual({ token: 'reset-token', newPassword: 'SufficientPass123' });
    request.flush(null);
    expect(component.done()).toBe(true);
    http.verify();
  });
});
