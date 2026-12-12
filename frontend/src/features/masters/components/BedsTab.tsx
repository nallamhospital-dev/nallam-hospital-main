import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Pencil, Plus, Save, X } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Card } from '@/shared/ui/Card';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Field } from '@/shared/ui/Field';
import { Input } from '@/shared/ui/Input';
import { Modal } from '@/shared/ui/Modal';
import {
  addBed,
  BEDS_KEY,
  fetchBedCategories,
  fetchWards,
  messageOf,
  saveBedRates,
  saveWard,
  setBedActive,
  type BedCategory,
  type BedRateRequest,
  type Ward,
  type WardRequest,
} from '../api';
import { Loaded } from './Loading';
import { checkRate } from './rates';

type RateField = 'bedRate' | 'nursingRate' | 'suggestedAdvance';

export function BedsTab() {
  const categories = useQuery({
    queryKey: [...BEDS_KEY, 'categories'],
    queryFn: ({ signal }) => fetchBedCategories(signal),
  });
  const wards = useQuery({
    queryKey: [...BEDS_KEY, 'wards'],
    queryFn: ({ signal }) => fetchWards(signal),
  });
  const [editing, setEditing] = useState<Ward | 'new' | null>(null);
  return (
    <>
      <h3 className="section-title">Bed categories &amp; daily rates</h3>
      <Loaded query={categories}>{(list) => <BedRates categories={list} />}</Loaded>
      <div className="row-between mt-3 mb-2">
        <h3 className="section-title">Wards &amp; beds</h3>
        <Button
          variant="primary"
          size="sm"
          onClick={() => {
            setEditing('new');
          }}
        >
          <Plus aria-hidden="true" />
          Add ward
        </Button>
      </div>
      <Loaded query={wards}>
        {(list) =>
          list.length ? (
            <div className="mast-grid">
              {list.map((w) => (
                <WardCard
                  key={w.id}
                  ward={w}
                  label={categories.data?.find((c) => c.code === w.category)?.label ?? w.category}
                  onEdit={() => {
                    setEditing(w);
                  }}
                />
              ))}
            </div>
          ) : (
            <EmptyState icon={Plus} title="No wards yet">
              Add each ward with its bed category, then its beds.
            </EmptyState>
          )
        }
      </Loaded>
      {editing !== null ? (
        <WardModal
          ward={editing === 'new' ? null : editing}
          categories={categories.data ?? []}
          onClose={() => {
            setEditing(null);
          }}
        />
      ) : null}
    </>
  );
}

const toText = (v: string | null) => (v === null ? '' : v);

