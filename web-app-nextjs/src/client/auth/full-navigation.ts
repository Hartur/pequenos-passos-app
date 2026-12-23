/**
 * Leva a um caminho interno com uma carga completa da página. Usado ao perder a sessão: descarta o token
 * em memória, as rotas que o App Router guarda ocultas no `<Activity>` (com os dados e formulários da
 * conta anterior) e o restante do estado do navegador, como faz a web Angular ao recriar as telas.
 * Só aceita caminhos internos, para não virar um redirecionamento aberto.
 */
export function reloadAt(path: string): void {
  if (!path.startsWith("/") || path.startsWith("//") || path.includes("\\")) {
    throw new Error("A navegação completa só aceita caminhos internos.");
  }
  window.location.replace(path);
}
