"use client";

import { useEffect, useId, useRef, useState } from "react";
import { STATE_LABELS } from "@/shared/records/record-state";
import { LogStatusIcon } from "@/shared/status-icons/LogStatusIcon";
import { REPORT_STATES, type Bucket } from "./records-data";
import styles from "./RecordsChart.module.css";

const PLOT_HEIGHT = 220;
const LABEL_HEIGHT = 22;
const HEIGHT = PLOT_HEIGHT + LABEL_HEIGHT;
const SEGMENT_GAP = 2;
const MIN_SEGMENT = 4;
const RADIUS = 4;

/** Barra com o topo arredondado só quando é o segmento mais alto. */
function barPath(x: number, y: number, width: number, height: number, rounded: boolean): string {
  const radius = rounded ? Math.min(RADIUS, width / 2, height) : 0;
  return (
    `M${x} ${y + height}V${y + radius}q0 ${-radius} ${radius} ${-radius}h${width - 2 * radius}` +
    `q${radius} 0 ${radius} ${radius}V${y + height}Z`
  );
}

function barsOf(buckets: readonly Bucket[], plotWidth: number) {
  const slot = plotWidth / buckets.length;
  const width = Math.min(48, slot * 0.72);
  return buckets.map((bucket, index) => {
    const center = slot * (index + 0.5);
    const present = REPORT_STATES.filter((state) => bucket.counts[state]);
    // Cada estado presente tem uma altura mínima; o restante é proporcional.
    const free = PLOT_HEIGHT - present.length * MIN_SEGMENT - Math.max(0, present.length - 1) * SEGMENT_GAP;
    let bottom = PLOT_HEIGHT;
    const segments = present.map((state, position) => {
      const height = MIN_SEGMENT + (free * bucket.counts[state]) / bucket.total;
      const y = bottom - height;
      bottom = y - SEGMENT_GAP;
      return { state, path: barPath(center - width / 2, y, width, height, position === present.length - 1) };
    });
    const title = bucket.total
      ? `${bucket.name}: ${present.map((state) => `${STATE_LABELS[state]} ${bucket.counts[state]}`).join(", ")}`
      : `${bucket.name}: nenhum hábito programado`;
    return { bucket, segments, center, x: center - width / 2, width, title };
  });
}

export interface RecordsChartProps {
  buckets: readonly Bucket[];
  /** Resumo em texto do gráfico, para leitores de tela. */
  summary: string;
  /** Nome da primeira coluna da tabela: "Dia" ou "Mês". */
  unit: string;
}

/**
 * Barras empilhadas em SVG próprio: cada uma é a proporção dos estados no dia ou no mês, com um padrão
 * por estado (não só cor). Os números ficam também numa tabela.
 */
export function RecordsChart({ buckets, summary, unit }: RecordsChartProps) {
  // O id vira parte de `url(#…)`: só letras, números, hífen e sublinhado.
  const id = `records-chart-${useId().replace(/[^A-Za-z0-9_-]/g, "")}`;
  const plot = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(600);

  useEffect(() => {
    const element = plot.current;
    if (!element || typeof ResizeObserver === "undefined") return;
    const observer = new ResizeObserver(([entry]) => {
      if (entry.contentRect.width) setWidth(entry.contentRect.width);
    });
    observer.observe(element);
    return () => observer.disconnect();
  }, []);

  const patterned = (state: string) => (state === "partial" || state === "not-done" ? `url(#${id}-${state})` : undefined);
  const rows = buckets.filter((bucket) => !bucket.future);

  return (
    <div className={styles.chart}>
      <div className={styles.plot} ref={plot}>
        <svg role="img" aria-label={summary} viewBox={`0 0 ${width} ${HEIGHT}`} height={HEIGHT}>
          <defs>
            <pattern id={`${id}-partial`} width="6" height="6" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">
              <rect className={styles.partialBase} width="6" height="6" />
              <rect className={styles.partialMark} width="2" height="6" />
            </pattern>
            <pattern id={`${id}-not-done`} width="6" height="6" patternUnits="userSpaceOnUse">
              <rect className={styles.notDoneBase} width="6" height="6" />
              <circle className={styles.notDoneMark} cx="3" cy="3" r="1.6" />
            </pattern>
          </defs>
          {barsOf(buckets, width).map((bar) => (
            <g key={bar.bucket.key} data-bucket={bar.bucket.key}>
              {!bar.bucket.future && (
                <>
                  <title>{bar.title}</title>
                  {bar.segments.length ? (
                    bar.segments.map((segment) => (
                      <path
                        key={segment.state}
                        d={segment.path}
                        className={`${styles.segment} ${styles[segment.state]}`}
                        data-segment={segment.state}
                        fill={patterned(segment.state)}
                      />
                    ))
                  ) : (
                    <rect className={styles.nothing} data-nothing="" x={bar.x} y={PLOT_HEIGHT - 2} width={bar.width} height="2" />
                  )}
                </>
              )}
              {bar.bucket.label && (
                <text x={bar.center} y={HEIGHT - 6} textAnchor="middle">
                  {bar.bucket.label}
                </text>
              )}
            </g>
          ))}
          <line className={styles.baseline} x1="0" y1={PLOT_HEIGHT + 0.5} x2={width} y2={PLOT_HEIGHT + 0.5} />
        </svg>
      </div>

      <ul className={styles.legend} aria-label="Legenda">
        {REPORT_STATES.map((state) => (
          <li key={state}>
            <svg className={styles.swatch} width="16" height="16" aria-hidden="true">
              <rect x="1" y="1" width="14" height="14" rx="3" className={`${styles.segment} ${styles[state]}`} fill={patterned(state)} />
            </svg>
            <LogStatusIcon state={state} />
            {STATE_LABELS[state]}
          </li>
        ))}
      </ul>

      <details className={styles.details}>
        <summary>Ver os dados em tabela</summary>
        <div className={styles.tableScroll}>
          <table>
            <caption className="sr-only">{summary}</caption>
            <thead>
              <tr>
                <th scope="col">{unit}</th>
                {REPORT_STATES.map((state) => (
                  <th key={state} scope="col">
                    {STATE_LABELS[state]}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {rows.map((bucket) => (
                <tr key={bucket.key}>
                  <th scope="row">{bucket.name}</th>
                  {REPORT_STATES.map((state) => (
                    <td key={state}>{bucket.counts[state]}</td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
    </div>
  );
}
