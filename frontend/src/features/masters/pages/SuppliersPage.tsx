import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Pencil, Plus, Save, Search, Truck } from 'lucide-react';
import { useState } from 'react';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Field } from '@/shared/ui/Field';
import { Input } from '@/shared/ui/Input';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import {
  fetchSuppliers,
  messageOf,
  saveSupplier,
  SUPPLIERS_KEY,
  type Supplier,
  type SupplierRequest,
} from '../api';
import { Loaded } from '../components/Loading';

type StatusTab = '' | 'ACTIVE' | 'INACTIVE';

const GSTIN = /^\d{2}[A-Z]{5}\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;

/** Suppliers (demo suppliers.js renderList); GRN counts and purchase value arrive with the Store. */
export function SuppliersPage() {
  const me = useCurrentUser().data;
  const manage = hasPermission(me, 'supplier.manage');
  const query = useQuery({
    queryKey: SUPPLIERS_KEY,
    queryFn: ({ signal }) => fetchSuppliers(signal),
  });
  const [tab, setTab] = useState<StatusTab>('');
  const [q, setQ] = useState('');
  const [editing, setEditing] = useState<Supplier | 'new' | null>(null);
  const all = query.data ?? [];
  const active = all.filter((s) => s.status === 'ACTIVE').length;
  const needle = q.trim().toLowerCase();
  const rows = all.filter(
    (s) =>
      (!tab || s.status === tab) &&
      (!needle ||
        [s.name, s.code, s.contactPerson, s.gstNumber, s.address, s.phone]
          .join(' ')
          .toLowerCase()
          .includes(needle)),
  );

  return (
    <>
      <PageHeader
        subtitle="Medicine, consumable, lab and general item vendors with GST verification."
        actions={
          manage ? (
            <Button
              variant="primary"
              onClick={() => {
                setEditing('new');
              }}
            >
              <Plus aria-hidden="true" />
              Add Supplier
            </Button>
          ) : null
        }
      />
      <section className="inv-zones" aria-label="Supplier overview">
        <ZoneCard
          icon="suppliers"
          tone="navy"
          label="Total Suppliers"
          value={all.length}
          sub="Registered vendors"
          active={tab === ''}
          onSelect={() => {
            setTab('');
          }}
        />
        <ZoneCard
          icon="store"
          tone="ok"
          label="Active Vendors"
          value={active}
          sub={`${String(all.length - active)} inactive`}
          active={tab === 'ACTIVE'}
          onSelect={() => {
            setTab('ACTIVE');
          }}
        />
      </section>
      <section className="inv-workbench card">
        <div className="inv-seg-header">
          <div className="inv-seg-tabs" role="tablist" aria-label="Supplier status">
            {(
              [
                ['', 'All Suppliers', all.length],
                ['ACTIVE', 'Active', active],
                ['INACTIVE', 'Inactive', all.length - active],
              ] as const
            ).map(([id, label, n]) => (
              <button
                key={label}
                type="button"
                role="tab"
                aria-selected={tab === id}
                className={tab === id ? 'inv-seg-tab active' : 'inv-seg-tab'}
                onClick={() => {
                  setTab(id);
                }}
              >
                {label} <span className="inv-cnt">{n}</span>
              </button>
            ))}
          </div>
        </div>
        <div className="toolbar inv-toolbar">
          <div className="search">
            <Search aria-hidden="true" />
            <input
              className="input"
              type="search"
              aria-label="Search suppliers"
              placeholder="Search supplier name, code, contact person, GSTIN or city…"
              value={q}
              onChange={(e) => {
                setQ(e.target.value);
              }}
            />
          </div>
        </div>
        <Loaded query={query}>
          {() =>
            rows.length ? (
              <div className="table-scroll">
                <table className="table">
                  <thead>
                    <tr>
                      <th>Code</th>
                      <th>Supplier Name</th>
                      <th>Contact Person</th>
                      <th>Phone</th>
                      <th>Email</th>
                      <th>GST Number</th>
                      <th>Status</th>
                      <th className="ta-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((s) => (
                      <tr key={s.id}>
                        <td className="mono strong">{s.code}</td>
                        <td>
                          <div className="cell-main">{s.name}</div>
                          <div className="cell-sub">
                            {s.address.split(',').slice(-2).join(',').trim()}
                          </div>
                        </td>
                        <td>{s.contactPerson}</td>
                        <td>{s.phone}</td>
                        <td>
                          <span className="cell-sub">{s.email ?? ''}</span>
                        </td>
                        <td className="mono">{s.gstNumber}</td>
                        <td>
                          {s.status === 'ACTIVE' ? (
                            <Badge tone="success">ACTIVE</Badge>
                          ) : (
                            <Badge tone="neutral">INACTIVE</Badge>
                          )}
                        </td>
                        <td className="ta-right">
                          {manage ? (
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
                          ) : null}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <EmptyState icon={Truck} title="No suppliers found" />
            )
          }
        </Loaded>
      </section>
      {editing !== null ? (
        <SupplierFormModal
          supplier={editing === 'new' ? null : editing}
          onClose={() => {
            setEditing(null);
          }}
        />
      ) : null}
    </>
  );
}

