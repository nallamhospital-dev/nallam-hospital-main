import { parseBillCsv } from './api';

describe('parseBillCsv', () => {
  it('finds the header under the firm name, reads dates and skips the totals row', () => {
    const csv = [
      'HOSUR PHARMA DISTRIBUTORS,,,,,',
      'Invoice INV-77,,,,,',
      'Item Code,Batch,Expiry,Qty,Rate,MRP',
      'MED-0001,pcm01,30/06/2028,100,2.10,5.00',
      '"Amoxicillin, 500mg",AMX9,2027-09-30,20,8.40,12',
      'Total,,,120,,',
    ].join('\n');
    expect(parseBillCsv(csv)).toEqual([
      {
        item: 'MED-0001',
        batchNo: 'pcm01',
        mfgDate: '',
        expiryDate: '2028-06-30',
        invoiceQty: '100',
        receivedQty: '100',
        rate: '2.10',
        mrp: '5.00',
      },
      {
        item: 'Amoxicillin, 500mg',
        batchNo: 'AMX9',
        mfgDate: '',
        expiryDate: '2027-09-30',
        invoiceQty: '20',
        receivedQty: '20',
        rate: '8.40',
        mrp: '12',
      },
    ]);
  });

  it('returns nothing when no header row is found', () => {
    expect(parseBillCsv('a,b\n1,2')).toEqual([]);
  });
});
