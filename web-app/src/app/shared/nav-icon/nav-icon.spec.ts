import { TestBed } from '@angular/core/testing';

import { NavIcon } from './nav-icon';

describe('NavIcon', () => {
  it('draws the requested icon', async () => {
    const fixture = TestBed.createComponent(NavIcon);
    fixture.componentRef.setInput('name', 'records');
    await fixture.whenStable();
    const paths = (fixture.nativeElement as HTMLElement).querySelectorAll('path');
    expect(paths.length).toBe(1);
    expect(paths[0].getAttribute('d')).toContain('M5 20v-6');
  });
});
