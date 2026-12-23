/** Destino padrão depois de entrar. */
export const DEFAULT_SIGNED_IN_PATH = "/hoje";
export const LOGIN_PATH = "/entrar";

/** Telas de acesso: voltar para elas depois de entrar criaria um ciclo. */
const ACCESS_PATHS = ["/entrar", "/cadastro", "/confirmar-email", "/recuperar-senha", "/redefinir-senha"];

const MAX_LENGTH = 2048;
// Base fictícia, só para interpretar o caminho; nunca é usada como destino.
const PARSE_ORIGIN = "https://pequenos-passos.invalid";

function isAccessPath(pathname: string): boolean {
  return ACCESS_PATHS.some((path) => pathname === path || pathname.startsWith(`${path}/`));
}

/**
 * Caminho interno seguro para voltar depois de entrar, ou `null`. Aceita apenas caminhos que começam
 * com `/`, sem `//` nem `/\` (que o navegador interpreta como outro domínio), sem barras invertidas,
 * espaços ou caracteres de controle (o navegador descarta tabulações e quebras de linha, e `/\t/x`
 * viraria `//x`). Telas de acesso não são aceitas, para não criar ciclos.
 */
export function safeReturnPath(value: string | null | undefined): string | null {
  if (typeof value !== "string" || value.length === 0 || value.length > MAX_LENGTH) return null;
  if (!value.startsWith("/") || value.startsWith("//")) return null;
  // Barra invertida, espaços (inclusive Unicode) e caracteres de controle.
  if (/[\\\s\p{Cc}]/u.test(value)) return null;
  let url: URL;
  try {
    url = new URL(value, PARSE_ORIGIN);
  } catch {
    return null;
  }
  if (url.origin !== PARSE_ORIGIN || isAccessPath(url.pathname)) return null;
  return `${url.pathname}${url.search}${url.hash}`;
}

/** Destino depois de entrar: o `returnUrl` validado ou a tela Hoje. */
export function returnPathOrDefault(value: string | null | undefined): string {
  return safeReturnPath(value) ?? DEFAULT_SIGNED_IN_PATH;
}

/** Endereço da tela Entrar que volta para `currentPath` depois do login, quando ele é seguro. */
export function loginPathFor(currentPath: string | null | undefined): string {
  const returnPath = safeReturnPath(currentPath);
  return returnPath ? `${LOGIN_PATH}?${new URLSearchParams({ returnUrl: returnPath })}` : LOGIN_PATH;
}
