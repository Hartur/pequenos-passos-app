import { TestBed } from '@angular/core/testing';

import { CategoryIcon, categoryKind } from './category-icon';

describe('CategoryIcon', () => {
  it('recognizes the drawn categories ignoring case and accents', () => {
    expect(categoryKind(' EXERCÍCIO ')).toBe('exercise');
    expect(categoryKind('Leitura')).toBe('reading');
    expect(categoryKind('estudo')).toBe('study');
    expect(categoryKind('Meditação')).toBe('other');
    expect(categoryKind(undefined)).toBe('other');
  });

  it('marks the host with the kind', async () => {
    const fixture = TestBed.createComponent(CategoryIcon);
    fixture.componentRef.setInput('category', 'Estudo');
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).dataset['kind']).toBe('study');
  });
});
