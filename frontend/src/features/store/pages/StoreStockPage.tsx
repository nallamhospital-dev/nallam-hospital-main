import { useQuery } from '@tanstack/react-query';
import {
  ArrowRightLeft,
  Boxes,
  ClipboardCheck,
  ClipboardList,
  PackagePlus,
  Search,
} from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { formatDate } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Tag } from '@/shared/ui/Badge';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import { fetchShelf, STORE_KEY, TYPE_LABEL, type ShelfItem } from '../api';
import { WaitingBills } from '../components/WaitingBills';

type Flag = '' | 'low' | 'out' | 'expiring';

/** Store Stock (demo store-stock.js): the store's own shelf in four sections with flags. */
export function StoreStockPage() {
  const { data: me } = useCurrentUser();
  return (
    <ShelfView
      place="CENTRAL_STORE"
      here="In store"
      subtitle="The Central Store's own shelf: what is in stock, what is low, and what is near expiry."
      actions={
        <>
          {hasPermission(me, 'store.transfer') ? (
            <Link className="btn btn-secondary" to="/transfers">
              <ArrowRightLeft aria-hidden="true" />
              Store → Pharmacy
            </Link>
          ) : null}
          {hasPermission(me, 'grn.create') ? (
            <Link className="btn btn-primary" to="/grn/new">
              <PackagePlus aria-hidden="true" />
              Receive Stock
            </Link>
          ) : null}
        </>
      }
    />
  );
}

/** Pharmacy Stock: the same view of the pharmacy's shelf, expired batches included. */
export function PharmacyStockPage() {
  const { data: me } = useCurrentUser();
  return (
    <ShelfView
      place="PHARMACY"
      here="In pharmacy"
      subtitle="The pharmacy's own shelf. Expired batches are never sold; take them off with a stock correction."
      actions={
        <>
          {hasPermission(me, 'pharmacy.bill') && hasPermission(me, 'adjustment.request') ? (
            <Link className="btn btn-secondary" to="/adjustments">
              <ClipboardCheck aria-hidden="true" />
              Stock Corrections
            </Link>
          ) : null}
          {hasPermission(me, 'pharmacy.bill') && hasPermission(me, 'stock.request') ? (
            <Link className="btn btn-primary" to="/requests">
              <ClipboardList aria-hidden="true" />
              Ask the store
            </Link>
          ) : null}
        </>
      }
    />
  );
}

function ShelfView({
  place,
  here,
  subtitle,
  actions,
}: {
  place: 'CENTRAL_STORE' | 'PHARMACY';
  here: string;
  subtitle: string;
  actions: ReactNode;
}) {
  const query = useQuery({
    queryKey: [...STORE_KEY, 'shelf', place],
    queryFn: () => fetchShelf(place),
  });
  const [flag, setFlag] = useState<Flag>('');
  const [q, setQ] = useState('');
  const all = query.data?.items ?? [];
  const count = (f: (i: ShelfItem) => boolean) => all.filter(f).length;
  const needle = q.trim().toLowerCase();
  const rows = all.filter(
    (i) =>
      (!flag ||
        (flag === 'low' && i.low) ||
        (flag === 'out' && i.out) ||
        (flag === 'expiring' && (i.expiring || i.expired))) &&
      (!needle || `${i.name} ${i.code ?? ''}`.toLowerCase().includes(needle)),
  );
  const types = ['MEDICINE', 'CONSUMABLE', 'GENERAL'] as const;
  return (
    <>
      <PageHeader subtitle={subtitle} actions={actions} />
      <WaitingBills count={query.data?.waitingBills} />
      <section className="inv-zones" aria-label="Stock overview">
        <ZoneCard
          icon="store"
          tone="navy"
          label="Items in Stock"
          value={count((i) => i.qty > 0)}
          sub={`${String(all.length)} items listed`}
          active={flag === ''}
          onSelect={() => {
            setFlag('');
          }}
        />
        <ZoneCard
          icon="alerts"
          tone="warn"
          label="Low Stock"
          value={count((i) => i.low)}
          sub="At or below reorder level"
          active={flag === 'low'}
          onSelect={() => {
            setFlag('low');
          }}
        />
        <ZoneCard
          icon="closing"
          tone="danger"
          label="Out of Stock"
          value={count((i) => i.out)}
          sub="Nothing on the shelf"
          active={flag === 'out'}
          onSelect={() => {
            setFlag('out');
          }}
        />
        <ZoneCard
          icon="medicines"
          tone="teal"
          label="Near / Past Expiry"
          value={count((i) => i.expiring || i.expired)}
          sub="Within 90 days or expired"
          active={flag === 'expiring'}
          onSelect={() => {
            setFlag('expiring');
          }}
        />
      </section>
      <section className="inv-workbench card">
        <div className="toolbar inv-toolbar">
          <div className="search">
            <Search aria-hidden="true" />
            <input
              className="input"
              type="search"
              aria-label="Search stock"
              placeholder="Search item name or code…"
              value={q}
              onChange={(e) => {
                setQ(e.target.value);
              }}
            />
          </div>
        </div>
        {query.isError ? (
          <Alert tone="danger">The stock could not be loaded. Please refresh the page.</Alert>
        ) : !query.data ? (
          <Spinner dark />
        ) : !rows.length ? (
          <EmptyState icon={Boxes} title="No items to show" />
        ) : (
          types.map((t) => {
            const list = rows.filter((i) => i.type === t);
            return list.length ? (
              <div key={t} className="mb-2">
                <h3 className="section-title shelf-title">{TYPE_LABEL[t]}</h3>
                <div className="table-scroll">
                  <table className="table dense">
                    <thead>
                      <tr>
                        <th>Item</th>
                        <th className="ta-right">{here}</th>
                        <th className="ta-right">Reorder level</th>
                        <th>Batches</th>
                        <th>Nearest expiry</th>
                        <th>Flags</th>
                      </tr>
                    </thead>
                    <tbody>
                      {list.map((i) => (
                        <tr key={i.itemId}>
                          <td>
                            <div className="cell-main">{i.name}</div>
                            <div className="cell-sub">
                              {i.code ?? ''} · {i.unit}
                            </div>
                          </td>
                          <td className="ta-right strong">
                            {i.qty}
                            {i.usable < i.qty ? (
                              <div className="cell-sub">{i.usable} usable</div>
                            ) : null}
                          </td>
                          <td className="ta-right">{i.reorderLevel}</td>
                          <td className="small">
                            {i.batches.map((b) => `${b.batchNo} (${String(b.qty)})`).join(', ') ||
                              '—'}
                          </td>
                          <td>{i.nearestExpiry ? formatDate(i.nearestExpiry) : '—'}</td>
                          <td>
                            <div className="shelf-flags">
                              {!i.active ? <Tag tone="neutral">Stopped</Tag> : null}
                              {i.out ? <Tag tone="danger">Out</Tag> : null}
                              {i.low ? <Tag tone="warning">Low</Tag> : null}
                              {i.expired ? (
                                <Tag tone="danger">Expired</Tag>
                              ) : i.expiring ? (
                                <Tag tone="warning">Expiring</Tag>
                              ) : null}
                            </div>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            ) : null;
          })
        )}
      </section>
    </>
  );
}
