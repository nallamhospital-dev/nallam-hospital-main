import { wholeOrZero, wholeProblem } from './wholeNumber';

describe('wholeProblem', () => {
  it.each([
    ['5', null],
    ['1', null],
    ['', 'Enter a number'],
    ['2.5', 'Whole numbers only'],
    ['0', 'Enter 1 or more'],
    ['-1', 'Enter 1 or more'],
    ['11', 'Not more than 10'],
  ])('%s → %s', (text, expected) => {
    expect(wholeProblem(text, 1, 10)).toBe(expected);
  });
});

describe('wholeOrZero', () => {
  it('never rounds a wrong quantity into a right one', () => {
    expect(['3', '2.5', '', '-1'].map(wholeOrZero)).toEqual([3, 0, 0, 0]);
  });
});
