import { ActiveHabitChoiceGate } from "@/client/auth/ActiveHabitChoiceGate";

/**
 * Hoje, Hábitos e Registros exigem a escolha do hábito ativo quando ela está pendente.
 * É um template, e não um layout, para que a verificação rode a cada navegação, como a guarda do Angular.
 * Mais e Assinatura ficam fora, para que a pessoa possa assinar, pedir os dados e sair.
 */
export default function ActiveHabitChoiceTemplate({ children }: { children: React.ReactNode }) {
  return <ActiveHabitChoiceGate>{children}</ActiveHabitChoiceGate>;
}
