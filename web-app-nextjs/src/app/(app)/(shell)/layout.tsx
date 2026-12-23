import { AppShell } from "@/shared/app-shell/AppShell";

// Só aparece depois de a sessão em memória ser recuperada no navegador (RequireAuth), então não há
// interface para pré-renderizar e validar como navegação instantânea.
export const instant = false;

/** Telas com a navegação principal. */
export default function ShellLayout({ children }: { children: React.ReactNode }) {
  return <AppShell>{children}</AppShell>;
}
