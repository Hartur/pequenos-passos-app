import { initialsOf } from './initials';

describe('initialsOf', () => {
  it('uses the first and last names', () => {
    expect(initialsOf('  érica  da silva souza ')).toBe('ÉS');
  });

  it('uses a single initial for a single name', () => {
    expect(initialsOf('ana')).toBe('A');
  });

  it('is empty without a name', () => {
    expect([initialsOf(null), initialsOf(undefined), initialsOf('   ')]).toEqual(['', '', '']);
  });
});
