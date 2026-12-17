import { TestBed } from '@angular/core/testing';

import { RecordState } from '../record-state';
import { LogStatusIcon } from './log-status-icon';

describe('LogStatusIcon', () => {
  it('draws a different shape for each state', async () => {
    const fixture = TestBed.createComponent(LogStatusIcon);
    const shapes = new Set<string>();
    for (const state of ['done', 'partial', 'not-done', 'none'] satisfies RecordState[]) {
      fixture.componentRef.setInput('state', state);
      await fixture.whenStable();
      shapes.add(Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('path'), (path) => path.getAttribute('d')).join());
    }
    expect(shapes.size).toBe(4);
  });
});
