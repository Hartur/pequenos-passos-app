import { TestBed } from '@angular/core/testing';
import { BreakpointObserver, BreakpointState } from '@angular/cdk/layout';
import { BehaviorSubject } from 'rxjs';

import { WindowSize } from './window-size';

describe('WindowSize', () => {
  const state = (compact: boolean, expanded: boolean): BreakpointState => ({
    matches: compact || expanded,
    breakpoints: { '(max-width: 599.98px)': compact, '(min-width: 1240px)': expanded },
  });

  it('classifies the window into the three documented ranges', () => {
    const changes = new BehaviorSubject(state(true, false));
    TestBed.configureTestingModule({
      providers: [{ provide: BreakpointObserver, useValue: { observe: () => changes } }],
    });
    const service = TestBed.inject(WindowSize);

    expect(service.current()).toBe('compact');
    changes.next(state(false, false));
    expect(service.current()).toBe('medium');
    changes.next(state(false, true));
    expect(service.current()).toBe('expanded');
  });
});
