import type { Metadata } from "next";
import { PagePlaceholder } from "@/shared/page-placeholder/PagePlaceholder";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "Escolha o hábito | Pequenos Passos" };

/** Escolha obrigatória do hábito ativo: sem a navegação, mas com as margens do conteúdo. */
export default function ActiveHabitPage() {
  return (
    <main className={styles.content}>
      <PagePlaceholder title="Escolha o hábito que continua ativo" />
    </main>
  );
}
