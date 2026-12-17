import { DatePipe } from '@angular/common';
import { Component, DOCUMENT, OnInit, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';

import { apiCode } from '../../../shared/log-error';
import { FeatureApi } from '../../feature-api.service';
import { ExportTracker } from '../export-tracker';

/** Solicitação dos dados pela LGPD: pedir, acompanhar e baixar. */
@Component({
  selector: 'app-data-export',
  imports: [DatePipe, MatButtonModule],
  templateUrl: './data-export.html',
  styleUrl: './data-export.scss',
})
export class DataExport implements OnInit {
  private readonly api = inject(FeatureApi);
  private readonly document = inject(DOCUMENT);
  private readonly tracker = inject(ExportTracker);

  protected readonly request = this.tracker.request.asReadonly();
  protected readonly busy = signal(false);
  protected readonly status = signal('');
  protected readonly error = signal('');

  ngOnInit(): void {
    if (this.request()?.status === 'PENDING') this.check();
  }

  protected ask(): void {
    this.start();
    this.api.requestExport().subscribe({
      next: (request) => {
        this.tracker.request.set(request);
        this.busy.set(false);
        this.status.set('Pedido recebido. Consulte o andamento para baixar o arquivo.');
      },
      error: (error: unknown) => this.fail(error, 'Não foi possível solicitar seus dados.'),
    });
  }

  protected check(): void {
    const id = this.request()?.id;
    if (!id) return;
    this.start();
    this.api.exportStatus(id).subscribe({
      next: (request) => {
        this.tracker.request.set(request);
        this.busy.set(false);
        if (request.status === 'PENDING') this.status.set('O arquivo ainda está sendo preparado.');
      },
      error: (error: unknown) => this.fail(error, 'Não foi possível consultar a solicitação.'),
    });
  }

  protected download(): void {
    const id = this.request()?.id;
    if (!id) return;
    this.start();
    this.api.downloadExport(id).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const anchor = this.document.createElement('a');
        anchor.href = url;
        anchor.download = 'meus-dados-pequenos-passos.zip';
        anchor.click();
        // Revogar na hora pode interromper o download em alguns navegadores.
        setTimeout(() => URL.revokeObjectURL(url), 1000);
        this.busy.set(false);
      },
      // A resposta de erro de um download vem como Blob, sem o código da API.
      error: (error: unknown) => this.fail(error, 'Não foi possível baixar o arquivo. Tente novamente.'),
    });
  }

  private start(): void {
    this.busy.set(true);
    this.status.set('');
    this.error.set('');
  }

  private fail(error: unknown, fallback: string): void {
    this.busy.set(false);
    switch (apiCode(error)) {
      case 'DATA_EXPORT_RATE_LIMITED':
        this.error.set('Já houve uma solicitação nas últimas 24 horas. Tente novamente mais tarde.');
        return;
      case 'DATA_EXPORT_EXPIRED':
      case 'DATA_EXPORT_NOT_FOUND':
        this.tracker.request.set(null);
        this.error.set('Essa solicitação não está mais disponível. Faça um novo pedido.');
        return;
      default:
        this.error.set(fallback);
    }
  }
}
