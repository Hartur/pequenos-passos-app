import { TestBed } from '@angular/core/testing';
import { Component, signal } from '@angular/core';
import { provideRouter, Router } from '@angular/router';

import { routes } from '../../app.routes';
import { AccountSummary } from '../../core/account/account-summary';
import { WindowSize, WindowSizeClass } from '../layout/window-size';
import { AppShell } from './app-shell';

@Component({ template: '' })
class BlankPage {}

describe('AppShell', () => {
  const size = signal<WindowSizeClass>('expanded');
  const longName = 'José Robscleiton Da Silva Oliveira Santos';

  async function render(url: string, windowSize: WindowSizeClass = 'expanded') {
    size.set(windowSize);
    TestBed.configureTestingModule({
      providers: [
        // Caminhos e dados reais das rotas, sem os componentes e guardas.
        provideRouter(routes.filter((route) => !route.redirectTo).map(({ path, data }) => ({ path, data, component: BlankPage }))),
        { provide: WindowSize, useValue: { current: size } },
        { provide: AccountSummary, useValue: { name: signal(longName), nameLabel: signal(longName), planLabel: signal('Plano Premium') } },
      ],
    });
    const fixture = TestBed.createComponent(AppShell);
    await TestBed.inject(Router).navigateByUrl(url);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  for (const url of ['/entrar', '/cadastro', '/confirmar-email?email=pessoa%40example.com&code=01234', '/recuperar-senha', '/redefinir-senha?email=pessoa%40example.com&code=01234', '/escolher-habito']) {
    it(`hides the navigation on ${url}`, async () => {
      const element = await render(url);
      expect(element.querySelector('nav')).toBeNull();
      expect(element.querySelector('.account')).toBeNull();
    });
  }

  for (const url of ['/entrar', '/cadastro', '/confirmar-email?email=pessoa%40example.com&code=01234', '/recuperar-senha', '/redefinir-senha?email=pessoa%40example.com&code=01234']) {
    it(`lets ${url} use the whole window`, async () => {
      const element = await render(url);
      expect(element.querySelector('.app-frame')?.classList).toContain('full-bleed');
    });
  }

  for (const url of ['/hoje', '/escolher-habito']) {
    it(`keeps the content margins on ${url}`, async () => {
      const element = await render(url);
      expect(element.querySelector('.app-frame')?.classList).not.toContain('full-bleed');
    });
  }

  it('shows the side menu with the current destination and the account', async () => {
    const element = await render('/habitos/123');
    const links = Array.from(element.querySelectorAll('nav a'));
    expect(links.map((link) => link.textContent?.trim())).toEqual(['Hoje', 'Hábitos', 'Registros', 'Mais']);
    expect(element.querySelector('[aria-current="page"]')?.textContent?.trim()).toBe('Hábitos');
    expect(element.querySelector('.account-name')?.textContent).toBe(longName);
    expect(element.querySelector('.account-plan')?.textContent).toBe('Plano Premium');
    expect(element.querySelector('app-user-avatar')?.textContent?.trim()).toBe('JS');
  });

  it('shows a rail without the account between 600 and 1239 px', async () => {
    const element = await render('/hoje', 'medium');
    expect(element.querySelectorAll('.side-nav .nav-item').length).toBe(4);
    expect(element.querySelector('.account')).toBeNull();
    expect(element.querySelector('.bottom-nav')).toBeNull();
  });

  it('shows the product name, the avatar link and the bottom bar on phones', async () => {
    const element = await render('/hoje', 'compact');
    expect(element.querySelector('.side-nav')).toBeNull();
    expect(element.querySelector('.mobile-header')?.textContent).toContain('Pequenos Passos');
    expect(element.querySelector('.avatar-link')?.getAttribute('href')).toBe('/mais');
    expect(element.querySelector('.bottom-nav [aria-current="page"]')?.textContent?.trim()).toBe('Hoje');
  });
});
