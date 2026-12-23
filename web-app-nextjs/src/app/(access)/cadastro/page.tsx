import type { Metadata } from "next";
import { RegisterForm } from "@/features/auth/RegisterForm";

export const metadata: Metadata = { title: "Criar conta | Pequenos Passos" };

export default function RegisterPage() {
  return <RegisterForm />;
}
