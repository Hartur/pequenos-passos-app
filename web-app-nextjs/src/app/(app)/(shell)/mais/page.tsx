import type { Metadata } from "next";
import { PagePlaceholder } from "@/shared/page-placeholder/PagePlaceholder";

export const metadata: Metadata = { title: "Mais | Pequenos Passos" };

export default function MorePage() {
  return <PagePlaceholder title="Mais" />;
}
