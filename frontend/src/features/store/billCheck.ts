import { FORMS } from '@/shared/lib/itemLists';
import type { Match, NewItem, Option } from './api';
import type { BillRow } from './billFile';

export type NewType = 'MEDICINE' | 'CONSUMABLE' | 'GENERAL';

/** What a person fills in for an item we do not have yet. */
export interface NewDetails {
  type: NewType;
  name: string;
  generic: string;
  strength: string;
  manufacturer: string;
  form: string;
  unit: string;
  gst: string;
  reorder: string;
}

export interface Line {
  key: number;
  row: BillRow;
  item: Option | null;
  how: Match['how'];
  /** The match came from a person, so this supplier's name for it is worth remembering. */
  chosen: boolean;
  suggestions: Option[];
  isNew: boolean;
  fresh: NewDetails;
}

export type Stage = 'choose' | 'new' | 'fix' | 'ready';
export type Field =
  'batchNo' | 'mfgDate' | 'expiryDate' | 'invoiceQty' | 'receivedQty' | 'rate' | 'mrp';

const FORM_WORDS: Record<string, string> = {
  tab: 'Tablet',
  tabs: 'Tablet',
  cap: 'Capsule',
  caps: 'Capsule',
  syp: 'Syrup',
  inj: 'Injection',
  oint: 'Ointment',
};
const IN_STRIPS = ['Tablet', 'Capsule'];

/** Only what the bill itself says; GST and the unit of other forms stay for a person to give. */
function detailsFrom(r: BillRow): NewDetails {
  const words = r.name.toLowerCase().split(/[^a-z]+/);
  const form =
    FORMS.find((f) => words.includes(f.toLowerCase())) ??
    words.map((w) => FORM_WORDS[w]).find((f) => f !== undefined) ??
    '';
  return {
    type: /^consum/i.test(r.type) ? 'CONSUMABLE' : /^gen/i.test(r.type) ? 'GENERAL' : 'MEDICINE',
    name: r.name.slice(0, 120),
    generic: r.generic,
    strength: r.strength,
    manufacturer: r.manufacturer,
    form,
    unit: IN_STRIPS.includes(form) ? 'Strip' : '',
    gst: r.gst === '' ? '' : String(Number(r.gst)),
    reorder: '',
  };
}

export function toLines(rows: BillRow[], matches: Match[]): Line[] {
  return rows.map((row, key) => {
    const m = matches[key];
    const suggestions = m?.suggestions ?? [];
    return {
      key,
      row,
      item: m?.item ?? null,
      how: m?.how ?? null,
      chosen: false,
      suggestions,
      isNew: !m?.item && suggestions.length === 0,
      fresh: detailsFrom(row),
    };
  });
}

const wholeQty = (v: string) => {
  const n = Number(v);
  return v !== '' && Number.isInteger(n) && n >= 1 && n <= 100_000;
};
const money = (v: string) => /^\d+(\.\d{1,2}0*)?$/.test(v);

/** The rules that would refuse the bill at posting (GrnRules.check), told per box and up front. */
export function issues(r: BillRow, type: string, today: string): Partial<Record<Field, string>> {
  const out: Partial<Record<Field, string>> = {};
  if (type !== 'GENERAL' && !r.batchNo.trim()) out.batchNo = 'Enter the batch number';
  if (type === 'MEDICINE' && !r.expiryDate) out.expiryDate = 'Enter the expiry date';
  if (r.mfgDate > today) out.mfgDate = 'This date is in the future';
  else if (r.mfgDate && r.expiryDate && r.mfgDate >= r.expiryDate)
    out.mfgDate = 'This is after the expiry date';
  if (!wholeQty(r.invoiceQty)) out.invoiceQty = 'Enter a whole number';
  if (!wholeQty(r.receivedQty)) out.receivedQty = 'Enter a whole number';
  if (!money(r.rate)) out.rate = r.rate ? 'Use at most 2 decimals' : 'Enter the rate';
  if (r.mrp && !money(r.mrp)) out.mrp = 'Use at most 2 decimals';
  return out;
}

export function stageOf(l: Line, today: string): Stage {
  if (!l.item) return l.isNew ? 'new' : 'choose';
  return Object.keys(issues(l.row, l.item.type, today)).length ? 'fix' : 'ready';
}

export function missing(d: NewDetails): (keyof NewDetails)[] {
  const need: (keyof NewDetails)[] = ['name', 'unit', 'gst', 'reorder'];
  if (d.type !== 'GENERAL') need.push('manufacturer');
  if (d.type === 'MEDICINE') need.push('strength');
  return need.filter((k) =>
    k === 'reorder' ? !/^(\d{1,7}(\.\d{1,3})?)?$/.test(d.reorder.trim()) : d[k].trim() === '',
  );
}

export type FillMode = 'blank' | 'selected' | 'all';

/** Gives many new items the same values. Only "blank" leaves alone what is already there. */
export function fill(
  d: NewDetails,
  values: Pick<NewDetails, 'gst' | 'unit' | 'reorder'>,
  mode: FillMode,
): NewDetails {
  const pick = (field: 'gst' | 'unit' | 'reorder') =>
    values[field] === '' || (mode === 'blank' && d[field].trim() !== '') ? d[field] : values[field];
  return { ...d, gst: pick('gst'), unit: pick('unit'), reorder: pick('reorder') };
}

export const sameName = (a: string, b: string) =>
  a.trim().replace(/\s+/g, ' ').toLowerCase() === b.trim().replace(/\s+/g, ' ').toLowerCase();

export function newItem(d: NewDetails, hsn: string): NewItem {
  return {
    itemType: d.type,
    brandName: d.name.trim(),
    genericName: d.generic.trim(),
    strength: d.strength.trim(),
    form: d.type === 'GENERAL' ? '' : d.form,
    manufacturer: d.manufacturer.trim(),
    category: '',
    unit: d.unit,
    conversion: 1,
    hsnCode: /^\d{4,8}$/.test(hsn) ? hsn : '',
    gstPct: d.gst,
    reorderLevel: d.reorder.trim() || '0',
    version: 0,
  };
}
