export type CategoryKind = "reading" | "exercise" | "study" | "other";

/** A categoria é texto livre; só as três desenhadas na identidade visual têm ícone próprio. */
export function categoryKind(category: string | null | undefined): CategoryKind {
  const name = (category ?? "")
    .normalize("NFD")
    .replace(/\p{Diacritic}/gu, "")
    .trim()
    .toLowerCase();
  if (name === "leitura") return "reading";
  if (name === "exercicio") return "exercise";
  return name === "estudo" ? "study" : "other";
}
