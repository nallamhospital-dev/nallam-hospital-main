import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Save } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { BRANDING_KEY } from '@/shared/api/branding';
import { ApiRequestError } from '@/shared/api/http';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Card } from '@/shared/ui/Card';
import { Field } from '@/shared/ui/Field';
import { Input } from '@/shared/ui/Input';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import {
  fetchHospitalSettings,
  HOSPITAL_SETTINGS_KEY,
  saveHospitalSettings,
  type SettingValue,
} from '../api';
import { LogoField } from '../components/LogoField';
import { SettingsTabs } from '../components/SettingsTabs';
import { hospitalSchema, settingKeyOf, type HospitalForm, type HospitalKey } from '../schemas';

const FORM = 'hospital-settings';
const SUBTITLE =
  'Configuration is stored as data — changing it here updates the whole application without code changes.';

function messageOf(error: unknown): string {
  if (error instanceof ApiRequestError && error.status === 409)
    return 'Someone else saved these settings a moment ago. Reload the page to see their changes, then save again.';
  return error instanceof ApiRequestError
    ? error.message
    : 'The server could not be reached. Check the network and try again.';
}

/** Settings → Hospital (demo settings.js "Hospital Branding" and "Receipt details"). */
export function HospitalSettingsPage() {
  const state = useQuery({
    queryKey: HOSPITAL_SETTINGS_KEY,
    queryFn: ({ signal }) => fetchHospitalSettings(signal),
  });
  if (state.isSuccess) return <HospitalSettingsForm values={state.data} />;
  return (
    <>
      <PageHeader subtitle={SUBTITLE} />
      <SettingsTabs />
      {state.isError ? (
        <Alert tone="danger">{messageOf(state.error)}</Alert>
      ) : (
        <p className="muted">
          <Spinner dark /> Loading…
        </p>
      )}
    </>
  );
}

function HospitalSettingsForm({ values }: { values: readonly SettingValue[] }) {
  const byKey = new Map(values.map((v) => [v.key, v]));
  const initial = Object.fromEntries(
    (Object.keys(hospitalSchema.shape) as HospitalKey[]).map((k) => [
      k,
      byKey.get(settingKeyOf(k))?.value ?? '',
    ]),
  ) as HospitalForm;
  const queryClient = useQueryClient();
  const toast = useToast();
  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<HospitalForm>({ resolver: zodResolver(hospitalSchema), defaultValues: initial });

  const save = useMutation({
    mutationFn: (form: HospitalForm) =>
      saveHospitalSettings(
        (Object.keys(form) as HospitalKey[])
          .filter((k) => form[k] !== initial[k])
          .map((k) => ({
            key: settingKeyOf(k),
            value: form[k],
            version: byKey.get(settingKeyOf(k))?.version ?? 0,
          })),
      ),
    onSuccess: (saved) => {
      queryClient.setQueryData(HOSPITAL_SETTINGS_KEY, saved);
      void queryClient.invalidateQueries({ queryKey: BRANDING_KEY });
      reset(Object.fromEntries(saved.map((v) => [v.key, v.value])));
      toast('Settings saved. Every change is recorded in the audit log.', 'success');
    },
  });

  const field = (key: HospitalKey, label: string, className: string, hint?: string) => (
    <Field
      className={className}
      label={label}
      htmlFor={`hs-${key}`}
      error={errors[key]?.message}
      {...(hint ? { hint } : {})}
    >
      <Input id={`hs-${key}`} invalid={Boolean(errors[key])} {...register(key)} />
    </Field>
  );

  return (
    <>
      <PageHeader
        subtitle={SUBTITLE}
        actions={
          <Button variant="primary" type="submit" form={FORM} busy={save.isPending}>
            <Save aria-hidden="true" />
            Save settings
          </Button>
        }
      />
      <SettingsTabs />
      <form
        id={FORM}
        noValidate
        onSubmit={(e) =>
          void handleSubmit((form) => {
            const changed = (Object.keys(form) as HospitalKey[]).some(
              (k) => form[k] !== initial[k],
            );
            if (changed) save.mutate(form);
            else toast('Nothing has changed.', 'info');
          })(e)
        }
      >
        {save.isError ? <Alert tone="danger">{messageOf(save.error)}</Alert> : null}
        <div className="grid grid-2">
          <Card title="Hospital Branding">
            <div className="form-grid">
              <LogoField />
              {field('name', 'Hospital Name', 'col-6')}
              {field('city', 'City / Address line', 'col-6')}
              {field('tagline', 'Tagline', 'col-12', 'Shown under the name in the menu')}
              {field('bannerTitle', 'Login Banner Title', 'col-12')}
              <Field
                className="col-12"
                label="Login Banner Subtitle"
                htmlFor="hs-bannerSubtitle"
                error={errors.bannerSubtitle?.message}
              >
                <textarea
                  id="hs-bannerSubtitle"
                  className="input"
                  rows={2}
                  {...register('bannerSubtitle')}
                />
              </Field>
            </div>
          </Card>
          <Card title="Letterhead details" sub="Printed on bills, receipts and reports">
            <div className="form-grid">
              {field('address', 'Address', 'col-12')}
              {field('phone', 'Phone', 'col-6')}
              {field('gstin', 'GSTIN', 'col-6', '15 characters')}
              {field('drugLicence', 'Drug licence no.', 'col-6', 'Form 20B / 21B numbers')}
              {field('establishmentRegNo', 'Establishment reg. no.', 'col-6')}
            </div>
          </Card>
        </div>
      </form>
    </>
  );
}
