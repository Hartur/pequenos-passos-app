import { Component, computed, input } from '@angular/core';

export type CategoryKind = 'reading' | 'exercise' | 'study' | 'other';

/** A categoria é texto livre; só as três desenhadas na identidade visual têm ícone próprio. */
export function categoryKind(category: string | null | undefined): CategoryKind {
  const name = (category ?? '').normalize('NFD').replace(/\p{Diacritic}/gu, '').trim().toLowerCase();
  if (name === 'leitura') return 'reading';
  if (name === 'exercicio') return 'exercise';
  return name === 'estudo' ? 'study' : 'other';
}

/** Quadro decorativo de 44 px; o nome da categoria deve aparecer em texto ao lado. */
@Component({
  selector: 'app-category-icon',
  template: `
    <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      @switch (kind()) {
        @case ('reading') { <path d="M3 5h6a3 3 0 0 1 3 3v12a2 2 0 0 0-2-2H3zM21 5h-6a3 3 0 0 0-3 3v12a2 2 0 0 1 2-2h7z" /> }
        @case ('exercise') { <path d="M6 7v10M18 7v10M3 10v4M21 10v4M6 12h12" /> }
        @case ('study') { <path d="M4 20h4L19 9l-4-4L4 16zM14 6l4 4" /> }
        @default { <path d="M12 3l2.6 5.6 6 .7-4.5 4.1 1.2 6L12 16.4 6.7 19.4l1.2-6L3.4 9.3l6-.7z" /> }
      }
    </svg>
  `,
  styles: `
    :host { display: inline-flex; flex-shrink: 0; width: 44px; height: 44px; align-items: center; justify-content: center; border-radius: var(--pp-radius-field); background: var(--pp-surface-secondary); color: var(--pp-text-label); }
    :host([data-kind='reading']) { background: var(--pp-category-reading); color: var(--pp-category-reading-ink); }
    :host([data-kind='exercise']) { background: var(--pp-category-exercise); color: var(--pp-category-exercise-ink); }
    :host([data-kind='study']) { background: var(--pp-category-study); color: var(--pp-category-study-ink); }
    svg { width: 22px; height: 22px; fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linecap: round; stroke-linejoin: round; }
  `,
  host: { '[attr.data-kind]': 'kind()' },
})
export class CategoryIcon {
  readonly category = input<string | null | undefined>();
  protected readonly kind = computed(() => categoryKind(this.category()));
}
