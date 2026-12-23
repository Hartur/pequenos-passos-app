"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { NavIcon } from "../nav-icon/NavIcon";
import { NAV_ITEMS, isNavItemActive } from "./navigation";

/** Links dos quatro destinos. `pathname` nulo desenha os links sem destaque (pré-renderização). */
export function NavLinks({ pathname, itemClassName, activeClassName }: { pathname: string | null; itemClassName: string; activeClassName: string }) {
  return NAV_ITEMS.map((item) => {
    const active = isNavItemActive(pathname, item.path);
    return (
      <Link
        key={item.path}
        href={item.path}
        className={active ? `${itemClassName} ${activeClassName}` : itemClassName}
        aria-current={active ? "page" : undefined}
      >
        <NavIcon name={item.icon} />
        <span>{item.label}</span>
      </Link>
    );
  });
}

/** Links com o destino atual destacado. Lê a rota, então fica dentro de um `<Suspense>`. */
export function CurrentNavLinks(props: { itemClassName: string; activeClassName: string }) {
  return <NavLinks pathname={usePathname()} {...props} />;
}
