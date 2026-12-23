"use client";

import { useParams } from "next/navigation";
import { HabitDetailPage } from "./HabitDetailPage";

/** Lê o id da rota `/habitos/[id]` no navegador. */
export function HabitDetailRoute() {
  const params = useParams<{ id: string }>();
  return <HabitDetailPage id={typeof params.id === "string" ? params.id : ""} />;
}
