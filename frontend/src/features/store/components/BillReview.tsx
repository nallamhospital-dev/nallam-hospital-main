import { useMutation, useQueryClient } from '@tanstack/react-query';
import { ArrowRight, CircleCheck, PackagePlus, Plus, Search, Trash2, X } from 'lucide-react';
import { memo, useCallback, useMemo, useState, type ClipboardEvent } from 'react';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { FORMS, GST_RATES, UNITS } from '@/shared/lib/itemLists';
import { itemName } from '@/shared/lib/itemName';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { addItems, problem, rememberNames, STORE_KEY, ymd, type Option } from '../api';
import {
  fill,
  issues,
  missing,
  newItem,
  sameName,
  stageOf,
  type Field,
  type FillMode,
  type Line,
  type NewDetails,
  type Stage,
} from '../billCheck';
import { ItemFinder } from './ItemFinder';

const STAGES: readonly { id: Stage; label: string; help: string }[] = [
  {
    id: 'choose',
    label: 'Choose the item',
    help: "These look like items you have, but we are not sure. Pick the right one and we will remember it for this supplier's next bill.",
  },
  {
    id: 'new',
    label: 'New items',
    help: 'These are not in your Item List yet. Fill in the details once and they match by themselves next time.',
  },
  {
    id: 'fix',
    label: 'Check details',
    help: 'The item is known, but something on the bill needs a correction.',
  },
  { id: 'ready', label: 'Ready', help: 'Matched and complete. Nothing to do here.' },
];

const HOW = { REMEMBERED: 'Remembered', CODE: 'Same code', NAME: 'Same name' } as const;

const FIELDS: readonly [Field, string, string][] = [
  ['batchNo', 'Batch', 'text'],
  ['mfgDate', 'Mfg', 'date'],
  ['expiryDate', 'Expiry', 'date'],
  ['invoiceQty', 'Invoice qty', 'number'],
  ['receivedQty', 'Received', 'number'],
  ['rate', 'Rate', 'number'],
  ['mrp', 'MRP', 'number'],
];

/** Column widths of the Item List, for values pasted past an input's own limit. */
const LONGEST: Partial<Record<keyof NewDetails, number>> = {
  name: 120,
  generic: 160,
  strength: 40,
  reorder: 11,
};

type Patch = (key: number, change: (l: Line) => Line) => void;

const onBill = (l: Line) =>
  [l.row.batchNo && `Batch ${l.row.batchNo}`, l.row.receivedQty && `Qty ${l.row.receivedQty}`]
    .filter(Boolean)
    .join(' · ');

function RemoveLine({ line, onRemove }: { line: Line; onRemove: (key: number) => void }) {
  return (
    <Button
      variant="ghost"
      size="sm"
      aria-label={`Leave out ${line.row.name}`}
      title="Leave this line out"
      onClick={() => {
        onRemove(line.key);
      }}
    >
      <Trash2 aria-hidden="true" />
    </Button>
  );
}

const ChooseCard = memo(function ChooseCard({
  line,
  patch,
  onRemove,
}: {
  line: Line;
  patch: Patch;
  onRemove: (key: number) => void;
}) {
  const [searching, setSearching] = useState(line.suggestions.length === 0);
  const pick = (item: Option) => {
    patch(line.key, (l) => ({ ...l, item, how: null, chosen: true }));
  };
  return (
    <li className="bi-choose">
      <div className="bi-name">
        <span className="muted small">On the bill</span>
        <strong>{line.row.name}</strong>
        <span className="muted small">{onBill(line)}</span>
      </div>
      <ArrowRight className="bi-arrow" aria-hidden="true" />
      <div className="bi-options" role="group" aria-label={`Which item is ${line.row.name}?`}>
        {line.suggestions.map((o) => (
          <button
            key={o.id}
            type="button"
            className="bi-option"
            onClick={() => {
              pick(o);
            }}
          >
            <strong>{o.name}</strong>
            <span className="muted small">
              {o.code} · {o.unit}
            </span>
          </button>
        ))}
        {searching ? (
          <ItemFinder
            label={`Find the item for ${line.row.name}`}
            placeholder="Type a name or code…"
            onPick={pick}
          />
        ) : null}
        <div className="row">
          {searching ? null : (
            <Button
              variant="ghost"
              size="sm"
              onClick={() => {
                setSearching(true);
              }}
            >
              <Search aria-hidden="true" />
              Search another
            </Button>
          )}
          <Button
            variant="ghost"
            size="sm"
            onClick={() => {
              patch(line.key, (l) => ({ ...l, isNew: true }));
            }}
          >
            <Plus aria-hidden="true" />
            None of these, it is new
          </Button>
        </div>
      </div>
      <RemoveLine line={line} onRemove={onRemove} />
    </li>
  );
});

