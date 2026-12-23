import type { Metadata } from "next";
import { PagePlaceholder } from "@/shared/page-placeholder/PagePlaceholder";

// Só aparece depois de a sessão em memória ser recuperada no navegador (RequireAuth), então não há
// interface para pré-renderizar e validar como navegação instantânea.
export const instant = false;

export const metadata: Metadata = { title: "Hábito | Pequenos Passos" };

/** Detalhes e histórico de um hábito. O id é lido no cliente quando a tela for portada (F5b). */
export default function HabitDetailPage() {
  return <PagePlaceholder title="Hábito" />;
}
