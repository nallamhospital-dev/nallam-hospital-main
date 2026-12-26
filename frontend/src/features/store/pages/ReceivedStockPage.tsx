import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PackageOpen, Plus } from 'lucide-react';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { formatDate, formatDateTime, formatRupees } from '@/shared/lib/format';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { discardDraft, fetchDrafts, fetchGrns, GRN_LABEL, GRN_TONE, STORE_KEY, ymd } from '../api';
import { billDiffers } from '../billMoney';

/** Received Stock (demo grn.js renderList): every supplier bill taken in. */
export function ReceivedStockPage() {
  const navigate = useNavigate();
  const [from, setFrom] = useState(() => ymd(new Date(Date.now() - 29 * 86_400_000)));
  const [to, setTo] = useState(() => ymd(new Date()));
  const query = useQuery({
    queryKey: [...STORE_KEY, 'grns', from, to],
    queryFn: () => fetchGrns(from, to),
  });
  const queryClient = useQueryClient();
  const drafts = useQuery({ queryKey: [...STORE_KEY, 'drafts'], queryFn: fetchDrafts });
  const drop = useMutation({
    mutationFn: discardDraft,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...STORE_KEY, 'drafts'] });
    },
  });
  return (
    <>
      <PageHeader
        subtitle="Supplier bills received into the Central Store, newest first."
        actions={
          <Link className="btn btn-primary" to="/grn/new">
            <Plus aria-hidden="true" />
            Receive Stock
          </Link>
        }
      />
      {drafts.data?.length ? (
        <section className="card mb-2">
          <header className="card-head">
            <h2>My drafts</h2>
            <span className="inv-cnt">{drafts.data.length}</span>
          </header>
          <div className="table-scroll">
            <table className="table dense">
              <tbody>
                {drafts.data.map((d) => (
                  <tr key={d.id}>
                    <td>{d.title}</td>
                    <td className="small">Saved {formatDateTime(d.updatedAt)}</td>
                    <td className="ta-right">
                      <Link
                        className="btn btn-secondary btn-sm"
                        to={`/grn/new?draft=${String(d.id)}`}
                      >
                        Continue
                      </Link>
                      <Button
                        variant="ghost"
                        size="sm"
                        busy={drop.isPending}
                        onClick={() => {
                          drop.mutate(d.id);
                        }}
                      >
                        Discard
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      ) : null}
      <section className="inv-workbench card">
        <div className="toolbar inv-toolbar">
          <input
            className="input"
            type="date"
            aria-label="From"
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
            }}
          />
          <input
            className="input"
            type="date"
            aria-label="To"
            value={to}
            onChange={(e) => {
              setTo(e.target.value);
            }}
          />
        </div>
        {!query.data ? (
          <Spinner dark />
        ) : query.data.length ? (
          <div className="table-scroll">
            <table className="table">
              <thead>
                <tr>
                  <th>GRN</th>
                  <th>Supplier</th>
                  <th>Invoice</th>
                  <th className="ta-right">Total</th>
                  <th>Status</th>
                  <th>Received</th>
                </tr>
              </thead>
              <tbody>
                {query.data.map((g) => (
                  <tr
                    key={g.id}
                    className="clickable"
                    onClick={() => {
                      void navigate(`/grn/${String(g.id)}`);
                    }}
                  >
                    <td className="mono strong">{g.grnNo}</td>
                    <td>{g.supplier}</td>
                    <td>
                      {g.invoiceNo}
                      <div className="cell-sub">{formatDate(g.invoiceDate)}</div>
                    </td>
                    <td className="ta-right">{formatRupees(g.total)}</td>
                    <td>
                      <Badge tone={GRN_TONE[g.status]}>{GRN_LABEL[g.status]}</Badge>{' '}
                      {billDiffers(g.billDiff) ? <Badge tone="warning">Total differs</Badge> : null}
                    </td>
                    <td className="small">
                      {formatDateTime(g.createdAt)}
                      <div className="cell-sub">{g.createdBy}</div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={PackageOpen} title="No bills received in this period" />
        )}
      </section>
    </>
  );
}
