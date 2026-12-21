import { TestBed } from '@angular/core/testing';

import { PasswordToggle } from './password-toggle';

describe('PasswordToggle', () => {
  async function render(label?: string) {
    const fixture = TestBed.createComponent(PasswordToggle);
    fixture.componentRef.setInput('controls', 'password confirmation');
    if (label) fixture.componentRef.setInput('label', label);
    await fixture.whenStable();
    return { fixture, button: (fixture.nativeElement as HTMLElement).querySelector('button')! };
  }

  it('starts hidden and offers to show the password', async () => {
    const { fixture, button } = await render();
    expect(fixture.componentInstance.visible()).toBe(false);
    expect(button.textContent?.trim()).toBe('Mostrar');
    expect(button.getAttribute('aria-label')).toBe('Mostrar senha');
    expect(button.getAttribute('aria-controls')).toBe('password confirmation');
    expect(button.type).toBe('button');
  });

  it('switches between showing and hiding on each click', async () => {
    const { fixture, button } = await render('senhas');
    button.click();
    await fixture.whenStable();
    expect(fixture.componentInstance.visible()).toBe(true);
    expect(button.textContent?.trim()).toBe('Ocultar');
    expect(button.getAttribute('aria-label')).toBe('Ocultar senhas');
    button.click();
    await fixture.whenStable();
    expect(fixture.componentInstance.visible()).toBe(false);
  });
});
