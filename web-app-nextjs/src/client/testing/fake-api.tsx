import { render } from "@testing-library/react";
import type { ReactElement } from "react";
import { vi } from "vitest";
import { createApiClient } from "../api/api-client";
import { ApiProvider } from "../auth/AppProviders";
import { createSessionStore } from "../auth/session-store";

export interface RecordedRequest {
  method: string;
  url: string;
  body: unknown;
  headers: Headers;
}

type Responder = (request: RecordedRequest) => Response | Promise<Response>;

export function jsonResponse(status: number, body?: unknown): Response {
  if (body === undefined) return new Response(null, { status });
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/problem+json" } });
}

/** Renderiza um componente com um cliente da API real sobre um `fetch` falso, que grava os pedidos. */
export function renderWithApi(ui: ReactElement, respond: Responder = () => jsonResponse(204)) {
  const requests: RecordedRequest[] = [];
  const fetch = vi.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
    const request: RecordedRequest = {
      method: init.method ?? "GET",
      url: String(input),
      body: typeof init.body === "string" ? JSON.parse(init.body) : undefined,
      headers: new Headers(init.headers),
    };
    requests.push(request);
    return respond(request);
  });
  const session = createSessionStore();
  const navigate = vi.fn<(path: string) => void>();
  const client = createApiClient({ session, navigate, fetch: fetch as unknown as typeof globalThis.fetch });
  const result = render(<ApiProvider client={client}>{ui}</ApiProvider>);
  return { ...result, client, session, navigate, requests };
}