const NewRow = memo(function NewRow({
  line,
  selected,
  onSelect,
  patch,
  onPaste,
  onRemove,
}: {
  line: Line;
  selected: boolean;
  onSelect: (key: number, on: boolean) => void;
  patch: Patch;
  onPaste: (key: number, field: keyof NewDetails, values: string[]) => void;
  onRemove: (key: number) => void;
}) {
  const d = line.fresh;
  const gaps = missing(d);
  const set = (field: keyof NewDetails, value: string) => {
    patch(line.key, (l) => ({ ...l, fresh: { ...l.fresh, [field]: value } }));
  };
  const text = (field: keyof NewDetails, label: string, max: number, placeholder = '') => (
    <input
      className="input input-sm"
      aria-label={`${label} for ${line.row.name}`}
      maxLength={max}
      placeholder={placeholder}
      value={d[field]}
      onChange={(e) => {
        set(field, e.target.value);
      }}
      onPaste={(e: ClipboardEvent<HTMLInputElement>) => {
        const values = e.clipboardData
          .getData('text')
          .replace(/\r?\n$/, '')
          .split(/\r?\n/);
        if (values.length < 2) return;
        e.preventDefault();
        onPaste(line.key, field, values);
      }}
    />
  );
  const choice = (field: keyof NewDetails, label: string, options: readonly string[]) => (
    <select
      className="input input-sm"
      aria-label={`${label} for ${line.row.name}`}
      value={d[field]}
      onChange={(e) => {
        set(field, e.target.value);
      }}
    >
      <option value="">Choose…</option>
      {options.map((o) => (
        <option key={o}>{o}</option>
      ))}
    </select>
  );
  const general = d.type === 'GENERAL';
  return (
    <tr>
      <td className="bi-state">
        <input
          type="checkbox"
          aria-label={`Select ${line.row.name}`}
          checked={selected}
          onChange={(e) => {
            onSelect(line.key, e.target.checked);
          }}
        />
        {gaps.length ? (
          <span className="bi-dot" title={`${String(gaps.length)} to fill`} />
        ) : (
          <CircleCheck className="bi-ok" aria-label="Complete" />
        )}
      </td>
      <td className="bi-wide">{text('name', 'Item name', 120)}</td>
      <td>
        <select
          className="input input-sm"
          aria-label={`Type for ${line.row.name}`}
          value={d.type}
          onChange={(e) => {
            set('type', e.target.value);
          }}
        >
          <option value="MEDICINE">Medicine</option>
          <option value="CONSUMABLE">Consumable</option>
          <option value="GENERAL">General</option>
        </select>
      </td>
      <td className="bi-wide">
        {general ? null : text('generic', 'Generic name', 160, 'e.g. Paracetamol')}
      </td>
      <td>{general ? null : text('strength', 'Strength', 40, 'e.g. 500 mg')}</td>
      <td className="bi-wide">{text('manufacturer', 'Manufacturer', 100)}</td>
      <td>{general ? null : choice('form', 'Form', FORMS)}</td>
      <td>{choice('unit', 'Unit', UNITS)}</td>
      <td>{choice('gst', 'GST %', GST_RATES)}</td>
      <td className="bi-num">{text('reorder', 'Reorder level', 11)}</td>
      <td className="bi-actions">
        <Button
          variant="ghost"
          size="sm"
          aria-label={`${line.row.name} is already in the Item List`}
          title="It is already in our list: find it"
          onClick={() => {
            patch(line.key, (l) => ({ ...l, isNew: false }));
          }}
        >
          <Search aria-hidden="true" />
        </Button>
        <RemoveLine line={line} onRemove={onRemove} />
      </td>
    </tr>
  );
});

