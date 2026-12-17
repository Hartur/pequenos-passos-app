import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { FeatureApi } from '../../features/feature-api.service';
import { Auth } from '../auth/auth';
import { AccountSummary } from './account-summary';

describe('AccountSummary', () => {
  let service: AccountSummary;
  let auth: Auth;
  let http: HttpTestingController;

  const profile = (displayName: string | null) => ({ id: '1', email: 'ana@example.com', displayName, timezone: 'America/Recife' });
  const planInfo = (plan: 'FREE' | 'PREMIUM') => ({ plan, limits: {}, usage: { activeHabits: 0, dailyLogs: 0 } });

  function answer(displayName: string | null, plan: 'FREE' | 'PREMIUM') {
    http.expectOne('/api/v1/me').flush(profile(displayName));
    http.expectOne('/api/v1/me/plan').flush(planInfo(plan));
  }

  function signIn() {
    auth.accessToken.set('token');
    TestBed.tick();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(AccountSummary);
    auth = TestBed.inject(Auth);
    http = TestBed.inject(HttpTestingController);
    TestBed.tick();
  });

  afterEach(() => http.verify());

  it('does not request anything while signed out', () => {
    http.expectNone('/api/v1/me');
  });

  it('loads name and plan after signing in, and not again when the token is renewed', () => {
    signIn();
    expect(service.nameLabel()).toBe('Carregando…');
    answer('Ana Souza', 'FREE');
    expect(service.nameLabel()).toBe('Ana Souza');
    expect(service.planLabel()).toBe('Plano Gratuito');

    auth.accessToken.set('renewed');
    TestBed.tick();
    http.expectNone('/api/v1/me');
  });

  it('reloads when the profile or the plan changes', () => {
    signIn();
    answer('Ana Souza', 'FREE');
    const api = TestBed.inject(FeatureApi);

    api.subscribe().subscribe();
    http.expectOne('/api/v1/me/subscription').flush({});
    answer('Ana Souza', 'PREMIUM');
    expect(service.planLabel()).toBe('Plano Premium');

    api.updateProfile('Ana Lima', 'America/Recife').subscribe();
    http.expectOne({ method: 'PUT', url: '/api/v1/me' }).flush(profile('Ana Lima'));
    answer('Ana Lima', 'PREMIUM');
    expect(service.name()).toBe('Ana Lima');
  });

  it('clears the data on sign out and ignores a pending answer', () => {
    signIn();
    const pendingProfile = http.expectOne('/api/v1/me');
    const pendingPlan = http.expectOne('/api/v1/me/plan');

    auth.clear();
    TestBed.tick();

    expect(pendingProfile.cancelled).toBe(true);
    expect(pendingPlan.cancelled).toBe(true);
    expect(service.name()).toBeNull();
  });

  it('reports unavailable data when loading fails', () => {
    signIn();
    http.expectOne('/api/v1/me').flush(null, { status: 500, statusText: 'Error' });
    http.expectOne('/api/v1/me/plan').flush(null, { status: 500, statusText: 'Error' });
    expect(service.nameLabel()).toBe('Conta indisponível');
    expect(service.planLabel()).toBe('Plano indisponível');
  });
});
