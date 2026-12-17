import { TestBed } from '@angular/core/testing';

import { UserAvatar } from './user-avatar';

describe('UserAvatar', () => {
  it('shows the initials, or an icon without a name', async () => {
    const fixture = TestBed.createComponent(UserAvatar);
    const element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    expect(element.querySelector('svg')).toBeTruthy();

    fixture.componentRef.setInput('name', 'Ana Souza');
    await fixture.whenStable();
    expect(element.textContent?.trim()).toBe('AS');
  });
});
