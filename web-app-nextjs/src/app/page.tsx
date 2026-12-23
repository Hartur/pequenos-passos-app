import { redirect } from "next/navigation";

/** A raiz leva a Hoje, como na web Angular. */
export default function Home() {
  redirect("/hoje");
}
