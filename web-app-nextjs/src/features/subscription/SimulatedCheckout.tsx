"use client";

import { useState } from "react";
import { subscribe } from "@/client/api/account-api";
import { useApi } from "@/client/auth/AppProviders";
import blocks from "@/shared/account-blocks/AccountBlocks.module.css";
import { ConfirmDialog } from "@/shared/dialog/ConfirmDialog";

/** Aviso mostrado na tela antes de qualquer confirmação. */
export const SIMULATED_PAYMENT_NOTICE = "O pagamento é simulado: nenhuma cobrança é feita e nenhum dado de cartão é pedido.";

/**
 * Contratação do Premium com pagamento simulado: pede confirmação, explicando que nada é cobrado, e
 * chama a API, que sempre aprova. Fica isolada aqui para ser trocada pelo fluxo do provedor real na
 * etapa 13 do roadmap; não pede dados de cartão nem de pagamento.
 */
export function SimulatedCheckout({
  busy,
  onStart,
  onSubscribed,
  onFailed,
  className,
}: {
  busy: boolean;
  onStart: () => void;
  onSubscribed: () => void;
  onFailed: (error: unknown) => void;
  className?: string;
}) {
  const api = useApi();
  const [confirming, setConfirming] = useState(false);

  async function confirm(): Promise<void> {
    setConfirming(false);
    onStart();
    try {
      await subscribe(api);
      onSubscribed();
    } catch (error) {
      onFailed(error);
    }
  }

  return (
    <>
      <button
        type="button"
        className={className ? `${blocks.button} ${className}` : blocks.button}
        disabled={busy}
        onClick={() => setConfirming(true)}
      >
        Assinar Premium
      </button>
      <ConfirmDialog
        data={
          confirming
            ? {
                title: "Assinar o Premium?",
                message:
                  "O pagamento é simulado: nenhuma cobrança é feita e nenhum dado de cartão é pedido. Os limites do Premium passam a valer na hora.",
                confirm: "Confirmar assinatura",
                destructive: false,
              }
            : null
        }
        onConfirm={() => void confirm()}
        onClose={() => setConfirming(false)}
      />
    </>
  );
}
