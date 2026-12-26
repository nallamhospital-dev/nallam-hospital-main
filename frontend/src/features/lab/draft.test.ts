import { draftProblem, newRange, toBody, toDraft } from './draft';
import { aLabTest } from './fixtures';

const row = (change: object) => {
  const d = toDraft(aLabTest());
  return { ...d, parameters: d.parameters.map((p) => ({ ...p, ...change })) };
};

describe('lab test draft', () => {
  it('accepts a complete test and sends empty boxes as nothing', () => {
    const d = toDraft(aLabTest());
    expect(draftProblem(d)).toBeNull();
    expect(toBody({ ...d, method: '  ' })).toMatchObject({
      price: '350',
      tatHours: 4,
      method: null,
      parameters: [{ low: '12', high: '17', critLow: '7', critHigh: '20' }],
    });
  });

  it('sends an age range in days, up to the next birthday', () => {
    const range = {
      ...newRange(),
      label: 'Child',
      ageFrom: '1',
      ageTo: '12',
      low: '11',
      high: '14',
    };
    expect(toBody(row({ ranges: [range] })).parameters[0]?.ranges[0]).toMatchObject({
      ageFromDays: 365,
      ageToDays: 13 * 365 - 1,
    });
  });

  it.each([
    [{ low: '18' }, /low is more than/],
    [{ high: '' }, /enter both/],
    [{ critLow: '12' }, /critical low must be below/],
    [{ critHigh: '17' }, /critical high must be above/],
    [{ name: ' ' }, /enter its name/],
    [{ kind: 'TEXT' }, /normal result/],
    [{ ranges: [newRange()] }, /range a name/],
    [{ ranges: [{ ...newRange(), label: 'Child', ageTo: '1.5' }] }, /whole numbers/],
  ])('refuses %o', (change, words) => {
    expect(draftProblem(row(change))).toMatch(words);
  });

  it('refuses a missing name, code, price, department and report time', () => {
    const d = toDraft(aLabTest());
    expect(draftProblem({ ...d, name: '' })).toMatch(/test name/);
    expect(draftProblem({ ...d, code: 'C' })).toMatch(/Code/);
    expect(draftProblem({ ...d, price: '' })).toMatch(/price/);
    expect(draftProblem({ ...d, department: '' })).toMatch(/department/);
    expect(draftProblem({ ...d, tatHours: '0' })).toMatch(/1 to 720/);
    expect(draftProblem({ ...d, parameters: [] })).toMatch(/at least one/);
  });
});
