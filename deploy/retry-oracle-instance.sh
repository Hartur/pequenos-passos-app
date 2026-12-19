#!/usr/bin/env bash
#
# Repete o Apply de uma stack do Resource Manager da Oracle até a máquina ser
# criada. Serve para contornar o erro "Out of host capacity" das máquinas ARM
# do Always Free. Ver deploy/README.md.
#
# Uso, no seu computador, com o OCI CLI configurado em ~/.oci/config:
#   bash deploy/retry-oracle-instance.sh [OCID-ou-nome-da-stack]
#
# Sem argumento, usa a stack chamada pequenos-passos-free-tier.
#
# Variáveis opcionais:
#   INTERVAL      segundos entre tentativas (padrão 300; INTERVALO também vale)
#   COMPARTIMENTO OCID do compartment (padrão: o tenancy do ~/.oci/config)
#
# Pare a qualquer momento com Ctrl-C.

set -euo pipefail

STACK_ARG="${1:-pequenos-passos-free-tier}"
INTERVALO="${INTERVAL:-${INTERVALO:-300}}"
COMPARTIMENTO="${COMPARTIMENTO:-$(awk -F= '/^tenancy=/{print $2; exit}' ~/.oci/config 2>/dev/null || true)}"

log() { printf '[%s] %s\n' "$(date '+%d/%m %H:%M:%S')" "$*"; }
falhar() { log "ERRO: $*"; exit 1; }

command -v oci >/dev/null || falhar "OCI CLI não encontrado. Instale com: sudo dnf install oci-cli"
command -v jq >/dev/null || falhar "jq não encontrado. Instale com: sudo dnf install jq"
[[ -n "$COMPARTIMENTO" ]] || falhar "não achei o tenancy em ~/.oci/config; defina COMPARTIMENTO."

if [[ "$STACK_ARG" == ocid1.ormstack.* ]]; then
  STACK_ID="$STACK_ARG"
  STACK_NOME=$(oci resource-manager stack get --stack-id "$STACK_ID" | jq -r '.data."display-name"') \
    || falhar "não consegui ler a stack $STACK_ID."
else
  STACK_NOME="$STACK_ARG"
  STACK_ID=$(oci resource-manager stack list -c "$COMPARTIMENTO" --all \
    | jq -r --arg n "$STACK_NOME" '.data[] | select(."display-name" == $n and ."lifecycle-state" == "ACTIVE") | .id' \
    | head -n1)
  [[ -n "$STACK_ID" ]] || falhar "stack \"$STACK_NOME\" não encontrada no compartment."
fi

# Mostra o IP público da máquina mais recente do compartment.
mostrar_maquina() {
  local inst ip nome
  inst=$(oci compute instance list -c "$COMPARTIMENTO" --lifecycle-state RUNNING \
    --sort-by TIMECREATED --sort-order DESC --limit 1 | jq -r '.data[0] // empty')
  if [[ -z "$inst" ]]; then
    log "Não encontrei a máquina em execução; confira em Compute → Instances."
    return
  fi
  nome=$(jq -r '."display-name"' <<<"$inst")
  ip=$(oci compute instance list-vnics --instance-id "$(jq -r '.id' <<<"$inst")" \
    | jq -r '.data[0]."public-ip" // "sem IP público"')
  log "Máquina \"$nome\" em execução. IP público: $ip"
  log "Teste o acesso com: ssh ubuntu@$ip"
  log "Depois rode: bash deploy/setup-oracle.sh"
  command -v notify-send >/dev/null && notify-send "Oracle Cloud" "Máquina criada. IP: $ip" || true
}

# Se a stack já criou a máquina, não há o que tentar.
if oci resource-manager job list --stack-id "$STACK_ID" --lifecycle-state SUCCEEDED --limit 50 \
  | jq -e '[.data[]? | select(.operation == "APPLY")] | length > 0' >/dev/null; then
  log "A stack \"$STACK_NOME\" já tem um Apply bem-sucedido."
  mostrar_maquina
  exit 0
fi

log "Stack \"$STACK_NOME\" encontrada. Tentando a cada $INTERVALO s. Ctrl-C para parar."

# O OCI CLI escreve o andamento da espera no stderr; separado, o stdout fica só com o JSON.
ERROS=$(mktemp)
trap 'rm -f "$ERROS"' EXIT

tentativa=0
while true; do
  tentativa=$((tentativa + 1))
  log "Tentativa $tentativa: disparando o Apply…"

  if ! job=$(oci resource-manager job create-apply-job --stack-id "$STACK_ID" \
      --execution-plan-strategy AUTO_APPROVED \
      --display-name "tentativa-$tentativa-$(date +%Y%m%d-%H%M%S)" \
      --wait-for-state SUCCEEDED --wait-for-state FAILED --wait-for-state CANCELED \
      --max-wait-seconds 1800 2>"$ERROS"); then
    # Falha ao criar o job: limite de requisições ou outro job ainda rodando.
    if grep -qiE 'TooManyRequests|429|409|Conflict|in progress' "$ERROS"; then
      log "A Oracle recusou o pedido por enquanto (limite ou job em andamento). Nova tentativa em $INTERVALO s."
      sleep "$INTERVALO"
      continue
    fi
    tail -n 20 "$ERROS"
    falhar "não consegui disparar o Apply."
  fi

  estado=$(jq -r '.data."lifecycle-state"' <<<"$job" 2>/dev/null || echo "?")
  job_id=$(jq -r '.data.id' <<<"$job" 2>/dev/null || echo "")

  if [[ "$estado" == "SUCCEEDED" ]]; then
    log "Apply concluído na tentativa $tentativa."
    mostrar_maquina
    exit 0
  fi

  logs=$(oci resource-manager job get-job-logs-content --job-id "$job_id" 2>/dev/null \
    | jq -r '.data // empty' 2>/dev/null || true)
  if grep -qiE 'out of (host )?capacity' <<<"$logs"; then
    log "Sem capacidade no momento. Nova tentativa em $INTERVALO s."
    sleep "$INTERVALO"
    continue
  fi
  if grep -qiE 'TooManyRequests|429' <<<"$logs"; then
    log "Limite de requisições da Oracle. Nova tentativa em $INTERVALO s."
    sleep "$INTERVALO"
    continue
  fi

  log "O job terminou como $estado por outro motivo. Últimas linhas do log:"
  printf '%s\n' "$logs" | tail -n 25
  falhar "parei para você conferir (job $job_id)."
done
