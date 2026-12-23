import type { Metadata } from "next";
import { HabitDetailRoute } from "@/features/habits/HabitDetailRoute";

// Só aparece depois de a sessão em memória ser recuperada no navegador (RequireAuth), então não há
// interface para pré-renderizar e validar como navegação instantânea.
export const instant = false;

export const metadata: Metadata = { title: "Hábito | Pequenos Passos" };

/** Detalhes e histórico de um hábito. O id é lido no navegador e só serve para achar o hábito da conta. */
export default function Page() {
  return <HabitDetailRoute />;
}
