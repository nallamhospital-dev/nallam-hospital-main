import { ChevronDown, ChevronUp, Plus, Trash2, X } from 'lucide-react';
import { Fragment } from 'react';
import type { AgeUnit } from '../age';
import { newRange, newRow, type RangeDraft, type RowDraft } from '../draft';

const LIMITS = [
  ['low', 'normal low'],
  ['high', 'normal high'],
  ['critLow', 'critical low'],
  ['critHigh', 'critical high'],
] as const;

function AgeInput({
  label,
  value,
  unit,
  placeholder,
  disabled,
  onValue,
  onUnit,
}: {
  label: string;
  value: string;
  unit: AgeUnit;
  placeholder: string;
  disabled: boolean;
  onValue: (v: string) => void;
  onUnit: (u: AgeUnit) => void;
}) {
  return (
    <span className="tm-age">
      <input
        className="input input-sm tm-num"
        inputMode="numeric"
        maxLength={5}
        aria-label={label}
        placeholder={placeholder}
        value={value}
        disabled={disabled}
        onChange={(e) => {
          onValue(e.target.value);
        }}
      />
      <select
        className="input input-sm tm-age-u"
        aria-label={`${label} unit`}
        value={unit}
        disabled={disabled}
        onChange={(e) => {
          onUnit(e.target.value as AgeUnit);
        }}
      >
        <option value="d">days</option>
        <option value="m">months</option>
        <option value="y">years</option>
      </select>
    </span>
  );
}

