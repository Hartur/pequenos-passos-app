import type { Metadata } from "next";
import { SubscriptionPage as SubscriptionScreen } from "@/features/subscription/SubscriptionPage";

// Só aparece depois de a sessão em memória ser recuperada no navegador (RequireAuth), então não há
// interface para pré-renderizar e validar como navegação instantânea.
export const instant = false;

export const metadata: Metadata = { title: "Assinatura | Pequenos Passos" };

export default function SubscriptionPage() {
  return <SubscriptionScreen />;
}