function NewItems({
  lines,
  all,
  setLines,
  patch,
  onRemove,
}: {
  lines: Line[];
  all: Line[];
  setLines: (change: (xs: Line[]) => Line[]) => void;
  patch: Patch;
  onRemove: (key: number) => void;
}) {
  const me = useCurrentUser().data;
  const toast = useToast();
  const queryClient = useQueryClient();
  const [gst, setGst] = useState('');
  const [unit, setUnit] = useState('');
  const [reorder, setReorder] = useState('');
  const [ticked, setTicked] = useState<ReadonlySet<number>>(new Set());
  const unique = lines.filter((l, i) => lines.findIndex((x) => sameBill(x, l)) === i);
  const selected = unique.filter((l) => ticked.has(l.key));
  const complete = unique.filter((l) => missing(l.fresh).length === 0);
  const save = useMutation({
    mutationFn: async (wanted: Line[]) => ({
      wanted,
      saved: await addItems(wanted.map((l) => newItem(l.fresh, l.row.hsn))),
    }),
    onSuccess: ({ wanted, saved }) => {
      setLines((xs) =>
        xs.map((x) => {
          const at = x.item || !x.isNew ? -1 : wanted.findIndex((w) => sameBill(w, x));
          const made = saved[at];
          const from = wanted[at];
          if (!made || !from) return x;
          return {
            ...x,
            chosen: true,
            item: {
              id: made.id,
              code: made.code,
              name: itemName(from.fresh.name, from.fresh.strength),
              type: from.fresh.type,
              unit: from.fresh.unit,
            },
          };
        }),
      );
      void queryClient.invalidateQueries({ queryKey: [...STORE_KEY, 'items'] });
      toast(
        `${String(saved.length)} new ${saved.length === 1 ? 'item' : 'items'} added to the Item List.`,
        'success',
      );
    },
  });

  const onSelect = useCallback((key: number, on: boolean) => {
    setTicked((old) => {
      const next = new Set(old);
      if (on) next.add(key);
      else next.delete(key);
      return next;
    });
  }, []);
  const fillLines = (mode: FillMode) => {
    const from = mode === 'selected' ? selected : unique;
    setLines((xs) =>
      xs.map((x) =>
        !x.item && x.isNew && from.some((l) => sameBill(l, x))
          ? { ...x, fresh: fill(x.fresh, { gst, unit, reorder }, mode) }
          : x,
      ),
    );
  };
  const nothing = !gst && !unit && !reorder;

  const onPaste = useCallback(
    (key: number, field: keyof NewDetails, values: string[]) => {
      const keys = unique.map((l) => l.key);
      const start = keys.indexOf(key);
      setLines((xs) =>
        xs.map((x) => {
          const at = keys.indexOf(x.key) - start;
          const value = at >= 0 && keys.includes(x.key) ? values[at] : undefined;
          return value === undefined
            ? x
            : {
                ...x,
                fresh: { ...x.fresh, [field]: value.trim().slice(0, LONGEST[field] ?? 100) },
              };
        }),
      );
    },
    [unique, setLines],
  );

  if (!hasPermission(me, 'medicine.manage'))
    return (
      <Alert tone="warning">
        Your account cannot add items. Ask the store in-charge to add these to the Item List, then
        import the bill again: {unique.map((l) => l.row.name).join(', ')}
      </Alert>
    );

  return (
    <>
      <div className="bi-fill">
        <strong>Fill many at once</strong>
        <select
          className="input input-sm"
          aria-label="GST % to fill"
          value={gst}
          onChange={(e) => {
            setGst(e.target.value);
          }}
        >
          <option value="">GST %</option>
          {GST_RATES.map((g) => (
            <option key={g} value={g}>
              {g}%
            </option>
          ))}
        </select>
        <select
          className="input input-sm"
          aria-label="Unit to fill"
          value={unit}
          onChange={(e) => {
            setUnit(e.target.value);
          }}
        >
          <option value="">Unit</option>
          {UNITS.map((u) => (
            <option key={u}>{u}</option>
          ))}
        </select>
        <input
          className="input input-sm"
          type="number"
          min="0"
          aria-label="Reorder level to fill"
          placeholder="Reorder level"
          value={reorder}
          onChange={(e) => {
            setReorder(e.target.value);
          }}
        />
        <Button
          size="sm"
          variant="primary"
          disabled={nothing}
          title="Only the empty boxes. What is already filled stays."
          onClick={() => {
            fillLines('blank');
          }}
        >
          Fill blanks
        </Button>
        <Button
          size="sm"
          disabled={nothing || selected.length === 0}
          title="Replaces the values in the rows you ticked"
          onClick={() => {
            fillLines('selected');
          }}
        >
          Fill selected ({selected.length})
        </Button>
        <Button
          size="sm"
          disabled={nothing}
          title="Replaces the values in every row"
          onClick={() => {
            fillLines('all');
          }}
        >
          Fill all ({unique.length})
        </Button>
        <span className="muted small">
          Fill blanks keeps what is already there. Fill selected and Fill all replace it. Tip: copy
          a column from Excel and paste it into the first box. It fills downwards. Reorder level can
          stay blank: it is saved as 0 (no low-stock warning).
        </span>
      </div>
      {save.error ? <Alert tone="danger">{problem(save.error)}</Alert> : null}
      <div className="table-scroll bi-scroll">
        <table className="table dense bi-new">
          <thead>
            <tr>
              <th className="bi-state">
                <input
                  type="checkbox"
                  aria-label="Select all new items"
                  checked={unique.length > 0 && selected.length === unique.length}
                  onChange={(e) => {
                    setTicked(new Set(e.target.checked ? unique.map((l) => l.key) : []));
                  }}
                />
              </th>
              <th>Item name *</th>
              <th>Type</th>
              <th>Generic name</th>
              <th>Strength *</th>
              <th>Manufacturer *</th>
              <th>Form</th>
              <th>Unit *</th>
              <th>GST % *</th>
              <th>Reorder</th>
              <th aria-label="Actions" />
            </tr>
          </thead>
          <tbody>
            {unique.map((l) => (
              <NewRow
                key={l.key}
                line={l}
                selected={ticked.has(l.key)}
                onSelect={onSelect}
                patch={patch}
                onPaste={onPaste}
                onRemove={onRemove}
              />
            ))}
          </tbody>
        </table>
      </div>
      <div className="bi-bar">
        <span className="muted small">
          {complete.length} of {unique.length} filled in
          {all.length > lines.length ? '. You can finish the rest later.' : ''}
        </span>
        <Button
          variant="primary"
          disabled={complete.length === 0}
          busy={save.isPending}
          onClick={() => {
            save.mutate(complete);
          }}
        >
          <PackagePlus aria-hidden="true" />
          Add {complete.length || ''} to Item List
        </Button>
      </div>
    </>
  );
}

