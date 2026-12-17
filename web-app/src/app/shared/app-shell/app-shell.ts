import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRouteSnapshot, NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { AccountSummary } from '../../core/account/account-summary';
import { BrandLogo } from '../brand-logo/brand-logo';
import { WindowSize } from '../layout/window-size';
import { NavIcon, NavIconName } from '../nav-icon/nav-icon';
import { UserAvatar } from '../user-avatar/user-avatar';

@Component({
  selector: 'app-app-shell',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, BrandLogo, NavIcon, UserAvatar],
  templateUrl: './app-shell.html',
  styleUrl: './app-shell.scss',
})
export class AppShell {
  private readonly router = inject(Router);
  protected readonly account = inject(AccountSummary);
  protected readonly windowSize = inject(WindowSize).current;

  private readonly navigationEnd = this.router.events.pipe(filter((event) => event instanceof NavigationEnd));

  // Oculta até a primeira navegação terminar, para não piscar nas telas de acesso.
  protected readonly showNavigation = toSignal(
    this.navigationEnd.pipe(map(() => !hasRouteFlag(this.router.routerState.snapshot.root, 'hideNavigation'))),
    { initialValue: false },
  );
  protected readonly fullBleed = toSignal(
    this.navigationEnd.pipe(map(() => hasRouteFlag(this.router.routerState.snapshot.root, 'fullBleed'))),
    { initialValue: false },
  );

  protected readonly navItems: ReadonlyArray<{ label: string; path: string; icon: NavIconName }> = [
    { label: 'Hoje', path: '/hoje', icon: 'today' },
    { label: 'Hábitos', path: '/habitos', icon: 'habits' },
    { label: 'Registros', path: '/registros', icon: 'records' },
    { label: 'Mais', path: '/mais', icon: 'more' },
  ];
}

function hasRouteFlag(route: ActivatedRouteSnapshot, flag: 'hideNavigation' | 'fullBleed'): boolean {
  return !!route.data[flag] || (!!route.firstChild && hasRouteFlag(route.firstChild, flag));
}
