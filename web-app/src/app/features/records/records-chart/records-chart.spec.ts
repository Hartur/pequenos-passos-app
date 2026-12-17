import { TestBed } from '@angular/core/testing';

import { Bucket } from '../records-data';
import { RecordsChart } from './records-chart';

describe('RecordsChart', () => {
  const bucket = (key: string, counts: Partial<Bucket['counts']>, future = false): Bucket => {
    const all = { done: 0, partial: 0, 'not-done': 0, none: 0, ...counts };
    return { key, label: key, name: key, future, counts: all, total: all.done + all.partial + all['not-done'] + all.none };
  };

  it('draws one segment per state, keeps future blank and lists the rest in a table', async () => {
    const fixture = TestBed.createComponent(RecordsChart);
    fixture.componentRef.setInput('buckets', [bucket('a', { done: 1, partial: 1, none: 2 }), bucket('b', {}), bucket('c', {}, true)]);
    fixture.componentRef.setInput('summary', 'Resumo');
    fixture.componentRef.setInput('unit', 'Dia');
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelectorAll('[data-bucket="a"] .segment')).toHaveLength(3);
    expect(element.querySelector('[data-bucket="a"] .partial')!.getAttribute('fill')).toContain('url(#');
    expect(element.querySelector('[data-bucket="b"] .nothing')).not.toBeNull();
    expect(element.querySelectorAll('[data-bucket="c"] .segment, [data-bucket="c"] .nothing')).toHaveLength(0);
    expect(element.querySelectorAll('tbody tr')).toHaveLength(2);
  });
});
