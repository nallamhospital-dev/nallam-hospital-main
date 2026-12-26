import { readXlsx } from './xlsx';

/** One line of a supplier's bill, as read from the file. Dates are yyyy-mm-dd; '' means not given. */
export interface BillRow {
  fileRow: number;
  name: string;
  code: string;
  batchNo: string;
  mfgDate: string;
  expiryDate: string;
  invoiceQty: string;
  receivedQty: string;
  rate: string;
  mrp: string;
  generic: string;
  strength: string;
  manufacturer: string;
  hsn: string;
  gst: string;
  type: string;
}

export interface BillFile {
  rows: BillRow[];
  /** Columns of the file the import does not use, so nothing is dropped silently. */
  unread: string[];
  /** Lab items: the Central Store cannot receive them (05-store.md rule 2). */
  lab: string[];
}

type Column = Exclude<keyof BillRow, 'fileRow'>;

export const MAX_ROWS = 200;
const MAX_BYTES = 5 * 1024 * 1024;

const HEAD: Record<Column, string[]> = {
  name: [
    'item',
    'product',
    'medicine',
    'description',
    'name',
    'item name',
    'product name',
    'medicine name',
    'particulars',
    'item description',
    'product description',
    'name of item',
  ],
  code: ['code', 'item code', 'product code', 'medicine code', 'barcode'],
  batchNo: ['batch', 'batch no', 'batch number', 'batchno', 'b no'],
  mfgDate: ['mfg', 'mfd', 'mfg date', 'mfg dt', 'manufacture date', 'manufacturing date'],
  expiryDate: ['exp', 'expiry', 'exp date', 'expiry date', 'exp dt', 'expiry dt'],
  invoiceQty: ['qty', 'quantity', 'invoice qty', 'billed qty', 'bill qty', 'qnty'],
  receivedQty: ['received', 'received qty', 'recd qty'],
  rate: ['rate', 'ptr', 'purchase rate', 'pur rate', 'p rate', 'price'],
  mrp: ['mrp', 'm r p'],
  generic: ['generic', 'generic name', 'composition', 'salt'],
  strength: ['strength'],
  manufacturer: ['manufacturer', 'mfr', 'company', 'maker'],
  hsn: ['hsn', 'hsn code'],
  gst: ['gst', 'gst rate', 'gst per'],
  type: ['type', 'item type'],
};
// Worked out from quantity and rate, or only a row counter: leaving them out loses nothing.
const DERIVED = ['amount', 'total', 'value', 's no', 'sl no', 'sr no', 'no'];

const norm = (h: string) =>
  h
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, ' ')
    .trim();
/** "Rate (PTR Rs)" and "MRP (Rs)" are the same columns as "Rate" and "MRP". */
const bare = (h: string) => norm(h.replace(/\([^)]*\)/g, ' '));

function splitLine(line: string): string[] {
  const out: string[] = [];
  let cur = '';
  let quoted = false;
  for (let i = 0; i < line.length; i++) {
    const ch = line.charAt(i);
    if (ch === '"') {
      if (quoted && line.charAt(i + 1) === '"') {
        cur += '"';
        i++;
      } else quoted = !quoted;
    } else if ((ch === ',' || ch === '\t' || ch === ';') && !quoted) {
      out.push(cur.trim());
      cur = '';
    } else cur += ch;
  }
  out.push(cur.trim());
  return out;
}

const MONTHS = 'jan feb mar apr may jun jul aug sep oct nov dec'.split(' ');
const fullYear = (y: string) => (y.length === 2 ? 2000 + Number(y) : Number(y));

function iso(y: number, mo: number, d: number): string {
  const at = new Date(Date.UTC(y, mo - 1, d));
  return at.getUTCFullYear() === y && at.getUTCMonth() === mo - 1 && at.getUTCDate() === d
    ? at.toISOString().slice(0, 10)
    : '';
}

/**
 * Day dates, month-only dates (01/2028, Jan-28) and Excel's own date numbers. A month-only expiry
 * is good until the last day of that month; a month-only manufacture date is its first day.
 */
