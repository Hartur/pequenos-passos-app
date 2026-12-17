import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { Auth } from '../../core/auth/auth';
import { ExportTracker } from './export-tracker';

describe('ExportTracker', () => {
  it('forgets the request when the person signs out', () => {
    const accessToken = signal<string | null>('token');
    TestBed.configureTestingModule({ providers: [{ provide: Auth, useValue: { accessToken } }] });
    const tracker = TestBed.inject(ExportTracker);
    tracker.request.set({ id: 'a', status: 'PENDING' });
    TestBed.tick();
    expect(tracker.request()).not.toBeNull();

    accessToken.set(null);
    TestBed.tick();
    expect(tracker.request()).toBeNull();
  });
});
