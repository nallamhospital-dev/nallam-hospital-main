import { useQuery } from '@tanstack/react-query';
import { ArrowRightLeft, PackagePlus, Search } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router';
import { formatDate } from '@/shared/lib/format';
import { Badge } from '@/shared/ui/Badge';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import { fetchShelf, STORE_KEY, TYPE_LABEL, type ShelfItem } from '../api';

type Flag = '' | 'low' | 'out' | 'expiring';

/** Store Stock (demo store-stock.js): the store's own shelf in four sections with flags. */
export function StoreStockPage() {
  const query = useQuery({
    queryKey: [...STORE_KEY, 'shelf', 'CENTRAL_STORE'],
    queryFn: () => fetchShelf('CENTRAL_STORE'),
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
      <PageHeader
        subtitle="The Central Store's own shelf: what is in stock, what is low, and what is near expiry."
        actions={
          <>
            <Link className="btn btn-secondary" to="/transfers">
              <ArrowRightLeft aria-hidden="true" />
              Store → Pharmacy
            </Link>
            <Link className="btn btn-primary" to="/grn/new">
              <PackagePlus aria-hidden="true" />
              Receive Stock
            </Link>
          </>
        }
      />
      <section className="inv-zones" aria-label="Store stock overview">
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
        {!query.data ? (
          <Spinner dark />
        ) : (
          types.map((t) => {
            const list = rows.filter((i) => i.type === t);
            return list.length ? (
              <div key={t} className="mb-2">
                <h3 className="section-title">{TYPE_LABEL[t]}</h3>
                <div className="table-scroll">
                  <table className="table dense">
                    <thead>
                      <tr>
                        <th>Item</th>
                        <th className="ta-right">In store</th>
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
                          <td className="ta-right strong">{i.qty}</td>
                          <td className="ta-right">{i.reorderLevel}</td>
                          <td className="small">
                            {i.batches.map((b) => `${b.batchNo} (${String(b.qty)})`).join(', ') ||
                              '—'}
                          </td>
                          <td>{i.nearestExpiry ? formatDate(i.nearestExpiry) : '—'}</td>
                          <td>
                            {i.out ? <Badge tone="danger">Out</Badge> : null}
                            {i.low ? <Badge tone="warning">Low</Badge> : null}
                            {i.expired ? (
                              <Badge tone="danger">Expired</Badge>
                            ) : i.expiring ? (
                              <Badge tone="warning">Expiring</Badge>
                            ) : null}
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
