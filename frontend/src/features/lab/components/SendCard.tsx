import { useMutation, useQuery } from '@tanstack/react-query';
import { MessageCircle, Stethoscope } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { formatDateTime } from '@/shared/lib/format';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchDoctorContact, LAB_REPORTS_KEY, type Message, sendWhatsapp } from '../reports';
import type { ResultVisit, SentMessage } from '../results';

const KIND: Record<SentMessage['kind'], string> = {
  READY: 'Report ready',
  AMENDED: 'Report corrected',
  DOCTOR: 'Told the doctor',
  RECOLLECT: 'New sample needed',
};

/**
 * WhatsApp, click to send (demo lab/sid.js send card, LR-15): the message opens filled in and staff
 * press Send. It never holds a result. A confidential test is never sent (LR-26).
 */
export function SendCard({
  visit: v,
  ready,
  onSent,
}: {
  visit: ResultVisit;
  ready: boolean;
  onSent: (visit: ResultVisit, opened: boolean) => void;
}) {
  const toast = useToast();
  const [asking, setAsking] = useState(false);
  const [blocked, setBlocked] = useState<string | null>(null);
  const send = useMutation({
    mutationFn: ({ body }: { body: Message; tab: Window | null }) => sendWhatsapp(v.id, body),
    onSuccess: ({ link, visit }, { tab }) => {
      setAsking(false);
      if (tab) {
        tab.opener = null;
        tab.location.href = link;
      } else {
        setBlocked(link);
      }
      onSent(visit, tab !== null);
    },
    onError: (e, { tab }) => {
      tab?.close();
      toast(errorText(e, 'Could not prepare the message.'), 'error');
    },
  });
  // The tab is opened by the click itself; opened later, the browser would block it.
  const open = (body: Message) => {
    setBlocked(null);
    send.mutate({ body, tab: window.open('', '_blank') });
  };
  const old = v.sent.filter((s) => s.old);
  if (!ready && !v.recollect && !v.sent.length) return null;
  return (
    <section className="h-box">
      <div className="h-sech">
        <h2>Messages</h2>
        <span className="h-muted">
          {v.confidential
            ? 'Confidential — never sent; hand over in person'
            : 'WhatsApp opens with the text filled in; press Send there'}
        </span>
        <span className="h-grow" />
        {v.recollect && !v.confidential ? (
          <Button
            disabled={send.isPending}
            onClick={() => {
              open({ kind: 'RECOLLECT' });
            }}
          >
            <MessageCircle size={15} aria-hidden />
            Ask for a new sample
          </Button>
        ) : null}
        {ready && !v.confidential ? (
          <>
            <Button
              onClick={() => {
                setAsking(true);
              }}
            >
              <Stethoscope size={15} aria-hidden />
              Tell the doctor
            </Button>
            <Button
              variant="primary"
              disabled={send.isPending}
              onClick={() => {
                open({ kind: 'REPORT' });
              }}
            >
              <MessageCircle size={15} aria-hidden />
              Send on WhatsApp
            </Button>
          </>
        ) : null}
      </div>
      {blocked ? (
        <div className="h-msg amber">
          Your browser blocked the new tab.{' '}
          <a href={blocked} target="_blank" rel="noopener noreferrer">
            Open the message in WhatsApp
          </a>
        </div>
      ) : null}
      {old.length ? (
        <div className="h-msg red">
          Send the corrected report again. These people have the old copy:{' '}
          {[...new Set(old.map((s) => `${s.toName} (${s.mobile})`))].join(', ')}
        </div>
      ) : null}
      {v.sent.length ? (
        <table className="h-table">
          <tbody>
            {v.sent.map((s) => (
              <tr key={`${s.at}${s.mobile}`}>
                <td>{KIND[s.kind]}</td>
                <td>
                  {s.toName} <span className="h-muted">{s.mobile}</span>
                </td>
                <td>
                  Opened in WhatsApp {formatDateTime(s.at)}
                  {s.by ? ` by ${s.by}` : ''}
                </td>
                <td>{s.old ? <span className="h-late">Old copy</span> : null}</td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : null}
      {asking ? (
        <DoctorDialog
          visitId={v.id}
          busy={send.isPending}
          onSend={(toName, mobile) => {
            open({ kind: 'DOCTOR', toName, mobile });
          }}
          onClose={() => {
            setAsking(false);
          }}
        />
      ) : null}
    </section>
  );
}

function DoctorDialog({
  visitId,
  busy,
  onSend,
  onClose,
}: {
  visitId: number;
  busy: boolean;
  onSend: (name: string, mobile: string) => void;
  onClose: () => void;
}) {
  const contact = useQuery({
    queryKey: [...LAB_REPORTS_KEY, 'doctor', visitId],
    queryFn: ({ signal }) => fetchDoctorContact(visitId, signal),
  });
  const [name, setName] = useState<string | null>(null);
  const [mobile, setMobile] = useState<string | null>(null);
  const n = name ?? contact.data?.name ?? '';
  const m = mobile ?? contact.data?.mobile ?? '';
  const digits = m.replace(/[\s()+-]/g, '').replace(/^(91|0)(?=\d{10}$)/, '');
  return (
    <Modal
      size="sm"
      title="Tell the doctor"
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button
            variant="primary"
            busy={busy}
            disabled={!n.trim() || !/^[6-9]\d{9}$/.test(digits)}
            onClick={() => {
              onSend(n, digits);
            }}
          >
            Open WhatsApp
          </Button>
        </>
      }
    >
      {contact.isPending ? (
        <Spinner dark />
      ) : (
        <>
          <p className="muted small">
            The message names the patient and the tests, not the results. Check the number.
          </p>
          <div className="field mt-1">
            <label htmlFor="sd-name">
              Doctor <span className="req">*</span>
            </label>
            <input
              id="sd-name"
              className="input"
              maxLength={120}
              value={n}
              onChange={(e) => {
                setName(e.target.value);
              }}
            />
          </div>
          <div className="field mt-1">
            <label htmlFor="sd-mobile">
              Mobile <span className="req">*</span>
            </label>
            <input
              id="sd-mobile"
              className="input"
              inputMode="tel"
              maxLength={20}
              value={m}
              onChange={(e) => {
                setMobile(e.target.value);
              }}
            />
          </div>
        </>
      )}
    </Modal>
  );
}
