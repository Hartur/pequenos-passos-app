import { redirect } from "next/navigation";

/** Endereços desconhecidos levam a Hoje, como a rota `**` da web Angular. */
export default function NotFound() {
  redirect("/hoje");
}
