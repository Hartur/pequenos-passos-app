import { AccessLayout } from "@/features/auth/AccessLayout";

/** Telas de acesso: sem a navegação, com o painel da marca ao lado do formulário. */
export default function AccessGroupLayout({ children }: { children: React.ReactNode }) {
  return <AccessLayout>{children}</AccessLayout>;
}
