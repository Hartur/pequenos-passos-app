import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';
import { FeatureApi } from '../../features/feature-api.service';

export const activeHabitChoiceGuard: CanActivateFn = (_route, state) => {
  const api = inject(FeatureApi);
  const router = inject(Router);
  if (state.url.startsWith('/escolher-habito')) return true;
  return api.activeHabitChoice().pipe(
    map((choice) => choice.pending ? router.createUrlTree(['/escolher-habito']) : true),
    catchError(() => of(true)),
  );
};
