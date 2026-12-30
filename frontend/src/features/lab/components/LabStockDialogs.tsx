import { useState } from 'react';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import {
  type ItemForm,
  type ItemKind,
  KIND_TEXT,
  type LabItem,
  type LabRequest,
  qtyText,
  type Shelf,
  type Storage,
  STORAGE_TEXT,
  type UseKind,
} from '../stock';

const number = (t: string) => (/^\d{1,6}(\.\d{1,2})?$/.test(t.trim()) ? Number(t) : null);
const whole = (t: string) => (/^\d{1,6}$/.test(t.trim()) ? Number(t) : null);

function Footer({
  busy,
  ready,
  label,
  onClose,
  onSave,
}: {
  busy: boolean;
  ready: boolean;
  label: string;
  onClose: () => void;
  onSave: () => void;
}) {
  return (
    <>
      <Button onClick={onClose}>Cancel</Button>
      <Button variant="primary" busy={busy} disabled={!ready} onClick={onSave}>
        {label}
      </Button>
    </>
  );
}

/** Ask the store, in packs; the suggested numbers are only a start. */
export function AskDialog({
  lines,
  busy,
  onSave,
  onClose,
}: {
  lines: { shelf: Shelf; packs: number }[];
  busy: boolean;
  onSave: (lines: { itemId: number; qty: number }[], note: string) => void;
  onClose: () => void;
}) {
  const [packs, setPacks] = useState<Record<number, string>>(
    Object.fromEntries(lines.map((l) => [l.shelf.item.id, String(l.packs)])),
  );
  const [note, setNote] = useState('');
  const parsed = lines.map((l) => ({
    itemId: l.shelf.item.id,
    qty: (whole(packs[l.shelf.item.id] ?? '') ?? NaN) * l.shelf.item.packSize,
  }));
  const send = parsed.filter((l) => l.qty > 0);
  const ready = parsed.every((l) => l.qty >= 0 && l.qty <= 5000) && send.length > 0;
  return (
    <Modal
      title="Ask the store"
      subtitle="Enter packs; put 0 to leave an item out."
      onClose={onClose}
      footer={
        <Footer
          busy={busy}
          ready={ready}
          label="Send request"
          onClose={onClose}
          onSave={() => {
            onSave(send, note);
          }}
        />
      }
    >
      <table className="h-table">
        <thead>
          <tr>
            <th>Item</th>
            <th>In lab</th>
            <th>Packs</th>
            <th>Units</th>
          </tr>
        </thead>
        <tbody>
          {lines.map(({ shelf: s }, n) => (
            <tr key={s.item.id}>
              <td>
                <b>{s.item.name}</b>
                <div className="h-line">
                  {s.item.packSize} {s.item.unit} in a {s.item.packLabel}
                </div>
              </td>
              <td>{qtyText(s.qty)}</td>
              <td>
                <input
                  className="h-in"
                  inputMode="numeric"
                  aria-label={`Packs of ${s.item.name}`}
                  value={packs[s.item.id] ?? ''}
                  onChange={(e) => {
                    setPacks((p) => ({ ...p, [s.item.id]: e.target.value }));
                  }}
                />
              </td>
              <td>{Number.isNaN(parsed[n]?.qty) ? '—' : parsed[n]?.qty}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {parsed.some((l) => l.qty > 5000) ? (
        <Alert tone="danger">At most 5,000 units of one item in a request.</Alert>
      ) : null}
      <div className="field mt-2">
        <label htmlFor="ask-note">Note</label>
        <input
          id="ask-note"
          className="input"
          maxLength={200}
          value={note}
          onChange={(e) => {
            setNote(e.target.value);
          }}
        />
      </div>
    </Modal>
  );
}

/** Count what arrived; anything less than sent is a short arrival the store must explain. */
export function ReceiveDialog({
  request,
  busy,
  onSave,
  onClose,
}: {
  request: LabRequest;
  busy: boolean;
  onSave: (lines: { batchId: number; qty: number }[]) => void;
  onClose: () => void;
}) {
  const [got, setGot] = useState<Record<number, string>>(
    Object.fromEntries(request.issued.map((i) => [i.batchId, String(i.issuedQty)])),
  );
  const lines = request.issued.map((i) => ({
    batchId: i.batchId,
    qty: whole(got[i.batchId] ?? '') ?? NaN,
    sent: i.issuedQty,
  }));
  const ready = lines.every((l) => l.qty >= 0 && l.qty <= l.sent);
  return (
    <Modal
      title="Confirm what arrived"
      subtitle={request.requestNo}
      onClose={onClose}
      footer={
        <Footer
          busy={busy}
          ready={ready}
          label="Confirm received"
          onClose={onClose}
          onSave={() => {
            onSave(lines.map(({ batchId, qty }) => ({ batchId, qty })));
          }}
        />
      }
    >
      <table className="h-table">
        <thead>
          <tr>
            <th>Item</th>
            <th>Lot</th>
            <th>Sent</th>
            <th>Received</th>
          </tr>
        </thead>
        <tbody>
          {request.issued.map((i) => (
            <tr key={i.batchId}>
              <td>{i.itemName}</td>
              <td className="mono">{i.batchNo}</td>
              <td>{i.issuedQty}</td>
              <td>
                <input
                  className="h-in"
                  inputMode="numeric"
                  aria-label={`Received of ${i.itemName} ${i.batchNo}`}
                  value={got[i.batchId] ?? ''}
                  onChange={(e) => {
                    setGot((g) => ({ ...g, [i.batchId]: e.target.value }));
                  }}
                />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {lines.some((l) => l.qty < l.sent) ? (
        <Alert tone="warning">
          Less than sent: the store is asked to find or write off the rest.
        </Alert>
      ) : null}
    </Modal>
  );
}

const USES: Record<UseKind, string> = {
  QC: 'QC run',
  REPEAT: 'Repeat test',
  WASTAGE: 'Spilled, damaged or failed',
};

export function UseDialog({
  shelf,
  busy,
  onSave,
  onClose,
}: {
  shelf: Shelf;
  busy: boolean;
  onSave: (u: { itemId: number; qty: number; kind: UseKind; note: string }) => void;
  onClose: () => void;
}) {
  const [kind, setKind] = useState<UseKind>('QC');
  const [qty, setQty] = useState('1');
  const [note, setNote] = useState('');
  const n = number(qty);
  const ready = n !== null && n > 0 && (kind !== 'WASTAGE' || note.trim() !== '');
  return (
    <Modal
      size="sm"
      title="Record use"
      subtitle={shelf.item.name}
      onClose={onClose}
      footer={
        <Footer
          busy={busy}
          ready={ready}
          label="Record"
          onClose={onClose}
          onSave={() => {
            if (n !== null) onSave({ itemId: shelf.item.id, qty: n, kind, note });
          }}
        />
      }
    >
      <p className="muted small">Tests are taken off by themselves when the sample is collected.</p>
      <div className="field mt-1">
        <label htmlFor="use-kind">Used for</label>
        <select
          id="use-kind"
          className="input"
          value={kind}
          onChange={(e) => {
            setKind(e.target.value as UseKind);
          }}
        >
          {(Object.keys(USES) as UseKind[]).map((k) => (
            <option key={k} value={k}>
              {USES[k]}
            </option>
          ))}
        </select>
      </div>
      <div className="field mt-1">
        <label htmlFor="use-qty">Quantity ({shelf.item.unit})</label>
        <input
          id="use-qty"
          className="input"
          inputMode="decimal"
          value={qty}
          onChange={(e) => {
            setQty(e.target.value);
          }}
        />
      </div>
      <div className="field mt-1">
        <label htmlFor="use-note">
          What happened {kind === 'WASTAGE' ? <span className="req">*</span> : null}
        </label>
        <input
          id="use-note"
          className="input"
          maxLength={200}
          value={note}
          onChange={(e) => {
            setNote(e.target.value);
          }}
        />
      </div>
    </Modal>
  );
}

/** Blind count: the system figure is not shown, so what is written is what was seen. */
export function CountDialog({
  shelf,
  busy,
  onSave,
  onClose,
}: {
  shelf: Shelf[];
  busy: boolean;
  onSave: (lines: { itemId: number; qty: number }[]) => void;
  onClose: () => void;
}) {
  const [typed, setTyped] = useState<Record<number, string>>({});
  const filled = shelf.filter((s) => (typed[s.item.id] ?? '').trim() !== '');
  const lines = filled.map((s) => ({
    itemId: s.item.id,
    qty: number(typed[s.item.id] ?? '') ?? NaN,
  }));
  const ready = lines.length > 0 && lines.every((l) => !Number.isNaN(l.qty));
  return (
    <Modal
      title="Count the shelf"
      subtitle="Count what is really there, expired lots too. Leave an item empty to skip it."
      onClose={onClose}
      footer={
        <Footer
          busy={busy}
          ready={ready}
          label={`Submit count${lines.length ? ` (${lines.length})` : ''}`}
          onClose={onClose}
          onSave={() => {
            onSave(lines);
          }}
        />
      }
    >
      <table className="h-table">
        <thead>
          <tr>
            <th>Item</th>
            <th>Stored</th>
            <th>Counted</th>
          </tr>
        </thead>
        <tbody>
          {shelf.map((s) => (
            <tr key={s.item.id}>
              <td>{s.item.name}</td>
              <td>{STORAGE_TEXT[s.item.storage]}</td>
              <td>
                <input
                  className="h-in"
                  inputMode="decimal"
                  aria-label={`Counted ${s.item.name}`}
                  value={typed[s.item.id] ?? ''}
                  onChange={(e) => {
                    setTyped((t) => ({ ...t, [s.item.id]: e.target.value }));
                  }}
                />{' '}
                {s.item.unit}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </Modal>
  );
}

const GST = [0, 5, 12, 18, 28];
const TUBES = ['EDTA', 'PLAIN', 'FLUORIDE', 'URINE'];

export function ItemDialog({
  item,
  busy,
  onSave,
  onClose,
}: {
  item: LabItem | null;
  busy: boolean;
  onSave: (form: ItemForm) => void;
  onClose: () => void;
}) {
  const [f, setF] = useState({
    name: item?.name ?? '',
    kind: item?.kind ?? 'REAGENT',
    unit: item?.unit ?? 'test',
    packLabel: item?.packLabel ?? 'kit',
    packSize: String(item?.packSize ?? ''),
    storage: item?.storage ?? 'ROOM',
    openDays: item?.openDays ? String(item.openDays) : '',
    askLevel: String(item?.askLevel ?? ''),
    keepLevel: String(item?.keepLevel ?? ''),
    storeMin: String(item?.storeMin ?? '0'),
    gstPct: item ? String(item.gstPct) : '',
    container: item?.container ?? 'EDTA',
  });
  const text = (key: keyof typeof f, label: string, required = true) => (
    <div className="field col-4">
      <label htmlFor={`li-${key}`}>
        {label} {required ? <span className="req">*</span> : null}
      </label>
      <input
        id={`li-${key}`}
        className="input"
        maxLength={key === 'name' ? 120 : 12}
        disabled={item !== null && key === 'unit'}
        value={f[key]}
        onChange={(e) => {
          setF((x) => ({ ...x, [key]: e.target.value }));
        }}
      />
    </div>
  );
  const n = {
    packSize: whole(f.packSize),
    askLevel: whole(f.askLevel),
    keepLevel: whole(f.keepLevel),
    storeMin: whole(f.storeMin),
    openDays: f.openDays.trim() ? whole(f.openDays) : 0,
  };
  const levels = n.askLevel !== null && n.keepLevel !== null && n.keepLevel <= n.askLevel;
  const ready =
    f.name.trim() !== '' &&
    f.unit.trim() !== '' &&
    f.packLabel.trim() !== '' &&
    f.gstPct !== '' &&
    Object.values(n).every((v) => v !== null) &&
    !levels;
  return (
    <Modal
      size="lg"
      title={item ? 'Change lab item' : 'Add lab item'}
      subtitle={item?.name}
      onClose={onClose}
      footer={
        <Footer
          busy={busy}
          ready={ready}
          label={item ? 'Save changes' : 'Add item'}
          onClose={onClose}
          onSave={() => {
            onSave({
              version: item?.version ?? 0,
              name: f.name,
              kind: f.kind,
              unit: f.unit,
              packLabel: f.packLabel,
              packSize: n.packSize ?? 1,
              storage: f.storage,
              openDays: n.openDays ? n.openDays : null,
              askLevel: n.askLevel ?? 0,
              keepLevel: n.keepLevel ?? 0,
              storeMin: n.storeMin ?? 0,
              gstPct: Number(f.gstPct),
              container: f.kind === 'TUBE' ? f.container : null,
            });
          }}
        />
      }
    >
      <div className="form-grid">
        {text('name', 'Item name')}
        <div className="field col-4">
          <label htmlFor="li-kind">Kind</label>
          <select
            id="li-kind"
            className="input"
            disabled={item !== null}
            value={f.kind}
            onChange={(e) => {
              setF((x) => ({ ...x, kind: e.target.value as ItemKind }));
            }}
          >
            {(Object.keys(KIND_TEXT) as ItemKind[]).map((k) => (
              <option key={k} value={k}>
                {KIND_TEXT[k]}
              </option>
            ))}
          </select>
        </div>
        {f.kind === 'TUBE' ? (
          <div className="field col-4">
            <label htmlFor="li-container">Which tube</label>
            <select
              id="li-container"
              className="input"
              value={f.container}
              onChange={(e) => {
                setF((x) => ({ ...x, container: e.target.value }));
              }}
            >
              {TUBES.map((t) => (
                <option key={t}>{t}</option>
              ))}
            </select>
          </div>
        ) : (
          text('openDays', 'Usable days after opening', false)
        )}
        {text('unit', 'Counted in')}
        {text('packLabel', 'Comes in a')}
        {text('packSize', 'Units in one pack')}
        {text('askLevel', 'Ask for more at')}
        {text('keepLevel', 'Keep in lab')}
        {text('storeMin', 'Store minimum')}
        <div className="field col-4">
          <label htmlFor="li-storage">Stored at</label>
          <select
            id="li-storage"
            className="input"
            value={f.storage}
            onChange={(e) => {
              setF((x) => ({ ...x, storage: e.target.value as Storage }));
            }}
          >
            {(Object.keys(STORAGE_TEXT) as Storage[]).map((k) => (
              <option key={k} value={k}>
                {STORAGE_TEXT[k]}
              </option>
            ))}
          </select>
        </div>
        <div className="field col-4">
          <label htmlFor="li-gst">
            GST % <span className="req">*</span>
          </label>
          <select
            id="li-gst"
            className="input"
            value={f.gstPct}
            onChange={(e) => {
              setF((x) => ({ ...x, gstPct: e.target.value }));
            }}
          >
            <option value="">Choose</option>
            {GST.map((g) => (
              <option key={g} value={String(g)}>
                {g}%
              </option>
            ))}
          </select>
        </div>
      </div>
      {levels ? <Alert tone="danger">Keep in lab must be more than ask for more at.</Alert> : null}
    </Modal>
  );
}
