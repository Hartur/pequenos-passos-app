import { AppShell } from "@/shared/app-shell/AppShell";

/** Telas com a navegação principal. */
export default function ShellLayout({ children }: { children: React.ReactNode }) {
  return <AppShell>{children}</AppShell>;
}
