"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { useApi } from "./AppProviders";

/**
 * Guarda das telas de hábitos e registros (porte do `activeHabitChoiceGuard` do Angular): com a escolha
 * do hábito pendente (`GET /me/active-habit`), leva à tela de escolha. Uma falha na consulta não bloqueia
 * a tela; a API continua recusando com `409 ACTIVE_HABIT_CHOICE_REQUIRED`, que também leva à escolha.
 */
export function ActiveHabitChoiceGate({ children }: { children: ReactNode }) {
  const api = useApi();
  const router = useRouter();
  const [allowed, setAllowed] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    api
      .activeHabitChoice(controller.signal)
      .then((choice) => {
        if (choice.pending) router.replace("/escolher-habito");
        else setAllowed(true);
      })
      .catch(() => {
        if (!controller.signal.aborted) setAllowed(true);
      });
    return () => controller.abort();
  }, [api, router]);

  if (!allowed) {
    return (
      <p role="status" className="sr-only">
        Carregando…
      </p>
    );
  }
  return children;
}