/** Two batches of one new medicine are one new item. */
const sameBill = (a: Line, b: Line) => sameName(a.row.name, b.row.name);

const FixRow = memo(function FixRow({
  line,
  today,
  patch,
  onRemove,
}: {
  line: Line;
  today: string;
  patch: Patch;
  onRemove: (key: number) => void;
}) {
  const [draft, setDraft] = useState(line.row);
  const type = line.item?.type ?? 'MEDICINE';
  const wrong = issues(draft, type, today);
  const start = issues(line.row, type, today);
  const good = Object.keys(wrong).length === 0;
  return (
    <tr>
      <td className="bi-wide">
        <strong>{line.item?.name}</strong>
        <div className="cell-sub">{line.row.name}</div>
      </td>
      {FIELDS.map(([field, label, kind]) => (
        <td key={field}>
          {start[field] || field === 'expiryDate' || field === 'mfgDate' ? (
            <>
              <input
                className={`input input-sm${wrong[field] ? ' is-invalid' : ''}`}
                type={kind}
                aria-label={`${label} for ${line.row.name}`}
                aria-invalid={wrong[field] ? true : undefined}
                value={draft[field]}
                onChange={(e) => {
                  setDraft((r) => ({ ...r, [field]: e.target.value }));
                }}
              />
              {wrong[field] ? <div className="field-error">{wrong[field]}</div> : null}
            </>
          ) : (
            draft[field]
          )}
        </td>
      ))}
      <td className="bi-actions">
        <Button
          size="sm"
          disabled={!good}
          aria-label={`Done with ${line.row.name}`}
          onClick={() => {
            patch(line.key, (l) => ({ ...l, row: draft }));
          }}
        >
          Done
        </Button>
        <RemoveLine line={line} onRemove={onRemove} />
      </td>
    </tr>
  );
});

