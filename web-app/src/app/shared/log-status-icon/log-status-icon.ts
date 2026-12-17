import { Component, input } from '@angular/core';

import { RecordState } from '../record-state';

/** Uma forma por estado, para não depender só de cor. Decorativo: o texto vem ao lado. */
@Component({
  selector: 'app-log-status-icon',
  template: `
    <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      @switch (state()) {
        @case ('done') { <path d="M5 12.5l4.5 4.5L19 7.5" /> }
        @case ('partial') { <circle cx="12" cy="12" r="8" /><path class="fill" d="M12 4a8 8 0 0 0 0 16z" /> }
        @case ('not-done') { <path d="M7 7l10 10M17 7L7 17" /> }
        @case ('none') { <path d="M7 12h10" /> }
      }
    </svg>
  `,
  styles: `
    :host { display: inline-flex; flex-shrink: 0; width: 14px; height: 14px; }
    svg { width: 100%; height: 100%; fill: none; stroke: currentColor; stroke-width: 2.6; stroke-linecap: round; stroke-linejoin: round; }
    .fill { fill: currentColor; }
  `,
  host: { '[attr.data-state]': 'state()' },
})
export class LogStatusIcon {
  readonly state = input.required<RecordState>();
}
