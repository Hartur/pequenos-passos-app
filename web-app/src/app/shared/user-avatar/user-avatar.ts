import { Component, computed, input } from '@angular/core';
import { initialsOf } from '../initials';

/** Avatar decorativo com as iniciais; quem usa fornece o nome acessível. */
@Component({
  selector: 'app-user-avatar',
  template: `
    @if (initials()) {
      {{ initials() }}
    } @else {
      <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="8" r="4" /><path d="M4 21c1-4 4-6 8-6s7 2 8 6" /></svg>
    }
  `,
  styles: `
    :host { display: grid; flex-shrink: 0; width: 40px; height: 40px; place-items: center; border-radius: 50%; color: var(--pp-primary); background: var(--pp-sage-light); font-size: var(--pp-font-size-label); font-weight: 700; }
    svg { width: 20px; height: 20px; fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linecap: round; stroke-linejoin: round; }
  `,
  host: { 'aria-hidden': 'true' },
})
export class UserAvatar {
  readonly name = input<string | null>(null);
  protected readonly initials = computed(() => initialsOf(this.name()));
}
