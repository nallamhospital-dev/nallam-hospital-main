import type { Option } from './api';
import { fill, issues, missing, newItem, stageOf, toLines, type NewDetails } from './billCheck';
import { readBillText, type BillRow } from './billFile';

const TODAY = '2026-12-26';
const [good] = readBillText(
  'Item,Batch,Mfg,Expiry,Qty,Rate,MRP,GST\nDolo 650 Tablet,D1,01/2026,01/2028,10,12.5,16.25,5',
).rows as [BillRow];
const dolo: Option = { id: 1, code: 'MED-1', name: 'Dolo 650', type: 'MEDICINE', unit: 'Strip' };

describe('issues', () => {
  it('accepts a complete medicine line', () => {
    expect(issues(good, 'MEDICINE', TODAY)).toEqual({});
  });

  it.each([
    [{ mfgDate: '2027-02-01' }, 'mfgDate'],
    [{ mfgDate: '2026-05-01', expiryDate: '2026-05-01' }, 'mfgDate'],
    [{ expiryDate: '' }, 'expiryDate'],
    [{ batchNo: ' ' }, 'batchNo'],
    [{ receivedQty: '1.5' }, 'receivedQty'],
    [{ invoiceQty: '0' }, 'invoiceQty'],
    [{ rate: '' }, 'rate'],
    [{ mrp: '1.234' }, 'mrp'],
  ])('%o stops at %s', (change, field) => {
    expect(Object.keys(issues({ ...good, ...change }, 'MEDICINE', TODAY))).toEqual([field]);
  });

  it('asks no batch or expiry of a general item', () => {
    expect(issues({ ...good, batchNo: '', expiryDate: '' }, 'GENERAL', TODAY)).toEqual({});
  });
});

describe('stages', () => {
  it('sorts lines into choose, new, check and ready', () => {
    const lines = toLines(
      [good, good, good, { ...good, rate: '' }],
      [
        { how: 'NAME', item: dolo, suggestions: [] },
        { how: null, item: null, suggestions: [dolo] },
        { how: null, item: null, suggestions: [] },
        { how: 'NAME', item: dolo, suggestions: [] },
      ],
    );
    expect(lines.map((l) => stageOf(l, TODAY))).toEqual(['ready', 'choose', 'new', 'fix']);
  });
});

describe('fill', () => {
  const [line] = toLines([good], [{ how: null, item: null, suggestions: [] }]);
  const d = line?.fresh as NewDetails;
  const values = { gst: '12', unit: 'Bottle', reorder: '10' };

  it('fills only the blank boxes, or replaces what is there when asked to', () => {
    expect(fill(d, values, 'blank')).toMatchObject({ gst: '5', unit: 'Strip', reorder: '10' });
    expect(fill(d, values, 'all')).toMatchObject(values);
    expect(fill(d, { ...values, gst: '' }, 'selected')).toMatchObject({ gst: '5', unit: 'Bottle' });
  });
});

describe('new items', () => {
  it('takes from the bill only what it says and asks for the rest', () => {
    const [line] = toLines([good], [{ how: null, item: null, suggestions: [] }]);
    const d = line?.fresh as NewDetails;
    expect(d).toMatchObject({ form: 'Tablet', unit: 'Strip', gst: '5', reorder: '' });
    expect(missing(d)).toEqual(['manufacturer', 'strength']);
    const full = {
      ...d,
      reorder: '20',
      manufacturer: 'M',
      strength: '650 mg',
    };
    expect(missing(full)).toEqual([]);
    expect(newItem(full, '3004')).toMatchObject({ hsnCode: '3004', gstPct: '5' });
    expect(missing({ ...full, reorder: '' })).toEqual([]);
    expect(newItem({ ...full, reorder: '' }, '').reorderLevel).toBe('0');
    expect(missing({ ...full, reorder: '-5' })).toEqual(['reorder']);
    expect(missing({ ...full, type: 'GENERAL', generic: '', strength: '' })).toEqual([]);
  });
});
