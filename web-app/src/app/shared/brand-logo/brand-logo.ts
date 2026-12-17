import { Component, input } from '@angular/core';

/** Logotipo de duas pegadas do desenho. Decorativo: o nome acompanha em texto ou rótulo. */
@Component({
  selector: 'app-brand-logo',
  template: `
    <svg [attr.width]="size()" [attr.height]="size()" viewBox="0 0 100 100" aria-hidden="true" focusable="false">
      <rect class="background" width="100" height="100" rx="24" />
      <g class="step" transform="translate(36 66) rotate(-14)">
        <ellipse rx="8" ry="13" /><circle cx="-5" cy="-18" r="3" /><circle cx="1" cy="-20" r="2.6" /><circle cx="6" cy="-18" r="2.2" />
      </g>
      <g class="next-step" transform="translate(64 40) rotate(14)">
        <ellipse rx="8" ry="13" /><circle cx="-6" cy="-18" r="2.2" /><circle cx="-1" cy="-20" r="2.6" /><circle cx="5" cy="-18" r="3" />
      </g>
    </svg>
  `,
  styles: `
    :host { display: inline-flex; flex-shrink: 0; }
    .background { fill: var(--pp-sage); }
    .step { fill: var(--pp-background); }
    .next-step { fill: var(--pp-terracotta); }
  `,
})
export class BrandLogo {
  readonly size = input(36);
}
