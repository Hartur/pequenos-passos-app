import { act } from "@testing-library/react";
import { Activity, useEffect, useState, type ReactNode } from "react";

let setVisible: (visible: boolean) => void = () => {
  throw new Error("Renderize o conteúdo dentro de <Hideable>.");
};

/**
 * Envolve o conteúdo num `<Activity>`, como o App Router faz com as rotas visitadas quando o
 * `cacheComponents` está ligado. Use `leaveAndReturn()` para simular sair da tela e voltar a ela.
 */
export function Hideable({ children }: { children: ReactNode }) {
  const [visible, set] = useState(true);
  useEffect(() => {
    setVisible = set;
  }, []);
  return <Activity mode={visible ? "visible" : "hidden"}>{children}</Activity>;
}

/** Oculta e mostra de novo o conteúdo de `<Hideable>`, como numa ida e volta pela navegação. */
export function leaveAndReturn(): void {
  act(() => setVisible(false));
  act(() => setVisible(true));
}
