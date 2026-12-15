import { Component, computed, inject, signal } from '@angular/core';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';

@Component({
  selector: 'app-app-shell',
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './app-shell.html',
  styleUrl: './app-shell.scss',
})
export class AppShell {
  private readonly router = inject(Router);
  private readonly currentUrl = signal(this.router.url);
  protected readonly isAccessPage = computed(() => /^\/(entrar|cadastro|recuperar-senha|confirmar-email)/.test(this.currentUrl()));
  protected readonly navItems = [
    { label: 'Hoje', path: '/hoje', icon: 'today' },
    { label: 'Hábitos', path: '/habitos', icon: 'habits' },
    { label: 'Registros', path: '/registros', icon: 'records' },
    { label: 'Mais', path: '/mais', icon: 'more' },
  ];

  constructor() {
    this.router.events.pipe(filter((event) => event instanceof NavigationEnd)).subscribe((event) => {
      this.currentUrl.set((event as NavigationEnd).urlAfterRedirects);
    });
  }
}
