import { Injectable, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { BreakpointObserver } from '@angular/cdk/layout';
import { map } from 'rxjs';

/** compact: até 599 px; medium: 600 a 1.239 px; expanded: a partir de 1.240 px. */
export type WindowSizeClass = 'compact' | 'medium' | 'expanded';

const COMPACT = '(max-width: 599.98px)';
const EXPANDED = '(min-width: 1240px)';

@Injectable({ providedIn: 'root' })
export class WindowSize {
  private readonly breakpoints = inject(BreakpointObserver);

  readonly current = toSignal(
    this.breakpoints.observe([COMPACT, EXPANDED]).pipe(
      map(({ breakpoints }): WindowSizeClass => {
        if (breakpoints[COMPACT]) return 'compact';
        return breakpoints[EXPANDED] ? 'expanded' : 'medium';
      }),
    ),
    { requireSync: true },
  );
}
