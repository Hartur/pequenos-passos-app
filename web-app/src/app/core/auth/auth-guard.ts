import { CanActivateFn } from '@angular/router';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { Auth } from './auth';
import { map } from 'rxjs';

export const authGuard: CanActivateFn = (route, state) => {
  const auth = inject(Auth);
  const router = inject(Router);
  if (auth.accessToken()) return true;
  return auth.refresh().pipe(map(ok => ok ? true : router.createUrlTree(['/entrar'], { queryParams: { returnUrl: state.url } })));
};