function Ranges({
  row,
  edit,
  onChange,
}: {
  row: RowDraft;
  edit: boolean;
  onChange: (ranges: RangeDraft[]) => void;
}) {
  const set = (key: number, change: Partial<RangeDraft>) => {
    onChange(row.ranges.map((r) => (r.key === key ? { ...r, ...change } : r)));
  };
  return (
    <div className="tm-bands">
      {row.ranges.length ? (
        <table className="tm-bandtbl">
          <thead>
            <tr>
              <th>Range name</th>
              <th>Sex</th>
              <th>Age from</th>
              <th>Age to</th>
              <th>Pregnant</th>
              <th>Low</th>
              <th>High</th>
              <th>Crit. low</th>
              <th>Crit. high</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {row.ranges.map((r, i) => {
              const n = `Range ${String(i + 1)}`;
              return (
                <tr key={r.key}>
                  <td>
                    <input
                      className="input input-sm"
                      aria-label={`${n} name`}
                      maxLength={60}
                      placeholder="e.g. Child 1–12 y"
                      value={r.label}
                      disabled={!edit}
                      onChange={(e) => {
                        set(r.key, { label: e.target.value });
                      }}
                    />
                  </td>
                  <td>
                    <select
                      className="input input-sm"
                      aria-label={`${n} sex`}
                      value={r.sex}
                      disabled={!edit}
                      onChange={(e) => {
                        set(r.key, { sex: e.target.value as RangeDraft['sex'] });
                      }}
                    >
                      <option value="ANY">Any</option>
                      <option value="M">Male</option>
                      <option value="F">Female</option>
                    </select>
                  </td>
                  <td>
                    <AgeInput
                      label={`${n} age from`}
                      placeholder="0"
                      value={r.ageFrom}
                      unit={r.ageFromUnit}
                      disabled={!edit}
                      onValue={(ageFrom) => {
                        set(r.key, { ageFrom });
                      }}
                      onUnit={(ageFromUnit) => {
                        set(r.key, { ageFromUnit });
                      }}
                    />
                  </td>
                  <td>
                    <AgeInput
                      label={`${n} age to`}
                      placeholder="no limit"
                      value={r.ageTo}
                      unit={r.ageToUnit}
                      disabled={!edit}
                      onValue={(ageTo) => {
                        set(r.key, { ageTo });
                      }}
                      onUnit={(ageToUnit) => {
                        set(r.key, { ageToUnit });
                      }}
                    />
                  </td>
                  <td className="ta-center">
                    <input
                      type="checkbox"
                      aria-label={`${n} only for pregnant women`}
                      checked={r.pregnant}
                      disabled={!edit}
                      onChange={(e) => {
                        set(r.key, { pregnant: e.target.checked });
                      }}
                    />
                  </td>
                  {LIMITS.map(([k, label]) => (
                    <td key={k}>
                      <input
                        className={`input input-sm tm-num${k.startsWith('crit') ? ' crit' : ''}`}
                        type="number"
                        step="any"
                        aria-label={`${n} ${label}`}
                        placeholder={k.startsWith('crit') ? 'as default' : ''}
                        value={r[k]}
                        disabled={!edit}
                        onChange={(e) => {
                          set(r.key, { [k]: e.target.value });
                        }}
                      />
                    </td>
                  ))}
                  <td>
                    {edit ? (
                      <button
                        type="button"
                        className="icon-btn lx-danger-text"
                        aria-label={`Remove ${n.toLowerCase()}`}
                        onClick={() => {
                          onChange(row.ranges.filter((x) => x.key !== r.key));
                        }}
                      >
                        <X aria-hidden="true" />
                      </button>
                    ) : null}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      ) : null}
      {edit ? (
        <button
          type="button"
          className="btn btn-ghost btn-sm"
          onClick={() => {
            onChange([...row.ranges, newRange()]);
          }}
        >
          <Plus aria-hidden="true" />
          Age / sex / pregnancy range
        </button>
      ) : null}
      {row.ranges.length ? (
        <small className="muted">
          {' '}
          The most specific matching range is used; patients who match none get the default range
          above. “To 12 years” lasts until the 13th birthday.
        </small>
      ) : null}
    </div>
  );
}

/** The result rows of one test with their limits (demo lab/master.js drawParams). */
export function ResultRows({
  rows,
  edit,
  onChange,
}: {
  rows: RowDraft[];
  edit: boolean;
  onChange: (rows: RowDraft[]) => void;
}) {
  const set = (key: number, change: Partial<RowDraft>) => {
    onChange(rows.map((r) => (r.key === key ? { ...r, ...change } : r)));
  };
  const swap = (i: number, j: number) => {
    const a = rows[i];
    const b = rows[j];
    if (a && b) onChange(rows.map((r, k) => (k === i ? b : k === j ? a : r)));
  };
  return (
    <>
      <div className="table-scroll">
        <table className="tm-params">
          <thead>
            <tr>
              <th />
              <th>Result name</th>
              <th>Type</th>
              <th>Unit</th>
              <th>Normal low</th>
              <th>Normal high</th>
              <th>Critical low</th>
              <th>Critical high</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {rows.map((p, i) => {
              const n = `Row ${String(i + 1)}`;
              return (
                <Fragment key={p.key}>
                  <tr>
                    <td className="tm-move">
                      {edit ? (
                        <>
                          <button
                            type="button"
                            className="icon-btn"
                            aria-label={`Move ${n.toLowerCase()} up`}
                            disabled={i === 0}
                            onClick={() => {
                              swap(i, i - 1);
                            }}
                          >
                            <ChevronUp aria-hidden="true" />
                          </button>
                          <button
                            type="button"
                            className="icon-btn"
                            aria-label={`Move ${n.toLowerCase()} down`}
                            disabled={i === rows.length - 1}
                            onClick={() => {
                              swap(i, i + 1);
                            }}
                          >
                            <ChevronDown aria-hidden="true" />
                          </button>
                        </>
                      ) : (
                        i + 1
                      )}
                    </td>
                    <td>
                      <input
                        className="input input-sm"
                        aria-label={`${n} name`}
                        maxLength={100}
                        placeholder="e.g. Haemoglobin"
                        value={p.name}
                        disabled={!edit}
                        onChange={(e) => {
                          set(p.key, { name: e.target.value });
                        }}
                      />
                    </td>
                    <td>
                      <select
                        className="input input-sm"
                        aria-label={`${n} type`}
                        value={p.kind}
                        disabled={!edit}
                        onChange={(e) => {
                          set(p.key, { kind: e.target.value as RowDraft['kind'] });
                        }}
                      >
                        <option value="NUM">Number</option>
                        <option value="TEXT">Text</option>
                      </select>
                    </td>
                    <td>
                      <input
                        className="input input-sm tm-unit"
                        aria-label={`${n} unit`}
                        maxLength={30}
                        placeholder="g/dL"
                        value={p.unit}
                        disabled={!edit}
                        onChange={(e) => {
                          set(p.key, { unit: e.target.value });
                        }}
                      />
                    </td>
                    {p.kind === 'TEXT' ? (
                      <td colSpan={4}>
                        <input
                          className="input input-sm"
                          aria-label={`${n} normal result`}
                          maxLength={100}
                          placeholder="Normal result, e.g. Negative / Nil / Non-reactive"
                          value={p.expected}
                          disabled={!edit}
                          onChange={(e) => {
                            set(p.key, { expected: e.target.value });
                          }}
                        />
                      </td>
                    ) : (
                      LIMITS.map(([k, label]) => (
                        <td key={k}>
                          <input
                            className={`input input-sm tm-num${k.startsWith('crit') ? ' crit' : ''}`}
                            type="number"
                            step="any"
                            aria-label={`${n} ${label}`}
                            placeholder={k.startsWith('crit') ? 'optional' : ''}
                            value={p[k]}
                            disabled={!edit}
                            onChange={(e) => {
                              set(p.key, { [k]: e.target.value });
                            }}
                          />
                        </td>
                      ))
                    )}
                    <td>
                      {edit ? (
                        <button
                          type="button"
                          className="icon-btn lx-danger-text"
                          aria-label={`Remove ${n.toLowerCase()}`}
                          disabled={rows.length === 1}
                          onClick={() => {
                            onChange(rows.filter((x) => x.key !== p.key));
                          }}
                        >
                          <Trash2 aria-hidden="true" />
                        </button>
                      ) : null}
                    </td>
                  </tr>
                  {p.kind === 'NUM' && (edit || p.ranges.length) ? (
                    <tr className="tm-bandrow">
                      <td />
                      <td colSpan={8}>
                        <Ranges
                          row={p}
                          edit={edit}
                          onChange={(ranges) => {
                            set(p.key, { ranges });
                          }}
                        />
                      </td>
                    </tr>
                  ) : null}
                </Fragment>
              );
            })}
          </tbody>
        </table>
      </div>
      {edit ? (
        <div className="tm-add">
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            onClick={() => {
              onChange([...rows, newRow('NUM')]);
            }}
          >
            <Plus aria-hidden="true" />
            Number result
          </button>
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            onClick={() => {
              onChange([...rows, newRow('TEXT')]);
            }}
          >
            <Plus aria-hidden="true" />
            Text result (e.g. Negative)
          </button>
        </div>
      ) : null}
    </>
  );
}
