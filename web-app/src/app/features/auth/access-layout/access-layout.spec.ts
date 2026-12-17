import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { AccessLayout } from './access-layout';

@Component({ imports: [AccessLayout], template: '<app-access-layout><h1>Formulário</h1></app-access-layout>' })
class Host {}

describe('AccessLayout', () => {
  async function render() {
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('should create', () => {
    expect(TestBed.createComponent(AccessLayout).componentInstance).toBeTruthy();
  });

  it('shows the brand panel beside the projected form', async () => {
    const element = await render();
    expect(element.querySelector('.brand-panel')?.textContent).toContain('Pequenos Passos');
    expect(element.querySelector('.slogan')?.textContent).toBe('Um passo de cada vez, todos os dias.');
    expect(element.querySelector('.form-area h1')?.textContent).toBe('Formulário');
  });

  it('draws a decorative trail of five footprints with the last one highlighted', async () => {
    const element = await render();
    const footprints = element.querySelectorAll('.footprint');
    expect(footprints.length).toBe(5);
    expect(element.querySelectorAll('.footprint.highlight').length).toBe(1);
    expect(footprints[4].classList).toContain('highlight');
    expect(element.querySelector('.trail')?.getAttribute('aria-hidden')).toBe('true');
  });
});
