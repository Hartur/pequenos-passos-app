import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, signal } from '@angular/core';
import { Observable, catchError, finalize, map, of, shareReplay, tap } from 'rxjs';

export interface SessionResponse { accessToken: string; accessTokenExpiresAt: string; refreshToken: string | null; }

@Injectable({ providedIn: 'root' })
export class Auth {
  readonly apiBaseUrl = '/api/v1';
  readonly accessToken = signal<string | null>(null);
  private refreshRequest?: Observable<boolean>;

  constructor(private readonly http: HttpClient) {}

  register(payload: { email: string; password: string; displayName: string; timezone: string }): Observable<void> {
    return this.http.post<SessionResponse>(`${this.apiBaseUrl}/auth/register`, { ...payload, clientType: 'WEB' })
      .pipe(tap(s => this.accessToken.set(s.accessToken)), map(() => void 0));
  }

  login(payload: { email: string; password: string }): Observable<void> {
    return this.http.post<SessionResponse>(`${this.apiBaseUrl}/auth/login`, { ...payload, clientType: 'WEB' })
      .pipe(tap(s => this.accessToken.set(s.accessToken)), map(() => void 0));
  }

  refresh(): Observable<boolean> {
    if (!this.refreshRequest) {
      this.refreshRequest = this.http.post<SessionResponse>(`${this.apiBaseUrl}/auth/refresh`, null, {
        headers: new HttpHeaders({ 'X-Refresh-Request': 'true' }), withCredentials: true,
      }).pipe(tap(s => this.accessToken.set(s.accessToken)), map(() => true), catchError(() => { this.clear(); return of(false); }), finalize(() => this.refreshRequest = undefined), shareReplay(1));
    }
    return this.refreshRequest;
  }

  logout(): Observable<void> {
    return this.http.post<void>(`${this.apiBaseUrl}/auth/logout`, null, {
      headers: new HttpHeaders({ 'X-Refresh-Request': 'true' }), withCredentials: true,
    }).pipe(finalize(() => this.clear()));
  }

  clear(): void { this.accessToken.set(null); }
}
