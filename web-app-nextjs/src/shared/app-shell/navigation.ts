import type { NavIconName } from "../nav-icon/NavIcon";

export interface NavItem {
  label: string;
  path: string;
  icon: NavIconName;
}

/** Os quatro destinos da navegação principal, na ordem do desenho. */
export const NAV_ITEMS: readonly NavItem[] = [
  { label: "Hoje", path: "/hoje", icon: "today" },
  { label: "Hábitos", path: "/habitos", icon: "habits" },
  { label: "Registros", path: "/registros", icon: "records" },
  { label: "Mais", path: "/mais", icon: "more" },
];

/** O destino fica ativo na própria rota e nas rotas abaixo dela (`/habitos/123` ativa Hábitos). */
export function isNavItemActive(pathname: string | null, path: string): boolean {
  return pathname !== null && (pathname === path || pathname.startsWith(`${path}/`));
}
