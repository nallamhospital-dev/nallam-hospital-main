import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { History, Pencil, Plus, Save } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { formatDateTime, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Tag } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Field } from '@/shared/ui/Field';
import { Input } from '@/shared/ui/Input';
import { Modal } from '@/shared/ui/Modal';
import {
  CATEGORY_LABEL,
  fetchPriceHistory,
  fetchServices,
  messageOf,
  saveService,
  TARIFF_KEY,
  type Service,
  type ServiceCategory,
  type ServiceRequest,
  type Unit,
} from '../api';
import { Loaded } from './Loading';
import { checkRate } from './rates';

const UNIT_LABEL: Record<Unit, string> = { EACH: 'each', HOUR: 'hour', DAY: 'day' };

export function TariffTab() {
  const services = useQuery({
    queryKey: TARIFF_KEY,
    queryFn: ({ signal }) => fetchServices(signal),
  });
  const [editing, setEditing] = useState<Service | 'new' | null>(null);
  const [history, setHistory] = useState<Service | null>(null);
  return (
    <>
      <div className="row-between mb-2">
        <span className="muted small">
          Rates apply to new charges only — bills already made keep their rates. Non-payable items
          are not covered by insurance and are charged to the patient.
        </span>
        <Button
          variant="primary"
          size="sm"
          onClick={() => {
            setEditing('new');
          }}
        >
          <Plus aria-hidden="true" />
          Add service
        </Button>
      </div>
      <Loaded query={services}>
        {(list) =>
          list.length ? (
            <div className="table-scroll">
              <table className="table dense">
                <thead>
                  <tr>
                    <th>Code</th>
                    <th>Service</th>
                    <th>Category</th>
                    <th>Used in</th>
                    <th className="ta-right">Rate</th>
                    <th>Insurance</th>
                    <th>Status</th>
                    <th>
                      <span className="sr-only">Actions</span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {list.map((s) => (
                    <tr key={s.id} className={s.active ? '' : 'reversed'}>
                      <td className="mono">{s.code}</td>
                      <td>{s.name}</td>
                      <td>{CATEGORY_LABEL[s.category]}</td>
                      <td>
                        {[s.opAllowed && 'OP', s.ipAllowed && 'IP'].filter(Boolean).join(' · ')}
                      </td>
                      <td className="ta-right">
                        {formatRupees(s.rate)}
                        {s.unit !== 'EACH' ? (
                          <span className="cell-sub"> /{UNIT_LABEL[s.unit]}</span>
                        ) : null}
                      </td>
                      <td>
                        {s.nonPayable ? (
                          <Tag tone="warning">Non-payable</Tag>
                        ) : (
                          <Tag tone="success">Payable</Tag>
                        )}
                      </td>
                      <td>{s.active ? 'Active' : 'Inactive'}</td>
                      <td>
                        <div className="row-actions">
                          <Button
                            variant="ghost"
                            size="sm"
                            aria-label={`Price history of ${s.name}`}
                            title="Price history"
                            onClick={() => {
                              setHistory(s);
                            }}
                          >
                            <History aria-hidden="true" />
                          </Button>
                          <Button
                            variant="ghost"
                            size="sm"
                            aria-label={`Edit ${s.name}`}
                            onClick={() => {
                              setEditing(s);
                            }}
                          >
                            <Pencil aria-hidden="true" />
                          </Button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : (
            <EmptyState icon={Plus} title="No services yet">
              Add each investigation, procedure and service with its rate.
            </EmptyState>
          )
        }
      </Loaded>
      {editing !== null ? (
        <ServiceFormModal
          service={editing === 'new' ? null : editing}
          onClose={() => {
            setEditing(null);
          }}
        />
      ) : null}
      {history ? (
        <PriceHistoryModal
          tariffId={history.id}
          title={history.name}
          onClose={() => {
            setHistory(null);
          }}
        />
      ) : null}
    </>
  );
}

function ServiceFormModal({ service, onClose }: { service: Service | null; onClose: () => void }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [form, setForm] = useState<ServiceRequest>(() =>
    service
      ? {
          code: service.code,
          name: service.name,
          category: service.category,
          rate: service.rate,
          unit: service.unit,
          opAllowed: service.opAllowed,
          ipAllowed: service.ipAllowed,
          nonPayable: service.nonPayable,
          active: service.active,
          reason: '',
          version: service.version,
        }
      : {
          code: '',
          name: '',
          category: 'INVESTIGATION',
          rate: '',
          unit: 'EACH',
          opAllowed: true,
          ipAllowed: true,
          nonPayable: false,
          active: true,
          reason: '',
          version: 0,
        },
  );
  const [problem, setProblem] = useState<string | null>(null);
  const save = useMutation({
    mutationFn: (body: ServiceRequest) => saveService(service ? service.id : null, body),
    onSuccess: () => {
      toast('Service saved.', 'success');
      void queryClient.invalidateQueries({ queryKey: TARIFF_KEY });
      onClose();
    },
  });
  const set = <K extends keyof ServiceRequest>(key: K, value: ServiceRequest[K]) => {
    setForm((f) => ({ ...f, [key]: value }));
  };
  const rateChanged = service !== null && Number(form.rate) !== Number(service.rate);
  const check = (key: 'opAllowed' | 'ipAllowed' | 'nonPayable' | 'active', label: string) => (
    <label className="check">
      <input
        type="checkbox"
        checked={form[key]}
        onChange={(e) => {
          set(key, e.target.checked);
        }}
      />{' '}
      {label}
    </label>
  );
  const failure = problem ?? (save.isError ? messageOf(save.error) : null);
  const FORM = 'service-form';
  return (
    <Modal
      title={service ? `Edit ${service.name}` : 'Add service'}
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" type="submit" form={FORM} busy={save.isPending}>
            <Save aria-hidden="true" />
            Save
          </Button>
        </>
      }
    >
      <form
        id={FORM}
        className="form-grid"
        noValidate
        onSubmit={(e) => {
          e.preventDefault();
          const code = form.code.trim().toUpperCase();
          const found =
            !code || !form.name.trim()
              ? 'Enter a code and a name.'
              : !/^[A-Z0-9-]+$/.test(code)
                ? 'Use letters, digits and - in the code.'
                : (checkRate(form.rate) ??
                  (!form.opAllowed && !form.ipAllowed ? 'Choose OP and/or IP.' : null));
          setProblem(found);
          if (!found) save.mutate({ ...form, code, name: form.name.trim() });
        }}
      >
        {failure ? (
          <div className="col-12">
            <Alert tone="danger">{failure}</Alert>
          </div>
        ) : null}
        <Field className="col-4" label="Code" htmlFor="srv-code">
          <Input
            id="srv-code"
            maxLength={24}
            value={form.code}
            readOnly={service !== null}
            onChange={(e) => {
              set('code', e.target.value.toUpperCase());
            }}
          />
        </Field>
        <Field className="col-8" label="Name" htmlFor="srv-name">
          <Input
            id="srv-name"
            maxLength={120}
            value={form.name}
            onChange={(e) => {
              set('name', e.target.value);
            }}
          />
        </Field>
        <Field className="col-6" label="Category" htmlFor="srv-category">
          <select
            id="srv-category"
            className="input"
            value={form.category}
            onChange={(e) => {
              set('category', e.target.value as ServiceCategory);
            }}
          >
            {(Object.keys(CATEGORY_LABEL) as ServiceCategory[]).map((k) => (
              <option key={k} value={k}>
                {CATEGORY_LABEL[k]}
              </option>
            ))}
          </select>
        </Field>
        <Field className="col-3" label="Rate (₹)" htmlFor="srv-rate">
          <Input
            id="srv-rate"
            type="number"
            min="0"
            step="0.01"
            inputMode="decimal"
            value={form.rate}
            onChange={(e) => {
              set('rate', e.target.value);
            }}
          />
        </Field>
        <Field className="col-3" label="Unit" htmlFor="srv-unit">
          <select
            id="srv-unit"
            className="input"
            value={form.unit}
            onChange={(e) => {
              set('unit', e.target.value as Unit);
            }}
          >
            {(Object.keys(UNIT_LABEL) as Unit[]).map((u) => (
              <option key={u} value={u}>
                {UNIT_LABEL[u]}
              </option>
            ))}
          </select>
        </Field>
        <div className="field col-12" role="group" aria-labelledby="srv-settings">
          <span className="label" id="srv-settings">
            Settings
          </span>
          <div className="row">
            {check('opAllowed', 'OP')}
            {check('ipAllowed', 'IP')}
            {check('nonPayable', 'Non-payable by insurance')}
            {check('active', 'Active')}
          </div>
        </div>
        {rateChanged ? (
          <Field
            className="col-12"
            label="Reason for the new rate"
            htmlFor="srv-reason"
            hint="Kept in the price history with the old and new rate."
          >
            <Input
              id="srv-reason"
              maxLength={200}
              value={form.reason}
              onChange={(e) => {
                set('reason', e.target.value);
              }}
            />
          </Field>
        ) : null}
      </form>
    </Modal>
  );
}

/** Every rate a price row has had, newest first (rule M-2). */
export function PriceHistoryModal({
  tariffId,
  title,
  onClose,
}: {
  tariffId: number;
  title: string;
  onClose: () => void;
}) {
  const history = useQuery({
    queryKey: [...TARIFF_KEY, tariffId, 'history'],
    queryFn: ({ signal }) => fetchPriceHistory(tariffId, signal),
  });
  return (
    <Modal
      title={`Price history — ${title}`}
      onClose={onClose}
      footer={<Button onClick={onClose}>Close</Button>}
    >
      <Loaded query={history}>
        {(list) => (
          <div className="table-scroll">
            <table className="table dense">
              <thead>
                <tr>
                  <th>When</th>
                  <th className="ta-right">Old rate</th>
                  <th className="ta-right">New rate</th>
                  <th>Reason</th>
                  <th>By</th>
                </tr>
              </thead>
              <tbody>
                {list.map((c) => (
                  <tr key={`${String(c.version)}-${c.changedAt}`}>
                    <td>{formatDateTime(c.changedAt)}</td>
                    <td className="ta-right">
                      {c.oldRate === null ? '—' : formatRupees(c.oldRate)}
                    </td>
                    <td className="ta-right">{formatRupees(c.newRate)}</td>
                    <td>{c.reason ?? (c.oldRate === null ? 'First rate' : '')}</td>
                    <td>{c.changedBy}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Loaded>
    </Modal>
  );
}
