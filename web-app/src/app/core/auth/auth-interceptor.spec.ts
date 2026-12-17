import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router } from '@angular/router';

import { authInterceptor } from './auth-interceptor';

describe('authInterceptor', () => {
  it('goes to the habit choice screen when the API requires it', () => {
    const visited: string[] = [];
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: Router, useValue: { navigateByUrl: (url: string) => visited.push(url) } },
      ],
    });
    let failed = false;
    TestBed.inject(HttpClient).get('/api/v1/habits').subscribe({ error: () => (failed = true) });
    TestBed.inject(HttpTestingController).expectOne('/api/v1/habits')
      .flush({ code: 'ACTIVE_HABIT_CHOICE_REQUIRED' }, { status: 409, statusText: 'Conflict' });

    expect(visited).toEqual(['/escolher-habito']);
    expect(failed).toBe(true);
  });
});