/** Daily bed and nursing rates per category, saved together; a rate once set cannot be cleared. */
function BedRates({ categories }: { categories: BedCategory[] }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [values, setValues] = useState<Record<string, Record<RateField, string>>>(() =>
    Object.fromEntries(
      categories.map((c) => [
        c.code,
        {
          bedRate: toText(c.bedRate),
          nursingRate: toText(c.nursingRate),
          suggestedAdvance: toText(c.suggestedAdvance),
        },
      ]),
    ),
  );
  const [problem, setProblem] = useState<string | null>(null);
  const save = useMutation({
    mutationFn: saveBedRates,
    onSuccess: (next) => {
      queryClient.setQueryData([...BEDS_KEY, 'categories'], next);
      toast('Bed rates saved.', 'success');
    },
  });
  const valueOf = (code: string, field: RateField) => values[code]?.[field] ?? '';
  const input = (c: BedCategory, field: RateField, label: string) => (
    <Input
      className="input-sm"
      type="number"
      min="0"
      step="0.01"
      inputMode="decimal"
      aria-label={`${c.label} ${label}`}
      placeholder="Not set"
      value={valueOf(c.code, field)}
      onChange={(e) => {
        const value = e.target.value;
        setValues((all) => ({
          ...all,
          [c.code]: {
            bedRate: valueOf(c.code, 'bedRate'),
            nursingRate: valueOf(c.code, 'nursingRate'),
            suggestedAdvance: valueOf(c.code, 'suggestedAdvance'),
            [field]: value,
          },
        }));
      }}
    />
  );
  const submit = () => {
    const body: BedRateRequest[] = [];
    for (const c of categories) {
      const row = { code: c.code } as BedRateRequest;
      for (const field of ['bedRate', 'nursingRate', 'suggestedAdvance'] as const) {
        const v = valueOf(c.code, field).trim();
        if (v === '') {
          if (c[field] !== null && field !== 'suggestedAdvance') {
            return `${c.label}: a rate that is set cannot be cleared; enter 0 if there is no charge.`;
          }
          row[field] = null;
        } else {
          const bad = checkRate(v);
          if (bad) return `${c.label}: ${bad}`;
          row[field] = v;
        }
      }
      body.push(row);
    }
    save.mutate(body);
    return null;
  };
  const failure = problem ?? (save.isError ? messageOf(save.error) : null);
  return (
    <>
      {failure ? <Alert tone="danger">{failure}</Alert> : null}
      <div className="table-scroll">
        <table className="table dense">
          <thead>
            <tr>
              <th>Category</th>
              <th className="col-rate">Bed / day</th>
              <th className="col-rate">Nursing / day</th>
              <th className="col-advance">Suggested advance</th>
              <th className="ta-right">Beds</th>
            </tr>
          </thead>
          <tbody>
            {categories.map((c) => (
              <tr key={c.code}>
                <td>
                  <strong>{c.label}</strong>
                </td>
                <td>{input(c, 'bedRate', 'bed rate per day')}</td>
                <td>{input(c, 'nursingRate', 'nursing rate per day')}</td>
                <td>{input(c, 'suggestedAdvance', 'suggested advance')}</td>
                <td className="ta-right">{c.activeBeds}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <Button
        variant="primary"
        size="sm"
        className="mt-1"
        busy={save.isPending}
        onClick={() => {
          setProblem(submit());
        }}
      >
        <Save aria-hidden="true" />
        Save rates
      </Button>
      <p className="muted small mt-1">
        Rates are not set until the hospital enters them. New rates apply to new bed days; final
        bills keep the rates they were made with.
      </p>
    </>
  );
}

function WardCard({ ward, label, onEdit }: { ward: Ward; label: string; onEdit: () => void }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [code, setCode] = useState('');
  const done = (message: string) => {
    toast(message, 'success');
    void queryClient.invalidateQueries({ queryKey: BEDS_KEY });
  };
  const add = useMutation({
    mutationFn: () => addBed(ward.id, code.trim().toUpperCase()),
    onSuccess: () => {
      done(`Bed ${code.trim().toUpperCase()} added.`);
      setCode('');
    },
  });
  const toggle = useMutation({
    mutationFn: (bed: { id: number; code: string; active: boolean }) =>
      setBedActive(bed.id, bed.active),
    onSuccess: (_, bed) => {
      done(bed.active ? `Bed ${bed.code} restored.` : `Bed ${bed.code} removed from service.`);
    },
  });
  const failure = add.error ?? toggle.error;
  return (
    <Card
      title={ward.active ? ward.name : `${ward.name} (inactive)`}
      actions={
        <Button variant="ghost" size="sm" aria-label={`Edit ${ward.name}`} onClick={onEdit}>
          <Pencil aria-hidden="true" />
        </Button>
      }
    >
      <p className="muted small">{[ward.code, ward.floor, label].filter(Boolean).join(' · ')}</p>
      <div className="chip-row mt-1">
        {ward.beds.map((b) => (
          <span key={b.id} className={b.active ? 'pill-soft' : 'pill-soft muted'}>
            {b.code}
            {b.active ? (
              <button
                type="button"
                className="link small"
                aria-label={`Remove bed ${b.code} from service`}
                title="Remove bed"
                onClick={() => {
                  toggle.mutate({ id: b.id, code: b.code, active: false });
                }}
              >
                <X aria-hidden="true" />
              </button>
            ) : ward.active ? (
              <button
                type="button"
                className="link small"
                onClick={() => {
                  toggle.mutate({ id: b.id, code: b.code, active: true });
                }}
              >
                restore
              </button>
            ) : null}
          </span>
        ))}
      </div>
      {ward.active ? (
        <form
          className="row mt-1"
          onSubmit={(e) => {
            e.preventDefault();
            if (code.trim()) add.mutate();
          }}
        >
          <Input
            className="input-sm grow"
            aria-label={`New bed code for ${ward.name}`}
            placeholder="New bed code"
            maxLength={16}
            value={code}
            onChange={(e) => {
              setCode(e.target.value.toUpperCase());
            }}
          />
          <Button
            variant="secondary"
            size="sm"
            type="submit"
            disabled={!code.trim()}
            busy={add.isPending}
          >
            <Plus aria-hidden="true" />
            Add
          </Button>
        </form>
      ) : null}
      {failure ? <Alert tone="danger">{messageOf(failure)}</Alert> : null}
    </Card>
  );
}

function WardModal({
  ward,
  categories,
  onClose,
}: {
  ward: Ward | null;
  categories: BedCategory[];
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [form, setForm] = useState<WardRequest>(() =>
    ward
      ? {
          code: ward.code,
          name: ward.name,
          category: ward.category,
          floor: ward.floor ?? '',
          active: ward.active,
          version: ward.version,
        }
      : {
          code: '',
          name: '',
          category: categories[0]?.code ?? 'GENERAL',
          floor: '',
          active: true,
          version: 0,
        },
  );
  const save = useMutation({
    mutationFn: () =>
      saveWard(ward ? ward.id : null, {
        ...form,
        code: form.code.trim().toUpperCase(),
        name: form.name.trim(),
        floor: form.floor.trim(),
      }),
    onSuccess: () => {
      toast('Ward saved.', 'success');
      void queryClient.invalidateQueries({ queryKey: BEDS_KEY });
      onClose();
    },
  });
  const set = <K extends keyof WardRequest>(key: K, value: WardRequest[K]) => {
    setForm((f) => ({ ...f, [key]: value }));
  };
  const ready = /^[A-Za-z0-9-]+$/.test(form.code.trim()) && form.name.trim().length > 0;
  const FORM = 'ward-form';
  return (
    <Modal
      title={ward ? `Edit ${ward.name}` : 'Add ward'}
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button
            variant="primary"
            type="submit"
            form={FORM}
            disabled={!ready}
            busy={save.isPending}
          >
            <Save aria-hidden="true" />
            Save
          </Button>
        </>
      }
    >
      <form
        id={FORM}
        className="form-grid"
        onSubmit={(e) => {
          e.preventDefault();
          if (ready) save.mutate();
        }}
      >
        {save.isError ? (
          <div className="col-12">
            <Alert tone="danger">{messageOf(save.error)}</Alert>
          </div>
        ) : null}
        <Field className="col-4" label="Code" htmlFor="ward-code">
          <Input
            id="ward-code"
            maxLength={16}
            value={form.code}
            readOnly={ward !== null}
            onChange={(e) => {
              set('code', e.target.value.toUpperCase());
            }}
          />
        </Field>
        <Field className="col-8" label="Name" htmlFor="ward-name">
          <Input
            id="ward-name"
            maxLength={80}
            value={form.name}
            onChange={(e) => {
              set('name', e.target.value);
            }}
          />
        </Field>
        <Field className="col-6" label="Bed category" htmlFor="ward-category">
          <select
            id="ward-category"
            className="input"
            value={form.category}
            onChange={(e) => {
              set('category', e.target.value);
            }}
          >
            {categories.map((c) => (
              <option key={c.code} value={c.code}>
                {c.label}
              </option>
            ))}
          </select>
        </Field>
        <Field className="col-6" label="Floor" htmlFor="ward-floor">
          <Input
            id="ward-floor"
            maxLength={40}
            value={form.floor}
            onChange={(e) => {
              set('floor', e.target.value);
            }}
          />
        </Field>
        {ward ? (
          <div className="col-12">
            <label className="check">
              <input
                type="checkbox"
                checked={form.active}
                onChange={(e) => {
                  set('active', e.target.checked);
                }}
              />{' '}
              Active — its beds can be used
            </label>
          </div>
        ) : null}
      </form>
    </Modal>
  );
}
