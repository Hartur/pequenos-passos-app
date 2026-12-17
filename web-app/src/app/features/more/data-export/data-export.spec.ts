import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { registerLocaleData } from '@angular/common';
import localePtBr from '@angular/common/locales/pt';
import { vi } from 'vitest';

import { Auth } from '../../../core/auth/auth';
import { DataExport } from './data-export';

registerLocaleData(localePtBr, 'pt-BR');

describe('DataExport', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<DataExport>;
  let element: HTMLElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: Auth, useValue: { accessToken: signal('t') } }],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(DataExport);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  });

  const click = async (label: string) => {
    [...element.querySelectorAll('button')].find((item) => item.textContent?.trim() === label)!.click();
    await fixture.whenStable();
  };

  it('asks, follows and downloads the file', async () => {
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    URL.createObjectURL = vi.fn(() => 'blob:x');
    URL.revokeObjectURL = vi.fn();

    await click('Solicitar meus dados');
    http.expectOne({ method: 'POST', url: '/api/v1/me/data-requests' }).flush({ id: 'a', status: 'PENDING' });
    await fixture.whenStable();
    expect(element.textContent).toContain('Arquivo em preparação.');

    await click('Consultar andamento');
    http.expectOne('/api/v1/me/data-requests/a').flush({ id: 'a', status: 'READY', expiresAt: '2026-12-24T12:00:00Z' });
    await fixture.whenStable();
    expect(element.textContent).toContain('Disponível até 24 de dezembro de 2026.');

    await click('Baixar arquivo');
    http.expectOne('/api/v1/me/data-requests/a/download').flush(new Blob(['zip']));
    expect(HTMLAnchorElement.prototype.click).toHaveBeenCalled();
    vi.restoreAllMocks();
  });

  it('explains the 24 hour limit', async () => {
    await click('Solicitar meus dados');
    http.expectOne('/api/v1/me/data-requests').flush({ code: 'DATA_EXPORT_RATE_LIMITED' }, { status: 429, statusText: 'Too Many Requests' });
    await fixture.whenStable();
    expect(element.querySelector('[role="alert"]')?.textContent).toContain('últimas 24 horas');
  });
});
