import { TestBed } from '@angular/core/testing';

import { BrandLogo } from './brand-logo';

describe('BrandLogo', () => {
  it('renders a decorative logo in the requested size', async () => {
    const fixture = TestBed.createComponent(BrandLogo);
    fixture.componentRef.setInput('size', 34);
    await fixture.whenStable();
    const svg = (fixture.nativeElement as HTMLElement).querySelector('svg');
    expect(svg?.getAttribute('width')).toBe('34');
    expect(svg?.getAttribute('aria-hidden')).toBe('true');
  });
});
