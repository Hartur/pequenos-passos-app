import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { TERMS_VERSION } from '../terms-version';
import { TermsPage } from './terms-page';

describe('TermsPage', () => {
  let fixture: ComponentFixture<TermsPage>;
  let element: HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [TermsPage], providers: [provideRouter([])] }).compileComponents();
    fixture = TestBed.createComponent(TermsPage);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  });

  it('shows the title and the current version', () => {
    expect(element.querySelector('h1')?.textContent).toContain('Termos de Uso e Política de Privacidade');
    expect(element.querySelector('.meta')?.textContent).toContain(`Versão ${TERMS_VERSION}`);
  });

  it('links back to the registration', () => {
    expect(element.querySelector('a.back')?.getAttribute('href')).toBe('/cadastro');
  });
});
