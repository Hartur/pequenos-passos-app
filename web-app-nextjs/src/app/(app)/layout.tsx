import { RequireAuth } from "@/client/auth/RequireAuth";

/** Telas internas: exigem sessão. */
export default function SignedInLayout({ children }: { children: React.ReactNode }) {
  return <RequireAuth>{children}</RequireAuth>;
}