function SupplierFormModal({
  supplier,
  onClose,
}: {
  supplier: Supplier | null;
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [form, setForm] = useState<SupplierRequest>(() => ({
    name: supplier?.name ?? '',
    contactPerson: supplier?.contactPerson ?? '',
    phone: supplier?.phone ?? '',
    email: supplier?.email ?? '',
    address: supplier?.address ?? '',
    gstNumber: supplier?.gstNumber ?? '',
    drugLicenceNo: supplier?.drugLicenceNo ?? '',
    status: supplier?.status ?? 'ACTIVE',
    remarks: supplier?.remarks ?? '',
    version: supplier?.version ?? 0,
  }));
  const [problem, setProblem] = useState<string | null>(null);
  const save = useMutation({
    mutationFn: (body: SupplierRequest) => saveSupplier(supplier ? supplier.id : null, body),
    onSuccess: (saved) => {
      toast(supplier ? 'Supplier updated.' : `Supplier ${saved.name} added.`, 'success');
      void queryClient.invalidateQueries({ queryKey: SUPPLIERS_KEY });
      onClose();
    },
  });
  const set = <K extends keyof SupplierRequest>(key: K, value: SupplierRequest[K]) => {
    setForm((f) => ({ ...f, [key]: value }));
  };
  const text = (
    key: 'name' | 'contactPerson' | 'phone' | 'email' | 'drugLicenceNo' | 'remarks',
    max: number,
    placeholder = '',
  ) => (
    <Input
      id={`sup-${key}`}
      maxLength={max}
      placeholder={placeholder}
      value={form[key] ?? ''}
      onChange={(e) => {
        set(key, e.target.value);
      }}
    />
  );
  const req = <span className="req">*</span>;
  const failure = problem ?? (save.isError ? messageOf(save.error) : null);
  const FORM = 'supplier-form';
  return (
    <Modal
      title={supplier ? `Edit ${supplier.name}` : 'Add supplier'}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" type="submit" form={FORM} busy={save.isPending}>
            <Save aria-hidden="true" />
            {supplier ? 'Save changes' : 'Add supplier'}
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
          const missing = [
            form.name,
            form.contactPerson,
            form.phone,
            form.address,
            form.gstNumber,
          ].some((v) => !v.trim());
          const found = missing
            ? 'Fill in the fields marked *.'
            : !/^\+?[0-9][0-9 -]{7,18}$/.test(form.phone.trim())
              ? 'Enter a phone number, e.g. +91 94430 00000.'
              : form.email?.trim() && !/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(form.email.trim())
                ? 'Enter a valid email address.'
                : !GSTIN.test(form.gstNumber.trim())
                  ? 'Enter the 15-character GSTIN as printed on the supplier’s bill, e.g. 33AAKFS4821M1Z2.'
                  : null;
          setProblem(found);
          if (!found) {
            save.mutate({
              ...form,
              email: form.email?.trim() ? form.email.trim() : null,
              gstNumber: form.gstNumber.trim(),
            });
          }
        }}
      >
        {failure ? (
          <div className="col-12">
            <Alert tone="danger">{failure}</Alert>
          </div>
        ) : null}
        <Field className="col-3" label="Supplier Code" htmlFor="sup-code">
          <Input id="sup-code" value={supplier ? supplier.code : 'Auto-generated'} readOnly />
        </Field>
        <Field className="col-9" label={<>Supplier Name {req}</>} htmlFor="sup-name">
          {text('name', 120)}
        </Field>
        <Field className="col-6" label={<>Contact Person {req}</>} htmlFor="sup-contactPerson">
          {text('contactPerson', 100)}
        </Field>
        <Field className="col-6" label={<>Phone Number {req}</>} htmlFor="sup-phone">
          {text('phone', 20, '+91 94430 00000')}
        </Field>
        <Field className="col-6" label="Email" htmlFor="sup-email">
          {text('email', 120)}
        </Field>
        <Field className="col-6" label={<>GST Number {req}</>} htmlFor="sup-gstNumber">
          <Input
            id="sup-gstNumber"
            maxLength={15}
            value={form.gstNumber}
            onChange={(e) => {
              set('gstNumber', e.target.value.toUpperCase());
            }}
          />
        </Field>
        <Field className="col-12" label={<>Address {req}</>} htmlFor="sup-address">
          <textarea
            id="sup-address"
            className="input"
            rows={2}
            maxLength={300}
            value={form.address}
            onChange={(e) => {
              set('address', e.target.value);
            }}
          />
        </Field>
        <Field className="col-6" label="Drug licence no." htmlFor="sup-drugLicenceNo">
          {text('drugLicenceNo', 60)}
        </Field>
        <Field className="col-6" label="Status" htmlFor="sup-status">
          <select
            id="sup-status"
            className="input"
            value={form.status}
            onChange={(e) => {
              set('status', e.target.value === 'INACTIVE' ? 'INACTIVE' : 'ACTIVE');
            }}
          >
            <option>ACTIVE</option>
            <option>INACTIVE</option>
          </select>
        </Field>
        <Field className="col-12" label="Remarks" htmlFor="sup-remarks">
          {text('remarks', 200)}
        </Field>
      </form>
    </Modal>
  );
}
