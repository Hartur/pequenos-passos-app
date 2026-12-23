import { TermsPage } from "@/features/legal/TermsPage";

export { metadata } from "@/features/legal/TermsPage";

/** Pública e sem guarda: quem já tem conta também pode reler os termos. Aberta em nova aba pelo cadastro. */
export default function TermsRoute() {
  return (
    <main>
      <TermsPage />
    </main>
  );
}