export function billDate(text: string, endOfMonth = false): string {
  const v = text.trim();
  if (/^\d{5}(\.\d+)?$/.test(v))
    return new Date(Math.floor(Number(v) - 25569) * 86_400_000).toISOString().slice(0, 10);
  let m = /^(\d{4})-(\d{1,2})-(\d{1,2})/.exec(v);
  if (m) return iso(Number(m[1]), Number(m[2]), Number(m[3]));
  m = /^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4}|\d{2})$/.exec(v);
  if (m) return iso(fullYear(m[3] ?? ''), Number(m[2]), Number(m[1]));
  let year = 0;
  let month = 0;
  m = /^(\d{1,2})[/.-](\d{4}|\d{2})$/.exec(v);
  if (m) {
    month = Number(m[1]);
    year = fullYear(m[2] ?? '');
  } else {
    m = /^([a-z]{3})[a-z]*[\s/.'-]*(\d{4}|\d{2})$/i.exec(v);
    if (m) {
      month = MONTHS.indexOf((m[1] ?? '').toLowerCase()) + 1;
      year = fullYear(m[2] ?? '');
    }
  }
  if (month < 1 || month > 12) return '';
  return iso(year, month, endOfMonth ? new Date(Date.UTC(year, month, 0)).getUTCDate() : 1);
}

function amount(text: string): string {
  const v = text.replace(/₹|rs\.?|[,%\s]/gi, '');
  return /^\d+(\.\d+)?$/.test(v) ? v : '';
}

/** The header may sit under the firm's name; the first row with an item and a quantity is used. */
export function readBill(table: string[][]): BillFile {
  const find = (row: string[], c: Column) =>
    row.findIndex((h) => HEAD[c].includes(norm(h)) || HEAD[c].includes(bare(h)));
  const at = table
    .slice(0, 30)
    .findIndex((r) => (find(r, 'name') >= 0 || find(r, 'code') >= 0) && find(r, 'invoiceQty') >= 0);
  if (at < 0) {
    throw new Error(
      table.some((r) => r.some(Boolean))
        ? 'We could not find the item and quantity columns. The file needs a heading row with names like "Item" and "Qty".'
        : 'This file is empty.',
    );
  }
  const head = table[at] ?? [];
  const col = Object.fromEntries(
    (Object.keys(HEAD) as Column[]).map((c) => [c, find(head, c)]),
  ) as Record<Column, number>;
  const rows: BillRow[] = [];
  const lab: string[] = [];
  table.slice(at + 1).forEach((cells, i) => {
    const get = (c: Column) => (cells[col[c]] ?? '').trim();
    const name = get('name') || get('code');
    if (!name || (/^(total|grand total|sub ?total|net amount)/i.test(name) && !get('batchNo')))
      return;
    if (/^lab/i.test(get('type'))) {
      lab.push(name);
      return;
    }
    const qty = amount(get('invoiceQty'));
    rows.push({
      fileRow: at + i + 2,
      name: name.slice(0, 160),
      code: get('code').slice(0, 40),
      batchNo: get('batchNo').slice(0, 40),
      mfgDate: billDate(get('mfgDate')),
      expiryDate: billDate(get('expiryDate'), true),
      invoiceQty: qty,
      receivedQty: amount(get('receivedQty')) || qty,
      rate: amount(get('rate')),
      mrp: amount(get('mrp')),
      generic: get('generic').slice(0, 160),
      strength: get('strength').slice(0, 40),
      manufacturer: get('manufacturer').slice(0, 100),
      hsn: get('hsn'),
      gst: amount(get('gst')),
      type: get('type'),
    });
  });
  if (!rows.length)
    throw new Error(
      lab.length
        ? 'This file has only lab items. The Central Store cannot receive lab items yet.'
        : 'The file has a heading row but no items under it.',
    );
  if (rows.length > MAX_ROWS)
    throw new Error(
      `This file has ${String(rows.length)} items. One bill can hold ${String(MAX_ROWS)}; split the file and import each part as its own bill.`,
    );
  const used = new Set(Object.values(col));
  const unread = head.filter((h, i) => h !== '' && !used.has(i) && !DERIVED.includes(bare(h)));
  return { rows, unread, lab };
}

export function readBillText(text: string): BillFile {
  return readBill(
    text
      .replace(/^\uFEFF/, '')
      .split(/\r?\n/)
      .map(splitLine),
  );
}

export async function readBillFile(file: File): Promise<BillFile> {
  if (file.size > MAX_BYTES) throw new Error('This file is larger than 5 MB.');
  if (/\.xls$/i.test(file.name))
    throw new Error(
      'Old Excel (.xls) files cannot be read. Save it as .xlsx or CSV and try again.',
    );
  if (/\.xlsx$/i.test(file.name)) return readBill(await readXlsx(await file.arrayBuffer()));
  return readBillText(await file.text());
}
