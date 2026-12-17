import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, switchMap, throwError } from 'rxjs';
import { Auth } from './auth';

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(Auth);
  const router = inject(Router);
  const token = auth.accessToken();
  const isApiRequest = req.url.startsWith(auth.apiBaseUrl);
  const isSessionRequest = /\/auth\/(login|register|refresh|logout)$/.test(req.url);
  const apiRequest = isApiRequest
    ? req.clone({ withCredentials: true, setHeaders: token && !isSessionRequest ? { Authorization: `Bearer ${token}` } : {} })
    : req;
  const response = next(apiRequest).pipe(catchError((error: unknown) => {
    if (!(error instanceof HttpErrorResponse) || error.status !== 401 || !isApiRequest || isSessionRequest) {
      return throwError(() => error);
    }
    return auth.refresh().pipe(
      switchMap((refreshed) => refreshed
        ? next(apiRequest.clone({ setHeaders: { Authorization: `Bearer ${auth.accessToken()}` } }))
        : throwError(() => error)),
    );
  }));
  // O plano pode mudar com a página aberta: a escolha do hábito passa a ser obrigatória.
  return response.pipe(catchError((error: unknown) => {
    if (error instanceof HttpErrorResponse && error.status === 409 && error.error?.code === 'ACTIVE_HABIT_CHOICE_REQUIRED') {
      void router.navigateByUrl('/escolher-habito');
    }
    return throwError(() => error);
  }));
};
