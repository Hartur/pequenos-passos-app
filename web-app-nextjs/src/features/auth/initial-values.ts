"use client";

import { useSearchParams } from "next/navigation";
import { useState } from "react";
import { getHandoffEmail } from "./email-handoff";

/**
 * E-mail e código que chegam pelo link do e-mail (query string) ou, para o e-mail, da tela anterior
 * (`setHandoffEmail`). Nada é guardado no navegador. Lê a query string, então o componente que usa
 * este hook fica dentro de um `<Suspense>`.
 */
export function useInitialAccessCodeValues(): { email: string; code: string } {
  const query = useSearchParams();
  const [initial] = useState(() => ({ email: query.get("email") ?? getHandoffEmail(), code: query.get("code") ?? "" }));
  return initial;
}
