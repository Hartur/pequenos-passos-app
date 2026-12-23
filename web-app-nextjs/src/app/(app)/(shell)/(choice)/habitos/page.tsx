import type { Metadata } from "next";
import { Suspense } from "react";
import { HabitsPage } from "@/features/habits/HabitsPage";

// Só aparece depois de a sessão em memória ser recuperada no navegador (RequireAuth), então não há
// interface para pré-renderizar e validar como navegação instantânea.
export const instant = false;

export const metadata: Metadata = { title: "Hábitos | Pequenos Passos" };

export default function Page() {
  // `?novo` e `?editar` são lidos no navegador (useSearchParams).
  return (
    <Suspense>
      <HabitsPage />
    </Suspense>
  );
}
