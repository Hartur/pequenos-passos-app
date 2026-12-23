import type { Metadata } from "next";
// Fontes servidas pela própria aplicação: nenhuma requisição a terceiros, e a CSP continua `font-src 'self'`.
import "@fontsource-variable/fraunces/opsz.css";
import "@fontsource-variable/dm-sans/opsz.css";
import "./globals.css";
import { AppProviders } from "@/client/auth/AppProviders";
import { TestEnvironmentBanner } from "@/shared/test-environment-banner/TestEnvironmentBanner";

export const metadata: Metadata = {
  title: "Pequenos Passos",
  description: "Acompanhe pequenas ações e construa hábitos com consistência.",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="pt-BR">
      <body>
        <TestEnvironmentBanner />
        <AppProviders>{children}</AppProviders>
      </body>
    </html>
  );
}
