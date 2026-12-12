import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Save, Search } from 'lucide-react';
import { useId, useMemo, useState } from 'react';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Field } from '@/shared/ui/Field';
import { Input } from '@/shared/ui/Input';
import { Modal } from '@/shared/ui/Modal';
import { Spinner } from '@/shared/ui/Spinner';
import { Switch } from '@/shared/ui/Switch';
import {
  createRole,
  fetchResponsibilities,
  RESPONSIBILITIES_KEY,
  ROLES_KEY,
  updateRole,
  USERS_KEY,
  type ResponsibilityGroup,
  type Role,
  RESERVED_RESPONSIBILITIES as RESERVED,
} from '../api';
import { messageOf } from '../errors';
import { roleSchema, type RoleForm } from '../schemas';

const FORM = 'role-form';

interface Props {
  /** The role to edit; "copy" starts a new role from its ticks. */
  role?: Role;
  mode: 'add' | 'edit' | 'copy';
  onClose: () => void;
}

/** Role form (01-platform §19): name, two-step tick, responsibilities grouped by area. */
export function RoleFormModal({ role, mode, onClose }: Props) {
  const catalogue = useQuery({
    queryKey: RESPONSIBILITIES_KEY,
    queryFn: ({ signal }) => fetchResponsibilities(signal),
    staleTime: Infinity,
  });
  const queryClient = useQueryClient();
  const toast = useToast();
  const [formError, setFormError] = useState<string>();
  const {
    register,
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<RoleForm>({
    resolver: zodResolver(roleSchema),
    defaultValues: {
      name:
        mode === 'edit' ? (role?.name ?? '') : mode === 'copy' ? `${role?.name ?? ''} (copy)` : '',
      description: role?.description ?? '',
      needsTwoStep: role?.needsTwoStep ?? false,
      responsibilities: (role?.responsibilities ?? []).filter((c) => !RESERVED.has(c)),
    },
  });
  const ticked = useWatch({ control, name: 'responsibilities' });

  const save = useMutation({
    mutationFn: (v: RoleForm) =>
      mode === 'edit' && role
        ? updateRole(role.id, { ...v, version: role.version })
        : createRole(v),
    onSuccess: (saved) => {
      void queryClient.invalidateQueries({ queryKey: ROLES_KEY });
      void queryClient.invalidateQueries({ queryKey: USERS_KEY });
      toast(
        mode === 'edit'
          ? `${saved.name} saved. Its users get the change on their next click.`
          : `Role ${saved.name} created.`,
      );
      onClose();
    },
    onError: (error) => {
      setFormError(messageOf(error));
    },
  });
  const onSubmit = handleSubmit((v) => {
    setFormError(undefined);
    save.mutate(v);
  });

  return (
    <Modal
      title={mode === 'edit' ? `Edit role — ${role?.name ?? ''}` : 'Add role'}
      subtitle={`${String(ticked.length)} responsibilities ticked`}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" type="submit" form={FORM} busy={save.isPending}>
            <Save aria-hidden="true" />
            {mode === 'edit' ? 'Save changes' : 'Create role'}
          </Button>
        </>
      }
    >
      <form id={FORM} className="form-grid" noValidate onSubmit={(e) => void onSubmit(e)}>
        {formError ? (
          <div className="col-12">
            <Alert tone="danger">{formError}</Alert>
          </div>
        ) : null}
        <Field
          className="col-6"
          label={
            <>
              Role name <span className="req">*</span>
            </>
          }
          htmlFor="rf-name"
          error={errors.name?.message}
        >
          <Input
            id="rf-name"
            maxLength={60}
            autoFocus
            placeholder="e.g. Night Pharmacy"
            invalid={Boolean(errors.name)}
            {...register('name')}
          />
        </Field>
        <Field
          className="col-6"
          label="Description"
          htmlFor="rf-desc"
          error={errors.description?.message}
        >
          <Input
            id="rf-desc"
            maxLength={255}
            placeholder="What this role is for"
            {...register('description')}
          />
        </Field>
        <div className="col-12">
          <Controller
            control={control}
            name="needsTwoStep"
            render={({ field }) => (
              <Switch className="switch-desc" checked={field.value} onChange={field.onChange}>
                <span>
                  <strong>Needs two-step sign-in</strong>
                  <small>
                    People with this role type a code from their phone after the password, while
                    two-step sign-in is switched on in Settings → Security.
                  </small>
                </span>
              </Switch>
            )}
          />
        </div>
        <div className="col-12">
          {catalogue.isPending ? (
            <p className="muted">
              <Spinner dark /> Loading responsibilities…
            </p>
          ) : catalogue.isError ? (
            <Alert tone="danger">{messageOf(catalogue.error)}</Alert>
          ) : (
            <Controller
              control={control}
              name="responsibilities"
              render={({ field }) => (
                <ResponsibilityPicker
                  groups={catalogue.data}
                  value={field.value}
                  onChange={field.onChange}
                  error={errors.responsibilities?.message}
                />
              )}
            />
          )}
        </div>
      </form>
    </Modal>
  );
}

function ResponsibilityPicker({
  groups,
  value,
  onChange,
  error,
}: {
  groups: readonly ResponsibilityGroup[];
  value: readonly string[];
  onChange: (next: string[]) => void;
  error: string | undefined;
}) {
  const searchId = useId();
  const [query, setQuery] = useState('');
  const chosen = useMemo(() => new Set(value), [value]);
  const needle = query.trim().toLowerCase();

  const set = (codes: readonly string[], on: boolean) => {
    const next = new Set(chosen);
    codes.forEach((c) => (on ? next.add(c) : next.delete(c)));
    onChange([...next].sort());
  };

  return (
    <fieldset className={error ? 'resp-picker has-error' : 'resp-picker'}>
      <legend>
        Responsibilities <span className="req">*</span>
      </legend>
      <div className="input-icon resp-search">
        <Search aria-hidden="true" />
        <input
          id={searchId}
          className="input"
          type="search"
          placeholder="Search responsibilities…"
          aria-label="Search responsibilities"
          value={query}
          onChange={(e) => {
            setQuery(e.target.value);
          }}
        />
      </div>
      {error ? <p className="field-error">{error}</p> : null}
      {groups.map((group) => {
        const usable = group.responsibilities.filter((r) => !RESERVED.has(r.code));
        const shown = usable.filter(
          (r) => !needle || r.description.toLowerCase().includes(needle) || r.code.includes(needle),
        );
        if (shown.length === 0) return null;
        const count = usable.filter((r) => chosen.has(r.code)).length;
        const all = count === usable.length;
        return (
          <section className="resp-group" key={group.name} aria-label={group.name}>
            <header className="resp-group-head">
              <h3>{group.name}</h3>
              <span className="muted small">
                {count} of {usable.length}
              </span>
              <button
                type="button"
                className="btn btn-ghost btn-sm"
                onClick={() => {
                  set(
                    usable.map((r) => r.code),
                    !all,
                  );
                }}
              >
                {all ? 'Clear all' : 'Select all'}
              </button>
            </header>
            <div className="resp-list">
              {shown.map((r) => (
                <label className="resp-item" key={r.code}>
                  <input
                    type="checkbox"
                    checked={chosen.has(r.code)}
                    onChange={(e) => {
                      set([r.code], e.target.checked);
                    }}
                  />
                  <span>
                    {r.description}
                    <small className="mono">{r.code}</small>
                  </span>
                </label>
              ))}
            </div>
          </section>
        );
      })}
    </fieldset>
  );
}
