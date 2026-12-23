import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "Pequenos Passos",
  description: "Acompanhe pequenas ações e construa hábitos com consistência.",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="pt-BR">
      <body>{children}</body>
    </html>
  );
}
