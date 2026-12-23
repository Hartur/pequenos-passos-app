import { redirect } from "next/navigation";

/**
 * This page only redirects and never renders its segment, so the instant navigation
 * validation of Cache Components (development only) cannot run and logs an error.
 * The redirect stays here, and not in `redirects()` of next.config.ts, because config
 * redirects are answered without the security headers.
 */
export const instant = false;

/** A raiz leva a Hoje, como na web Angular. */
export default function Home() {
  redirect("/hoje");
}
