import { Component, computed, input } from '@angular/core';

/** Barra decorativa de 8 px; a quantidade deve aparecer em texto ao lado. */
@Component({
  selector: 'app-progress-bar',
  template: `<div class="fill" [class.complete]="percent() >= 100" [style.width.%]="percent()"></div>`,
  styles: `
    :host { display: block; height: 8px; overflow: hidden; border-radius: var(--pp-radius-bar); background: var(--pp-surface-secondary); }
    .fill { height: 100%; border-radius: var(--pp-radius-bar); background: var(--pp-partial); }
    // O contorno dá à barra parcial o contraste que o mostarda sozinho não tem.
    .fill:not(.complete):not([style*='width: 0%']) { box-shadow: inset 0 0 0 1px var(--pp-partial-text); }
    .fill.complete { background: var(--pp-done); }
  `,
  host: { 'aria-hidden': 'true' },
})
export class ProgressBar {
  readonly value = input.required<number>();
  readonly max = input.required<number>();
  protected readonly percent = computed(() => {
    const max = this.max();
    return max > 0 ? Math.min(100, Math.max(0, Math.round((this.value() / max) * 100))) : 0;
  });
}
