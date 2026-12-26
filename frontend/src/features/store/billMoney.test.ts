import type { Price } from './api';
import { billDiffers, billedTotal, priceChange, priceDoubt } from './billMoney';

const price = (p: Partial<Price>): Price => ({
  itemId: 1,
  gstPct: 5,
  lastRate: 84.75,
  lastDate: '2026-12-01',
  lastSupplier: 'Hosur Pharma',
  ...p,
});

describe('priceChange', () => {
  it('tells how far a rate moved, up or down', () => {
    expect(priceChange('96', price({}))).toMatchObject({ last: 84.75, up: true, pct: '13.3' });
    expect(priceChange('80.00', price({}))).toMatchObject({ up: false, pct: '5.6' });
    expect(priceChange('5', price({ lastRate: 0 }))).toMatchObject({ up: true, pct: '' });
  });

  it.each([
    ['84.75', price({})],
    ['84.750', price({})],
    ['', price({})],
    ['1.234', price({})],
    ['96', price({ lastRate: null, lastDate: null, lastSupplier: null })],
    ['96', undefined],
  ])('says nothing for %s', (rate, p) => {
    expect(priceChange(rate, p)).toBeNull();
  });
});

describe('bill total', () => {
  it('adds GST per line on the billed quantity', () => {
    const rows = [
      { item: { id: 1 }, invoiceQty: '20', rate: '84.75' },
      { item: { id: 2 }, invoiceQty: '3', rate: '0.35' },
      { item: { id: 2 }, invoiceQty: '', rate: '' },
    ];
    const prices = new Map([
      [1, price({})],
      [2, price({ itemId: 2, gstPct: 12 })],
    ]);
    expect(billedTotal(rows, prices)).toBe(1780.93);
  });

  it('ignores rounding to the rupee', () => {
    expect([0.99, -0.5, null, undefined].some(billDiffers)).toBe(false);
    expect([1, -1000].every(billDiffers)).toBe(true);
  });
});

it.each([
  ['84', '60', 'MRP is below the rate'],
  ['0', '60', 'Rate is ₹0. Is it free?'],
  ['84', '84', null],
  ['84', '', null],
  ['', '60', null],
])('asks about rate %s with MRP %s', (rate, mrp, said) => {
  expect(priceDoubt(rate, mrp)).toBe(said);
});
