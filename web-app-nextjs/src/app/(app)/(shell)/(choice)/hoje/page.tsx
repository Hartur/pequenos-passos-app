import type { Metadata } from "next";
import { PagePlaceholder } from "@/shared/page-placeholder/PagePlaceholder";

export const metadata: Metadata = { title: "Hoje | Pequenos Passos" };

export default function TodayPage() {
  return <PagePlaceholder title="Hoje" />;
}
