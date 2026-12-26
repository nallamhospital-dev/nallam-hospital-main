import { useQuery } from '@tanstack/react-query';
import {
  AlertTriangle,
  Droplet,
  History,
  IdCard,
  Pencil,
  Phone,
  Pill,
  ReceiptText,
  Stethoscope,
  UserPlus,
  UserX,
} from 'lucide-react';
import { useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { avatarTone } from '@/shared/lib/avatarTone';
import { formatDate, formatDateTime, formatRupees } from '@/shared/lib/format';
import { initials } from '@/shared/lib/initials';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { Card } from '@/shared/ui/Card';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import { fetchPatient, GENDER_LABEL, PATIENTS_KEY, showMobile } from '../api';
import { CollectFeeModal } from '@/features/payments/components/CollectFeeModal';
import { PatientCardModal } from '../components/PatientCardModal';
import { PatientFormModal } from '../components/PatientFormModal';
import { usePatientHistory } from '../usePatientHistory';

const EVENT_ICON = { visit: Stethoscope, bill: ReceiptText, sale: Pill };

/** Patient profile (demo patients.js renderProfile). */
export function PatientProfilePage() {
  const { id = '' } = useParams();
  const [params] = useSearchParams();
  const me = useCurrentUser().data;
  const [editing, setEditing] = useState(false);
  const [card, setCard] = useState(false);
  const [collecting, setCollecting] = useState(false);
  const canCollect = ['op.bill', 'ip.deposit', 'hospital.closing'].some((c) =>
    hasPermission(me, c),
  );
  const patient = useQuery({
    queryKey: [...PATIENTS_KEY, id],
    queryFn: ({ signal }) => fetchPatient(id, signal),
  });

  const history = usePatientHistory(id);

  if (patient.isPending) return <Spinner />;
  if (patient.isError) {
    if (patient.error instanceof ApiRequestError && patient.error.status === 404) {
      return (
        <EmptyState
          icon={UserX}
          title="Patient not found"
          action={
            <Link className="btn btn-primary" to="/patients">
              All patients
            </Link>
          }
        />
      );
    }
    return (
      <Alert tone="danger">
        {patient.error instanceof ApiRequestError
          ? patient.error.message
          : 'The server could not be reached. Check the network and try again.'}
      </Alert>
    );
  }
  const p = patient.data;
  // One counter sees only its own bills, and the total must say so.
  const moneyOf =
    history.seesBills && history.seesSales
      ? 'Hospital and pharmacy bills'
      : history.seesBills
        ? 'Hospital bills only'
        : history.seesSales
          ? 'Pharmacy bills only'
          : 'Shown to billing staff';
  const address = [p.address, p.city, p.pincode].filter(Boolean).join(', ');

  return (
    <>
      {params.get('new') ? (
        <Alert tone="success">
          <strong>Patient registered.</strong> Patient ID <span className="mono">{p.uhid}</span> is
          ready. Print the patient card for the next visit.
        </Alert>
      ) : null}
      <section className="pt-hero card">
        <div className={`pt-avatar ${avatarTone(p.fullName)}`}>{initials(p.fullName)}</div>
        <div className="grow">
          <div className="row">
            <h1>{p.fullName}</h1>
            {p.allergies ? (
              <span className="tag tag-danger">
                <AlertTriangle className="ic-inline" aria-hidden="true" /> Allergy: {p.allergies}
              </span>
            ) : null}
          </div>
          <div className="pt-meta">
            <span className="mono strong">{p.uhid}</span>
            <span>
              {p.ageText} · {GENDER_LABEL[p.gender]}
            </span>
            <span>
              <Phone className="ic-inline" aria-hidden="true" />
              {showMobile(p.mobile)}
            </span>
            {p.bloodGroup ? (
              <span>
                <Droplet className="ic-inline" aria-hidden="true" />
                {p.bloodGroup}
              </span>
            ) : null}
          </div>
        </div>
        <div className="page-actions">
          {hasPermission(me, 'patient.edit') ? (
            <Button
              onClick={() => {
                setEditing(true);
              }}
            >
              <Pencil aria-hidden="true" />
              Edit
            </Button>
          ) : null}
          <Button
            onClick={() => {
              setCard(true);
            }}
          >
            <IdCard aria-hidden="true" />
            Patient card
          </Button>
        </div>
      </section>
      <section className="inv-zones inv-detail-zones mt-2" aria-label="Patient statistics">
        <ZoneCard
          icon="posCart"
          tone="navy"
          label="Pharmacy Bills"
          value={history.pharmacyBills ?? '—'}
          sub={history.seesSales ? 'Cancelled bills left out' : 'Shown to pharmacy staff'}
        />
        <ZoneCard
          icon="analytics"
          tone="teal"
          label="Total Billed"
          value={history.billed === null ? '—' : formatRupees(history.billed)}
          sub={moneyOf}
        />
        <ZoneCard
          icon="closing"
          tone={history.balance ? 'warn' : 'ok'}
          label="Balance Due"
          value={history.balance === null ? '—' : formatRupees(history.balance)}
          sub={moneyOf}
        />
        <ZoneCard
          icon="opQueue"
          tone="info"
          label="Last Visit"
          value={history.lastVisit ? formatDate(history.lastVisit.businessDate) : '—'}
          sub={
            history.lastVisit
              ? history.lastVisit.doctorName
              : !history.seesVisits
                ? 'Shown to OP staff'
                : history.visitsLoaded
                  ? 'No visits yet'
                  : ''
          }
        />
      </section>
      <div className="grid grid-1-2">
        <Card title="Patient details">
          <dl className="dl">
            <div>
              <dt>Patient ID</dt>
              <dd className="mono">{p.uhid}</dd>
            </div>
            <div>
              <dt>Date of birth</dt>
              <dd>{p.dobEstimated ? 'Not known (age given)' : formatDate(p.dob)}</dd>
            </div>
            <div>
              <dt>Age</dt>
              <dd>{p.ageText}</dd>
            </div>
            <div>
              <dt>Gender</dt>
              <dd>{GENDER_LABEL[p.gender]}</dd>
            </div>
            <div>
              <dt>Mobile</dt>
              <dd>{showMobile(p.mobile)}</dd>
            </div>
            <div>
              <dt>Email</dt>
              <dd>{p.email ?? '—'}</dd>
            </div>
            <div>
              <dt>Alternate number</dt>
              <dd>{p.altMobile ? showMobile(p.altMobile) : '—'}</dd>
            </div>
            <div>
              <dt>Address</dt>
              <dd>{address || '—'}</dd>
            </div>
            <div>
              <dt>Guardian / attender</dt>
              <dd>{p.guardianName ?? '—'}</dd>
            </div>
            <div>
              <dt>Blood group</dt>
              <dd>{p.bloodGroup ?? 'Not known'}</dd>
            </div>
            <div>
              <dt>Allergies</dt>
              <dd>
                {p.allergies ? (
                  <span className="text-danger strong">{p.allergies}</span>
                ) : (
                  'None noted'
                )}
              </dd>
            </div>
            <div>
              <dt>WhatsApp</dt>
              <dd>{p.whatsappConsent ? 'Messages allowed' : 'No messages'}</dd>
            </div>
            <div>
              <dt>Registered</dt>
              <dd>
                {formatDateTime(p.registeredAt)}
                <div className="cell-sub">by {p.registeredBy || '—'}</div>
              </dd>
            </div>
            <div>
              <dt>Registration fee</dt>
              <dd>
                {p.registrationFeeStatus === 'PAID' ? (
                  <Badge tone="success">Paid</Badge>
                ) : p.registrationFeeStatus === 'DUE' ? (
                  <>
                    <Badge tone="warning">Due</Badge>{' '}
                    {canCollect ? (
                      <Button
                        variant="secondary"
                        size="sm"
                        onClick={() => {
                          setCollecting(true);
                        }}
                      >
                        Collect fee
                      </Button>
                    ) : null}
                  </>
                ) : (
                  <span className="muted">Not applicable (no fee was set at registration)</span>
                )}
              </dd>
            </div>
          </dl>
        </Card>
        <Card title="Visit history" sub="The latest visits and bills under this Patient ID">
          {history.failed ? (
            <Alert tone="danger">Some visits or bills could not be loaded. Reload the page.</Alert>
          ) : null}
          <ul className="timeline">
            {history.events.map((e) => {
              const Icon = EVENT_ICON[e.kind];
              return (
                <li key={e.key}>
                  <span className="tl-dot">
                    <Icon aria-hidden="true" />
                  </span>
                  <div className="row-between">
                    <strong>
                      <Link to={e.to}>{e.title}</Link>
                    </strong>
                  </div>
                  <p>{e.detail}</p>
                  <p className="tiny">{formatDateTime(e.at)}</p>
                </li>
              );
            })}
            <li>
              <span className="tl-dot success">
                <UserPlus aria-hidden="true" />
              </span>
              <div className="row-between">
                <strong>Registered</strong>
              </div>
              <p>Patient ID {p.uhid} created</p>
              <p className="tiny">
                {formatDateTime(p.registeredAt)}
                {p.registeredBy ? ` · ${p.registeredBy}` : ''}
              </p>
            </li>
          </ul>
          {history.events.length || history.loading || history.failed ? null : (
            <EmptyState icon={History} title="No visits or bills yet" />
          )}
        </Card>
      </div>
      {editing ? (
        <PatientFormModal
          patient={p}
          onClose={() => {
            setEditing(false);
          }}
        />
      ) : null}
      {collecting ? (
        <CollectFeeModal
          patientId={p.id}
          patientName={`${p.fullName} · ${p.uhid}`}
          onClose={() => {
            setCollecting(false);
          }}
        />
      ) : null}
      {card ? (
        <PatientCardModal
          patient={p}
          onClose={() => {
            setCard(false);
          }}
        />
      ) : null}
    </>
  );
}
