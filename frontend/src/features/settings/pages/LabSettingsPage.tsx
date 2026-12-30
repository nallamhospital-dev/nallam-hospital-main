import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { PageHeader } from '@/shared/ui/PageHeader';
import { SettingRow } from '@/shared/ui/SettingRow';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchLabSettings, LAB_SETTINGS_KEY, saveLabSettings, type SettingValue } from '../api';
import { SettingsTabs } from '../components/SettingsTabs';

const SWITCHES = [
  [
    'lab.signatoryOnly',
    'Only authorised signatories verify and amend',
    'A signatory has a qualification and a council registration number in User Accounts.',
  ],
  [
    'lab.secondPersonVerification',
    'Verified by a different person',
    'Whoever entered or corrected the results cannot verify them.',
  ],
  [
    'lab.criticalCallRequired',
    'A critical value must be phoned to the doctor',
    'The call with read back is logged before the report is released.',
  ],
  [
    'lab.payBeforeHandover',
    'Collect the balance before the hand-over',
    'Emergency bills are excepted.',
  ],
] as const;

const NUMBERS = [
  [
    'lab.criticalEscalateMins',
    'Alert the owner when a critical value is not informed after',
    'minutes',
  ],
  ['lab.notifyWithinHours', 'Report a notifiable disease within', 'hours'],
  ['lab.reportKeepDays', 'List a report as not collected after', 'days'],
  ['lab.kitVarianceTolerance', 'Tell me about a stock count short by more than', 'units'],
] as const;

const TEXTS = [
  [
    'lab.msgReady',
    'Report ready, to the patient',
    '{name} {sid} {tests} {hospital} {days} {phone}',
  ],
  ['lab.msgAmended', 'Report corrected, to the patient', '{name} {sid} {hospital} {days} {phone}'],
  [
    'lab.msgDoctor',
    'Report ready, to the doctor',
    '{doctor} {name} {sid} {tests} {hospital} {phone}',
  ],
  [
    'lab.msgDoctorAmended',
    'Report corrected, to the doctor',
    '{doctor} {name} {sid} {tests} {hospital} {phone}',
  ],
  [
    'lab.msgRecollect',
    'New sample needed, to the patient',
    '{name} {sid} {tests} {hospital} {phone}',
  ],
] as const;

/** Settings → Lab rules (07-lab-part2 §16). */
export function LabSettingsPage() {
  const settings = useQuery({
    queryKey: LAB_SETTINGS_KEY,
    queryFn: ({ signal }) => fetchLabSettings(signal),
  });
  return (
    <>
      <PageHeader subtitle="How the lab signs, phones and hands over results. Every change is recorded." />
      <SettingsTabs />
      {settings.isError ? (
        <Alert tone="danger">The lab rules could not be loaded. Try again.</Alert>
      ) : settings.data ? (
        <Rules values={settings.data} />
      ) : (
        <Spinner dark />
      )}
    </>
  );
}

function Rules({ values }: { values: SettingValue[] }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [draft, setDraft] = useState<Record<string, string>>({});
  const save = useMutation({
    mutationFn: saveLabSettings,
    onSuccess: (now) => {
      queryClient.setQueryData(LAB_SETTINGS_KEY, now);
      setDraft({});
      toast('Lab rules saved.', 'success');
    },
    onError: (e) => {
      toast(errorText(e, 'Could not save the lab rules.'), 'error');
      void queryClient.invalidateQueries({ queryKey: LAB_SETTINGS_KEY });
    },
  });
  const now = (key: string) => draft[key] ?? values.find((v) => v.key === key)?.value ?? '';
  const changes = values
    .filter((v) => draft[v.key] !== undefined && draft[v.key] !== v.value)
    .map((v) => ({ ...v, value: draft[v.key] ?? v.value }));
  const bad = NUMBERS.some(
    ([key]) =>
      !(key === 'lab.kitVarianceTolerance' ? /^\d{1,3}$/ : /^[1-9]\d{0,2}$/).test(now(key)),
  );
  const noSid = TEXTS.some(([key]) => !now(key).includes('{sid}'));
  return (
    <section className="card">
      <div className="card-body">
        <div className="setting-rows">
          {SWITCHES.map(([key, title, description]) => (
            <SettingRow
              key={key}
              title={title}
              description={description}
              checked={now(key) === 'true'}
              disabled={save.isPending}
              onChange={(on) => {
                setDraft((d) => ({ ...d, [key]: String(on) }));
              }}
            />
          ))}
        </div>
        <div className="form-grid mt-2">
          {NUMBERS.map(([key, label, unit]) => (
            <div className="field col-4" key={key}>
              <label htmlFor={key}>
                {label} ({unit})
              </label>
              <input
                id={key}
                className="input"
                inputMode="numeric"
                maxLength={3}
                value={now(key)}
                onChange={(e) => {
                  setDraft((d) => ({ ...d, [key]: e.target.value.trim() }));
                }}
              />
            </div>
          ))}
        </div>
        <h3 className="mt-2">WhatsApp messages</h3>
        <p className="muted small">
          Words in curly brackets are filled in by themselves. Keep {'{sid}'} in every message, and
          never write a result.
        </p>
        {TEXTS.map(([key, label, holes]) => (
          <div className="field mt-1" key={key}>
            <label htmlFor={key}>{label}</label>
            <textarea
              id={key}
              className="input"
              rows={3}
              maxLength={500}
              value={now(key)}
              onChange={(e) => {
                setDraft((d) => ({ ...d, [key]: e.target.value }));
              }}
            />
            <p className="muted small">{holes}</p>
          </div>
        ))}
        {noSid ? <Alert tone="danger">Every message needs {'{sid}'}.</Alert> : null}
        {bad ? <Alert tone="danger">Enter whole numbers, at most 999.</Alert> : null}
        <div className="mt-2">
          <Button
            variant="primary"
            busy={save.isPending}
            disabled={!changes.length || bad || noSid}
            onClick={() => {
              save.mutate(changes);
            }}
          >
            Save lab rules
          </Button>
        </div>
      </div>
    </section>
  );
}
