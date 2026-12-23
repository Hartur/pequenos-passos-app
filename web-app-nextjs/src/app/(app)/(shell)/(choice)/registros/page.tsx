import type { Metadata } from "next";
import { RecordsPage } from "@/features/records/RecordsPage";

// Só aparece depois de a sessão em memória ser recuperada no navegador (RequireAuth), então não há
// interface para pré-renderizar e validar como navegação instantânea.
export const instant = false;

export const metadata: Metadata = { title: "Registros | Pequenos Passos" };

export default function Page() {
  return <RecordsPage />;
}
