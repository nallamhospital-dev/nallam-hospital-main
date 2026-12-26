import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Pencil, Plus, Save } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Field } from '@/shared/ui/Field';
import { Input } from '@/shared/ui/Input';
import { Modal } from '@/shared/ui/Modal';
import { Switch } from '@/shared/ui/Switch';
import {
  addDepartment,
  DAYS,
  DEPARTMENTS_KEY,
  DOCTORS_KEY,
  fetchDepartments,
  fetchDoctors,
  messageOf,
  updateDepartment,
  type Department,
  type Doctor,
} from '../api';
import { DoctorFormModal } from './DoctorFormModal';
import { Loaded } from './Loading';

export function DoctorsTab() {
  const doctors = useQuery({
    queryKey: DOCTORS_KEY,
    queryFn: ({ signal }) => fetchDoctors(signal),
  });
  const departments = useQuery({
    queryKey: DEPARTMENTS_KEY,
    queryFn: ({ signal }) => fetchDepartments(signal),
  });
  const [editing, setEditing] = useState<Doctor | 'new' | null>(null);
  const activeDepartments = (departments.data ?? []).filter((d) => d.active);

  return (
    <>
      <div className="row-between mb-2">
        <span className="muted small">
          Fees apply from the next visit. Bills already made keep the fee they were made with.
        </span>
        <Button
          variant="primary"
          size="sm"
          disabled={activeDepartments.length === 0}
          title={activeDepartments.length ? undefined : 'Add a department first'}
          onClick={() => {
            setEditing('new');
          }}
        >
          <Plus aria-hidden="true" />
          Add doctor
        </Button>
      </div>
      <Loaded query={doctors}>
        {(list) =>
          list.length ? (
            <div className="table-scroll">
              <table className="table">
                <thead>
                  <tr>
                    <th>Doctor</th>
                    <th>Department</th>
                    <th>Room &amp; hours</th>
                    <th className="ta-right">New</th>
                    <th className="ta-right">Revisit</th>
                    <th className="ta-right">IP visit</th>
                    <th>Login</th>
                    <th>Status</th>
                    <th>
                      <span className="sr-only">Actions</span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {list.map((d) => (
                    <tr key={d.id}>
                      <td>
                        <div className="cell-main">{d.name}</div>
                        <div className="cell-sub">
                          {[d.qualification, d.registrationNo].filter(Boolean).join(' · ')}
                        </div>
                      </td>
                      <td>{d.departmentName}</td>
                      <td>
                        {[
                          d.room,
                          d.start && d.end ? `${d.start.slice(0, 5)}–${d.end.slice(0, 5)}` : null,
                        ]
                          .filter(Boolean)
                          .join(' · ')}
                        <div className="cell-sub">{d.days.map((x) => DAYS[x]).join(', ')}</div>
                      </td>
                      <td className="ta-right">{formatRupees(d.feeNew)}</td>
                      <td className="ta-right">{formatRupees(d.feeRevisit)}</td>
                      <td className="ta-right">{formatRupees(d.ipVisitFee)}</td>
                      <td className="small">{d.userName ?? <span className="muted">—</span>}</td>
                      <td>
                        {d.active ? (
                          <Badge tone="success">Active</Badge>
                        ) : (
                          <Badge tone="neutral">Inactive</Badge>
                        )}
                      </td>
                      <td>
                        <Button
                          variant="ghost"
                          size="sm"
                          aria-label={`Edit ${d.name}`}
                          onClick={() => {
                            setEditing(d);
                          }}
                        >
                          <Pencil aria-hidden="true" />
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : (
            <EmptyState icon={Plus} title="No doctors yet">
              Add the departments, then each consultant with their fees and OP days.
            </EmptyState>
          )
        }
      </Loaded>
      <h3 className="section-title mt-3">Departments</h3>
      <Loaded query={departments}>{(list) => <Departments list={list} />}</Loaded>
      {editing !== null ? (
        <DoctorFormModal
          doctor={editing === 'new' ? null : editing}
          departments={departments.data ?? []}
          onClose={() => {
            setEditing(null);
          }}
        />
      ) : null}
    </>
  );
}

/** The departments (OP token prefix); the demo keeps them fixed, the hospital needs to edit them. */
function Departments({ list }: { list: Department[] }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [editing, setEditing] = useState<Department | null>(null);
  const add = useMutation({
    mutationFn: addDepartment,
    onSuccess: (made) => {
      toast(`Department ${made.name} added.`, 'success');
      setCode('');
      setName('');
      void queryClient.invalidateQueries({ queryKey: DEPARTMENTS_KEY });
    },
  });
  const ready = /^[A-Za-z]{2}$/.test(code.trim()) && name.trim().length > 0;
  return (
    <>
      {list.length ? (
        <div className="table-scroll">
          <table className="table dense">
            <thead>
              <tr>
                <th>Code</th>
                <th>Department</th>
                <th>Status</th>
                <th>
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {list.map((d) => (
                <tr key={d.id} className={d.active ? '' : 'reversed'}>
                  <td className="mono">{d.code}</td>
                  <td>{d.name}</td>
                  <td>{d.active ? 'Active' : 'Inactive'}</td>
                  <td>
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label={`Edit ${d.name}`}
                      onClick={() => {
                        setEditing(d);
                      }}
                    >
                      <Pencil aria-hidden="true" />
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <p className="muted small">No departments yet.</p>
      )}
      <form
        className="row mt-1"
        onSubmit={(e) => {
          e.preventDefault();
          if (ready) add.mutate({ code: code.trim().toUpperCase(), name: name.trim() });
        }}
      >
        <Input
          aria-label="Department code"
          className="input-sm"
          maxLength={2}
          placeholder="Code, e.g. GM"
          value={code}
          onChange={(e) => {
            add.reset();
            setCode(e.target.value.toUpperCase());
          }}
        />
        <Input
          aria-label="Department name"
          className="input-sm grow"
          maxLength={80}
          placeholder="Department name, e.g. General Medicine"
          value={name}
          onChange={(e) => {
            add.reset();
            setName(e.target.value);
          }}
        />
        <Button variant="secondary" size="sm" type="submit" disabled={!ready} busy={add.isPending}>
          <Plus aria-hidden="true" />
          Add
        </Button>
      </form>
      {add.isError ? <Alert tone="danger">{messageOf(add.error)}</Alert> : null}
      {editing ? (
        <DepartmentModal
          department={editing}
          onClose={() => {
            setEditing(null);
          }}
        />
      ) : null}
    </>
  );
}

function DepartmentModal({ department, onClose }: { department: Department; onClose: () => void }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [name, setName] = useState(department.name);
  const [active, setActive] = useState(department.active);
  const save = useMutation({
    mutationFn: () =>
      updateDepartment(department.id, { name: name.trim(), active, version: department.version }),
    onSuccess: () => {
      toast('Department saved.', 'success');
      void queryClient.invalidateQueries({ queryKey: DEPARTMENTS_KEY });
      void queryClient.invalidateQueries({ queryKey: DOCTORS_KEY });
      onClose();
    },
  });
  const form = 'department-edit';
  return (
    <Modal
      title={`Edit ${department.name}`}
      size="sm"
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button
            variant="primary"
            type="submit"
            form={form}
            disabled={!name.trim()}
            busy={save.isPending}
          >
            <Save aria-hidden="true" />
            Save
          </Button>
        </>
      }
    >
      <form
        id={form}
        className="form-grid"
        onSubmit={(e) => {
          e.preventDefault();
          save.mutate();
        }}
      >
        {save.isError ? (
          <div className="col-12">
            <Alert tone="danger">{messageOf(save.error)}</Alert>
          </div>
        ) : null}
        <Field className="col-4" label="Code" htmlFor="dep-code" hint="Never changes">
          <Input id="dep-code" value={department.code} readOnly />
        </Field>
        <Field className="col-8" label="Name" htmlFor="dep-name">
          <Input
            id="dep-name"
            maxLength={80}
            value={name}
            onChange={(e) => {
              setName(e.target.value);
            }}
          />
        </Field>
        <div className="col-12">
          <Switch checked={active} onChange={setActive}>
            Active — doctors can be added to it
          </Switch>
        </div>
      </form>
    </Modal>
  );
}
