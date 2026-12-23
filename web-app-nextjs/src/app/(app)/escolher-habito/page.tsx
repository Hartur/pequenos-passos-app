import type { Metadata } from "next";
import { ActiveHabitPage as ActiveHabitScreen } from "@/features/subscription/ActiveHabitPage";
import styles from "./page.module.css";

// Só aparece depois de a sessão em memória ser recuperada no navegador (RequireAuth), então não há
// interface para pré-renderizar e validar como navegação instantânea.
export const instant = false;

export const metadata: Metadata = { title: "Escolha o hábito | Pequenos Passos" };

/** Escolha obrigatória do hábito ativo: sem a navegação, mas com as margens do conteúdo. */
export default function ActiveHabitPage() {
  return (
    <main className={styles.content}>
      <ActiveHabitScreen />
    </main>
  );
}
