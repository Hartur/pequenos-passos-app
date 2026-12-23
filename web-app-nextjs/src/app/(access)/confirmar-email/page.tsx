import type { Metadata } from "next";
import { Suspense } from "react";
import { EmailConfirmationForm } from "@/features/auth/EmailConfirmationForm";

export const metadata: Metadata = { title: "Confirmar e-mail | Pequenos Passos" };

// O formulário lê `email` e `code` da query string, que só existe no navegador.
export default function EmailConfirmationPage() {
  return (
    <Suspense>
      <EmailConfirmationForm />
    </Suspense>
  );
}
