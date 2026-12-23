import type { Metadata } from "next";
import { PagePlaceholder } from "@/shared/page-placeholder/PagePlaceholder";

// Só aparece depois de a sessão em memória ser recuperada no navegador (RequireAuth), então não há
// interface para pré-renderizar e validar como navegação instantânea.
export const instant = false;

export const metadata: Metadata = { title: "Mais | Pequenos Passos" };

export default function MorePage() {
  return <PagePlaceholder title="Mais" />;
}
