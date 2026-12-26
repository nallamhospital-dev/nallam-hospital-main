import { billDate, readBillText } from './billFile';

describe('readBillText', () => {
  it('finds the header under the firm name, reads dates and skips the totals row', () => {
    const { rows, unread } = readBillText(
      [
        'HOSUR PHARMA DISTRIBUTORS,,,,,',
        'Invoice INV-77,,,,,',
        'Item Code,Batch,Expiry,Qty,Rate,MRP',
        'MED-0001,pcm01,30/06/2028,100,2.10,5.00',
        '"Amoxicillin, 500mg",AMX9,2027-09-30,20,8.40,12',
        'Total,,,120,,',
      ].join('\n'),
    );
    expect(unread).toEqual([]);
    expect(rows).toHaveLength(2);
    expect(rows[0]).toMatchObject({
      name: 'MED-0001',
      batchNo: 'pcm01',
      mfgDate: '',
      expiryDate: '2028-06-30',
      invoiceQty: '100',
      receivedQty: '100',
      rate: '2.10',
      mrp: '5.00',
    });
    expect(rows[1]).toMatchObject({ name: 'Amoxicillin, 500mg', expiryDate: '2027-09-30' });
  });

  it("reads headings with units, month-only dates and Excel's byte mark", () => {
    const { rows, unread } = readBillText(
      '\uFEFFItem,Batch,Mfg,Expiry,Invoice qty,Received,Rate (PTR Rs),MRP (Rs),Free,Amount (Rs)\r\n' +
        'Dolo 650 Tablet,D-1,01/2026,02/2028,"1,000",990,12.5,16.25,2,12375.0\r\n',
    );
    expect(rows[0]).toMatchObject({
      name: 'Dolo 650 Tablet',
      mfgDate: '2026-01-01',
      expiryDate: '2028-02-29',
      invoiceQty: '1000',
      receivedQty: '990',
      rate: '12.5',
      mrp: '16.25',
    });
    expect(unread).toEqual(['Free']);
  });

  it('sets lab items aside', () => {
    const { rows, lab } = readBillText(
      'Type,Item,Qty\nLab item,EDTA tube,5\nGeneral,Tissue roll,4',
    );
    expect(lab).toEqual(['EDTA tube']);
    expect(rows.map((r) => [r.name, r.type])).toEqual([['Tissue roll', 'General']]);
    expect(() => readBillText('Type,Item,Qty\nLab item,EDTA tube,5')).toThrow(/only lab items/);
  });

  it('says what is wrong when the file cannot be used', () => {
    expect(() => readBillText('a,b\n1,2')).toThrow(/item and quantity columns/);
    expect(() => readBillText('')).toThrow(/empty/);
    expect(() => readBillText('Item,Qty\n')).toThrow(/no items/);
    expect(() => readBillText('Item,Qty\n' + 'Dolo,1\n'.repeat(201))).toThrow(/201 items/);
  });
});

describe('billDate', () => {
  it.each([
    ['31-01-2028', '2028-01-31'],
    ['Jan-28', '2028-01-31'],
    ['01/28', '2028-01-31'],
    ['46784', '2028-02-01'],
    ['31/02/2028', ''],
    ['13/2028', ''],
    ['soon', ''],
  ])('reads %s as an expiry', (text, date) => {
    expect(billDate(text, true)).toBe(date);
  });
});
