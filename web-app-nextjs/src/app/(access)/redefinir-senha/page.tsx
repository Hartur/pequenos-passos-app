import type { Metadata } from "next";
import { Suspense } from "react";
import { PasswordResetForm } from "@/features/auth/PasswordResetForm";

export const metadata: Metadata = { title: "Criar nova senha | Pequenos Passos" };

// O formulário lê `email` e `code` da query string, que só existe no navegador.
export default function PasswordResetPage() {
  return (
    <Suspense>
      <PasswordResetForm />
    </Suspense>
  );
}
