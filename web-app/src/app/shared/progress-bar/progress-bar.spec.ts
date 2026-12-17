import { TestBed } from '@angular/core/testing';

import { ProgressBar } from './progress-bar';

describe('ProgressBar', () => {
  it('fills proportionally and never past the goal', async () => {
    const fixture = TestBed.createComponent(ProgressBar);
    fixture.componentRef.setInput('max', 10);
    const fill = () => (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>('.fill')!;

    fixture.componentRef.setInput('value', 5);
    await fixture.whenStable();
    expect(fill().style.width).toBe('50%');
    expect(fill().classList).not.toContain('complete');

    fixture.componentRef.setInput('value', 25);
    await fixture.whenStable();
    expect(fill().style.width).toBe('100%');
    expect(fill().classList).toContain('complete');
  });
});
