import type { AnchorHTMLAttributes, ReactNode } from "react";
import { vi } from "vitest";

/**
 * Substitutos de `next/navigation` e `next/link` para testes de componentes, que rodam sem o roteador
 * do Next.js. Use com `vi.mock("next/navigation", () => navigationModule)` e
 * `vi.mock("next/link", () => linkModule)`.
 */
export const navigation = {
  pathname: "/",
  search: "",
  replace: vi.fn<(path: string) => void>(),
  push: vi.fn<(path: string) => void>(),
  reset(pathname = "/", search = ""): void {
    navigation.pathname = pathname;
    navigation.search = search;
    navigation.replace.mockReset();
    navigation.push.mockReset();
    window.history.replaceState(null, "", `${pathname}${search}`);
  },
};

const router = { replace: (path: string) => navigation.replace(path), push: (path: string) => navigation.push(path) };

export const navigationModule = {
  useRouter: () => router,
  usePathname: () => navigation.pathname,
  useSearchParams: () => new URLSearchParams(navigation.search),
  redirect: vi.fn(),
};

function MockLink({ href, children, ...props }: AnchorHTMLAttributes<HTMLAnchorElement> & { href: string; children: ReactNode }) {
  return (
    <a href={href} {...props}>
      {children}
    </a>
  );
}

export const linkModule = { default: MockLink };