export interface Reviewing {
  fileName: string;
  unread: string[];
  lab: string[];
  lines: Line[];
}

/**
 * The review of an imported bill. Lines sort themselves into what still needs a person and what is
 * ready; the ready ones can go on the bill at any time, so one doubtful line never holds up the rest.
 */
export function BillReview({
  bill,
  supplierId,
  onAdd,
  onClose,
}: {
  bill: Reviewing;
  supplierId: number;
  onAdd: (lines: Line[]) => void;
  onClose: () => void;
}) {
  const toast = useToast();
  const [today] = useState(() => ymd(new Date()));
  const [lines, setLines] = useState(bill.lines);
  const [wanted, setWanted] = useState<Stage | null>(null);
  const [leaving, setLeaving] = useState(false);
  const by = useMemo(() => {
    const out: Record<Stage, Line[]> = { choose: [], new: [], fix: [], ready: [] };
    for (const l of lines) out[stageOf(l, today)].push(l);
    return out;
  }, [lines, today]);
  const tab =
    wanted && by[wanted].length ? wanted : (STAGES.find((s) => by[s.id].length)?.id ?? 'ready');
  const ready = by.ready.length;
  const left = lines.length - ready;
  const futureMfg = by.fix.filter((l) => l.row.mfgDate > today);

  const patch = useCallback<Patch>((key, change) => {
    setLines((xs) => xs.map((x) => (x.key === key ? change(x) : x)));
  }, []);
  const remove = useCallback((key: number) => {
    setLines((xs) => xs.filter((x) => x.key !== key));
  }, []);

  const add = () => {
    const chosen = by.ready.flatMap((l) =>
      l.chosen && l.item ? [{ name: l.row.name, itemId: l.item.id }] : [],
    );
    if (chosen.length)
      rememberNames(supplierId, chosen).catch(() => {
        toast('The names could not be remembered for the next bill.', 'info');
      });
    onAdd(by.ready);
    if (left === 0) onClose();
    else setLines((xs) => xs.filter((x) => !by.ready.includes(x)));
  };

  return (
    <div className="bi">
      <div className="bi-head">
        <div className="bi-title">
          <h3 aria-live="polite">
            {lines.length === 0
              ? 'Nothing left to import'
              : left === 0
                ? `All ${String(lines.length)} items are ready`
                : `${String(ready)} of ${String(lines.length)} items are ready`}
          </h3>
          <span className="muted small">
            {left ? `${String(left)} need a quick look · ` : ''}
            {bill.fileName}
          </span>
        </div>
        <div className="row">
          {leaving ? (
            <>
              <span className="small">Leave this import?</span>
              <Button size="sm" variant="danger" onClick={onClose}>
                Yes, leave
              </Button>
              <Button
                size="sm"
                onClick={() => {
                  setLeaving(false);
                }}
              >
                Stay
              </Button>
            </>
          ) : (
            <Button
              variant="ghost"
              onClick={() => {
                if (lines.length) setLeaving(true);
                else onClose();
              }}
            >
              <X aria-hidden="true" />
              Close import
            </Button>
          )}
          <Button variant="primary" disabled={ready === 0} onClick={add}>
            <CircleCheck aria-hidden="true" />
            Add {ready || ''} to the bill
          </Button>
        </div>
      </div>
      <progress
        className="bi-progress"
        aria-label="Items ready"
        max={Math.max(lines.length, 1)}
        value={ready}
      />
      {bill.lab.length ? (
        <Alert tone="warning">
          Left out, because the Central Store cannot receive lab items yet: {bill.lab.join(', ')}
        </Alert>
      ) : null}
      {bill.unread.length ? (
        <Alert tone="info">
          These columns of the file are not used: {bill.unread.join(', ')}. Check them against the
          paper bill.
        </Alert>
      ) : null}
      <div className="tabs" role="group" aria-label="Import steps">
        {STAGES.filter((s) => by[s.id].length).map((s) => (
          <button
            key={s.id}
            type="button"
            className={tab === s.id ? 'tab active' : 'tab'}
            aria-pressed={tab === s.id}
            onClick={() => {
              setWanted(s.id);
            }}
          >
            {s.label}
            <span className="tab-count">{by[s.id].length}</span>
          </button>
        ))}
      </div>
      {lines.length ? (
        <p className="muted small bi-help">{STAGES.find((s) => s.id === tab)?.help}</p>
      ) : null}
      {tab === 'choose' ? (
        <ul className="bi-list">
          {by.choose.map((l) => (
            <ChooseCard key={l.key} line={l} patch={patch} onRemove={remove} />
          ))}
        </ul>
      ) : null}
      {tab === 'new' ? (
        <NewItems lines={by.new} all={lines} setLines={setLines} patch={patch} onRemove={remove} />
      ) : null}
      {tab === 'fix' ? (
        <>
          {futureMfg.length > 1 ? (
            <div className="bi-fill">
              <span>
                <strong>{futureMfg.length} lines</strong> have a manufacture date in the future. The
                date is optional.
              </span>
              <Button
                size="sm"
                onClick={() => {
                  setLines((xs) =>
                    xs.map((x) =>
                      futureMfg.includes(x) ? { ...x, row: { ...x.row, mfgDate: '' } } : x,
                    ),
                  );
                }}
              >
                Leave it blank on all {futureMfg.length}
              </Button>
            </div>
          ) : null}
          <div className="table-scroll bi-scroll">
            <table className="table dense">
              <thead>
                <tr>
                  <th>Item</th>
                  {FIELDS.map(([f, label]) => (
                    <th key={f}>{label}</th>
                  ))}
                  <th aria-label="Actions" />
                </tr>
              </thead>
              <tbody>
                {by.fix.map((l) => (
                  <FixRow
                    key={`${String(l.key)} ${l.row.mfgDate}`}
                    line={l}
                    today={today}
                    patch={patch}
                    onRemove={remove}
                  />
                ))}
              </tbody>
            </table>
          </div>
        </>
      ) : null}
      {tab === 'ready' && ready ? (
        <div className="table-scroll bi-scroll">
          <table className="table dense">
            <thead>
              <tr>
                <th>On the bill</th>
                <th>Your item</th>
                <th>Batch</th>
                <th>Expiry</th>
                <th className="ta-right">Received</th>
                <th className="ta-right">Rate</th>
                <th className="ta-right">MRP</th>
                <th aria-label="Actions" />
              </tr>
            </thead>
            <tbody>
              {by.ready.map((l) => (
                <tr key={l.key}>
                  <td>{l.row.name}</td>
                  <td>
                    <strong>{l.item?.name}</strong>{' '}
                    <Badge tone="success">{l.how ? HOW[l.how] : 'Chosen by you'}</Badge>
                  </td>
                  <td>{l.row.batchNo}</td>
                  <td>{l.row.expiryDate}</td>
                  <td className="ta-right">{l.row.receivedQty}</td>
                  <td className="ta-right">{l.row.rate}</td>
                  <td className="ta-right">{l.row.mrp}</td>
                  <td className="bi-actions">
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label={`Change the item for ${l.row.name}`}
                      onClick={() => {
                        patch(l.key, (x) => ({ ...x, item: null, isNew: false }));
                        setWanted('choose');
                      }}
                    >
                      Change
                    </Button>
                    <RemoveLine line={l} onRemove={remove} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : null}
    </div>
  );
}
