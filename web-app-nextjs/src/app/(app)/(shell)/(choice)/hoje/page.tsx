import type { Metadata } from "next";
import { TodayPage } from "@/features/today/TodayPage";

// Só aparece depois de a sessão em memória ser recuperada no navegador (RequireAuth), então não há
// interface para pré-renderizar e validar como navegação instantânea.
export const instant = false;

export const metadata: Metadata = { title: "Hoje | Pequenos Passos" };

export default function Page() {
  return <TodayPage />;
}
