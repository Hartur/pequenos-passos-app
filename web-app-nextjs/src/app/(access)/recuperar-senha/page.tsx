import type { Metadata } from "next";
import { PasswordResetRequestForm } from "@/features/auth/PasswordResetRequestForm";

export const metadata: Metadata = { title: "Recuperar senha | Pequenos Passos" };

export default function PasswordResetRequestPage() {
  return <PasswordResetRequestForm />;
}
