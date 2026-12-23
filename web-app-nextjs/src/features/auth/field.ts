/** Atributos de acessibilidade de um campo: inválido e ligado à mensagem de erro, quando há erro visível. */
export function fieldErrorProps(id: string, showError: boolean) {
  return {
    "aria-invalid": showError,
    "aria-describedby": showError ? `${id}-error` : undefined,
  } as const;
}
