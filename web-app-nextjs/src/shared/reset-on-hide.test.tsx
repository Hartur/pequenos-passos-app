// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { afterEach, describe, expect, it } from "vitest";
import { Hideable, leaveAndReturn } from "@/client/testing/activity";
import { useResetOnHide } from "./reset-on-hide";

afterEach(() => cleanup());

function Page() {
  const [draft, setDraft] = useState("");
  const [status, setStatus] = useState("");
  useResetOnHide(() => setStatus(""));
  return (
    <>
      <input aria-label="Rascunho" value={draft} onChange={(event) => setDraft(event.target.value)} />
      <button type="button" onClick={() => setStatus(`Salvo: ${draft}`)}>
        Salvar
      </button>
      <p role="status">{status}</p>
    </>
  );
}

describe("useResetOnHide", () => {
  it("clears what was reset when the route is hidden and keeps the rest", () => {
    render(
      <Hideable>
        <Page />
      </Hideable>,
    );
    fireEvent.change(screen.getByLabelText("Rascunho"), { target: { value: "ler" } });
    fireEvent.click(screen.getByRole("button", { name: "Salvar" }));
    expect(screen.getByRole("status").textContent).toBe("Salvo: ler");

    leaveAndReturn();

    expect(screen.getByRole("status").textContent).toBe("");
    expect((screen.getByLabelText("Rascunho") as HTMLInputElement).value).toBe("ler");
  });

  it("keeps the state while the route stays visible", () => {
    const { rerender } = render(
      <Hideable>
        <Page />
      </Hideable>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Salvar" }));
    rerender(
      <Hideable>
        <Page />
      </Hideable>,
    );
    expect(screen.getByRole("status").textContent).toBe("Salvo: ");
  });
});
