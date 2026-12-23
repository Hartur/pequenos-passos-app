/** Iniciais do primeiro e do último nome; vazio quando não há nome. */
export function initialsOf(name: string | null | undefined): string {
  const words = (name ?? "").trim().split(/\s+/).filter(Boolean);
  if (!words.length) return "";
  const picked = words.length > 1 ? [words[0], words[words.length - 1]] : [words[0]];
  return picked
    .map((word) => Array.from(word)[0])
    .join("")
    .toLocaleUpperCase("pt-BR");
}
