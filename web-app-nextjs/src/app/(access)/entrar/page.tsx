import type { Metadata } from "next";
import { LoginForm } from "@/features/auth/LoginForm";

export const metadata: Metadata = { title: "Entrar | Pequenos Passos" };

export default function LoginPage() {
  return <LoginForm />;
}
