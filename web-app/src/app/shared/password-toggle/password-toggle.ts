import { Component, input, model } from '@angular/core';

/**
 * Botão "Mostrar"/"Ocultar" de um campo de senha. Campos que devem mudar juntos (senha e confirmação)
 * compartilham o mesmo estado por `[(visible)]` e listam seus ids em `controls`.
 */
@Component({
  selector: 'app-password-toggle',
  template: `
    <button type="button" [attr.aria-controls]="controls()" [attr.aria-label]="(visible() ? 'Ocultar ' : 'Mostrar ') + label()"
      (click)="visible.set(!visible())">{{ visible() ? 'Ocultar' : 'Mostrar' }}</button>
  `,
  styles: `
    :host { display: inline-flex; }
    button { min-width: 44px; min-height: 44px; padding: 0 10px; border: 0; border-radius: var(--pp-radius-field); background: transparent; color: var(--pp-primary); font: inherit; font-size: var(--pp-font-size-label); font-weight: 500; cursor: pointer; }
    button:hover { background: var(--pp-sage-light); }
    button:focus-visible { outline: 2px solid var(--pp-primary); outline-offset: 2px; }
  `,
})
export class PasswordToggle {
  readonly visible = model(false);
  /** Ids dos campos controlados, separados por espaço. */
  readonly controls = input.required<string>();
  /** Complemento do nome acessível: "senha" ou "senhas". */
  readonly label = input('senha');
}
