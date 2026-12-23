"use client";

import { useEffect, useRef, useState } from "react";
import { EXPORT_FILE_NAME, dataExportStatus, downloadDataExport, requestDataExport } from "@/client/api/account-api";
import { useApi } from "@/client/auth/AppProviders";
import blocks from "@/shared/account-blocks/AccountBlocks.module.css";
import { formatLongDate } from "@/shared/dates/pt-br-dates";
import { dataExportError } from "./account-errors";
import { useExportTracker } from "./export-tracker";
import styles from "./DataExport.module.css";

/** Solicitação dos dados pela LGPD: pedir, acompanhar e baixar (porte do `DataExport` do Angular). */
export function DataExport() {
  const api = useApi();
  const [request, tracker] = useExportTracker();
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState("");
  const [error, setError] = useState("");
  const mounted = useRef(true);

  function start(): void {
    setBusy(true);
    setStatus("");
    setError("");
  }

  function fail(err: unknown, fallback: string): void {
    if (!mounted.current) return;
    setBusy(false);
    const failure = dataExportError(err, fallback);
    if (failure.forget) tracker.set(null);
    setError(failure.message);
  }

  async function ask(): Promise<void> {
    start();
    try {
      const created = await requestDataExport(api);
      tracker.set(created);
      if (!mounted.current) return;
      setBusy(false);
      setStatus("Pedido recebido. Consulte o andamento para baixar o arquivo.");
    } catch (err) {
      fail(err, "Não foi possível solicitar seus dados.");
    }
  }

  async function check(): Promise<void> {
    const id = tracker.get()?.id;
    if (!id) return;
    start();
    try {
      const current = await dataExportStatus(api, id);
      tracker.set(current);
      if (!mounted.current) return;
      setBusy(false);
      if (current.status === "PENDING") setStatus("O arquivo ainda está sendo preparado.");
    } catch (err) {
      fail(err, "Não foi possível consultar a solicitação.");
    }
  }

  async function download(): Promise<void> {
    const id = tracker.get()?.id;
    if (!id) return;
    start();
    try {
      const blob = await downloadDataExport(api, id);
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement("a");
      anchor.href = url;
      anchor.download = EXPORT_FILE_NAME;
      anchor.click();
      // Revogar na hora pode interromper o download em alguns navegadores.
      setTimeout(() => URL.revokeObjectURL(url), 1000);
      if (mounted.current) setBusy(false);
    } catch (err) {
      fail(err, "Não foi possível baixar o arquivo. Tente novamente.");
    }
  }

  // Ao voltar para a tela com um pedido em preparação, consulta o andamento.
  const checkRef = useRef(check);
  useEffect(() => {
    checkRef.current = check;
  });
  useEffect(() => {
    mounted.current = true;
    if (tracker.get()?.status === "PENDING") void checkRef.current();
    return () => {
      mounted.current = false;
    };
  }, [tracker]);

  return (
    <div className={styles.export}>
      <p className={blocks.muted}>
        Receba um arquivo ZIP com planilhas CSV da sua conta, hábitos e registros, em qualquer plano. Serve apenas para
        consulta: não pode ser importado de volta.
      </p>
      {request === null ? (
        <button type="button" className={blocks.stroked} disabled={busy} onClick={() => void ask()}>
          Solicitar meus dados
        </button>
      ) : request.status === "READY" ? (
        <>
          <p className={blocks.status}>
            Seu arquivo está pronto.
            {request.expiresAt && ` Disponível até ${formatLongDate(request.expiresAt)}.`}
          </p>
          <button type="button" className={blocks.button} disabled={busy} onClick={() => void download()}>
            Baixar arquivo
          </button>
        </>
      ) : request.status === "FAILED" ? (
        <>
          <p className={blocks.error}>
            Não foi possível preparar o arquivo. Um novo pedido pode ser feito 24 horas depois do anterior.
          </p>
          <button type="button" className={blocks.stroked} disabled={busy} onClick={() => void ask()}>
            Solicitar novamente
          </button>
        </>
      ) : (
        <>
          <p className={blocks.status}>Arquivo em preparação.</p>
          <button type="button" className={blocks.stroked} disabled={busy} onClick={() => void check()}>
            Consultar andamento
          </button>
        </>
      )}
      <p className={`${styles.live} ${blocks.muted}`} role="status">
        {status}
      </p>
      {error && (
        <p className={blocks.error} role="alert">
          {error}
        </p>
      )}
    </div>
  );
}
