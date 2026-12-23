"use client";

import { useLayoutEffect, useRef } from "react";

/**
 * Executa `reset` quando a tela é ocultada. Com o `cacheComponents`, o App Router não desmonta as rotas
 * visitadas: oculta-as num `<Activity>` e, ao voltar, mostra o mesmo estado de antes. Isso preserva o
 * contexto (rascunhos, filtros), mas não deve trazer de volta confirmações antigas, botões presos em
 * "enviando" nem senhas digitadas. A limpeza do `useLayoutEffect` roda quando o `<Activity>` oculta a
 * tela, como recomenda o guia "Preserving UI state" do Next.js.
 */
export function useResetOnHide(reset: () => void): void {
  const latest = useRef(reset);
  useLayoutEffect(() => {
    latest.current = reset;
  });

  useLayoutEffect(() => () => latest.current(), []);
}
