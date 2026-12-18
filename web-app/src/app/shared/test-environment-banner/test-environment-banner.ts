import { Component, signal } from '@angular/core';

/**
 * Aviso temporário de ambiente de testes, em forma de notificação flutuante.
 * Pode ser fechado e volta a aparecer sempre que a página é carregada (o fechamento não é salvo).
 *
 * Para remover: apague esta pasta e tire `<app-test-environment-banner />` e o import de `app.html`/`app.ts`
 * (e o teste correspondente em `app.spec.ts`).
 */
@Component({
  selector: 'app-test-environment-banner',
  template: `
    @if (visible()) {
      <section class="notice" role="status" aria-labelledby="test-environment-title">
        <div class="text">
          <p id="test-environment-title" class="title">Versão de testes</p>
          <p>Esta versão serve apenas para testes. Todos os dados podem ser removidos a qualquer momento, sem aviso.</p>
        </div>
        <button type="button" class="close" aria-label="Fechar aviso de versão de testes" (click)="visible.set(false)">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18" /></svg>
        </button>
      </section>
    }
  `,
  styles: `
    .notice { position: fixed; top: 16px; left: 50%; z-index: 30; display: flex; width: min(520px, calc(100vw - 32px)); align-items: flex-start; gap: 12px; padding: 16px 16px 16px 20px; border: 1px solid var(--pp-partial-icon); border-radius: var(--pp-radius-card); color: var(--pp-notice-text); background: var(--pp-notice); box-shadow: 0 8px 24px rgba(31, 42, 34, .18); transform: translateX(-50%); }
    .text { flex: 1; min-width: 0; }
    p { margin: 0; font-size: var(--pp-font-size-body); line-height: 1.4; }
    .title { margin-bottom: 4px; font: 600 1.25rem/1.3 var(--pp-font-title); }
    .close { display: flex; width: 44px; height: 44px; flex-shrink: 0; align-items: center; justify-content: center; border: 0; border-radius: 50%; color: var(--pp-notice-text); background: transparent; cursor: pointer; }
    .close:hover { background: rgba(92, 67, 11, .08); }
    .close:focus-visible { outline: 2px solid var(--pp-focus); outline-offset: 2px; }
    .close svg { width: 18px; height: 18px; fill: none; stroke: currentColor; stroke-width: 2; stroke-linecap: round; }
  `,
})
export class TestEnvironmentBanner {
  protected readonly visible = signal(true);
}
