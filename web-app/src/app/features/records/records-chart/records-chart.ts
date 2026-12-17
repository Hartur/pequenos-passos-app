import { Component, DestroyRef, ElementRef, afterNextRender, computed, inject, input, signal, viewChild } from '@angular/core';

import { LogStatusIcon } from '../../../shared/log-status-icon/log-status-icon';
import { STATE_LABELS } from '../../../shared/record-state';
import { Bucket, REPORT_STATES } from '../records-data';

const PLOT_HEIGHT = 220;
const LABEL_HEIGHT = 22;
const SEGMENT_GAP = 2;
const MIN_SEGMENT = 4;
const RADIUS = 4;

let nextId = 0;

/** Barra com o topo arredondado só quando é o segmento mais alto. */
function barPath(x: number, y: number, width: number, height: number, rounded: boolean): string {
  const radius = rounded ? Math.min(RADIUS, width / 2, height) : 0;
  return `M${x} ${y + height}V${y + radius}q0 ${-radius} ${radius} ${-radius}h${width - 2 * radius}`
    + `q${radius} 0 ${radius} ${radius}V${y + height}Z`;
}

/** Barras empilhadas: cada uma é a proporção dos estados no dia ou no mês. Um padrão por estado. */
@Component({
  selector: 'app-records-chart',
  imports: [LogStatusIcon],
  templateUrl: './records-chart.html',
  styleUrl: './records-chart.scss',
})
export class RecordsChart {
  readonly buckets = input.required<readonly Bucket[]>();
  readonly summary = input.required<string>();
  /** Nome da primeira coluna da tabela: "Dia" ou "Mês". */
  readonly unit = input.required<string>();

  protected readonly id = `records-chart-${nextId++}`;
  protected readonly states = REPORT_STATES;
  protected readonly labels = STATE_LABELS;
  protected readonly plotHeight = PLOT_HEIGHT;
  protected readonly height = PLOT_HEIGHT + LABEL_HEIGHT;
  protected readonly width = signal(600);
  protected readonly rows = computed(() => this.buckets().filter((bucket) => !bucket.future));
  protected readonly bars = computed(() => {
    const buckets = this.buckets();
    const slot = this.width() / buckets.length;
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
        ? `${bucket.name}: ${present.map((state) => `${STATE_LABELS[state]} ${bucket.counts[state]}`).join(', ')}`
        : `${bucket.name}: nenhum hábito programado`;
      return { bucket, segments, center, x: center - width / 2, width, title };
    });
  });

  private readonly plot = viewChild.required<ElementRef<HTMLElement>>('plot');

  constructor() {
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      if (typeof ResizeObserver === 'undefined') return;
      const observer = new ResizeObserver(([entry]) => {
        if (entry.contentRect.width) this.width.set(entry.contentRect.width);
      });
      observer.observe(this.plot().nativeElement);
      destroyRef.onDestroy(() => observer.disconnect());
    });
  }
}
