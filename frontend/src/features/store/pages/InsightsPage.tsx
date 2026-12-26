import { useQuery } from '@tanstack/react-query';
import { formatRupees } from '@/shared/lib/format';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import { fetchInsights, STORE_KEY, TYPE_LABEL } from '../api';

/** Stock Insights: what the store holds in money, what moves and what sits (values at purchase rate). */
export function InsightsPage() {
  const query = useQuery({ queryKey: [...STORE_KEY, 'insights'], queryFn: fetchInsights });
  const r = query.data;
  if (!r) return <Spinner dark />;
  return (
    <>
      <PageHeader subtitle="Store stock in money (purchase rate), what moves fastest in the last 30 days, and what has not moved in 90." />
      <section className="inv-zones" aria-label="Stock value">
        <ZoneCard
          icon="store"
          tone="navy"
          label="Stock Value"
          value={formatRupees(r.stockValue)}
          sub="At purchase rate"
        />
        {r.byType.map((t) => (
          <ZoneCard
            key={t.key}
            icon="catalog"
            tone="teal"
            label={TYPE_LABEL[t.key] ?? t.key}
            value={formatRupees(t.value)}
            sub={`${String(t.batches)} ${t.batches === 1 ? 'batch' : 'batches'}`}
          />
        ))}
        <ZoneCard
          icon="alerts"
          tone="warn"
          label="Expiring in 90 days"
          value={formatRupees(r.expiringValue)}
          sub={`Expired: ${formatRupees(r.expiredValue)}`}
        />
      </section>
      <div className="grid grid-2">
        {(
          [
            ['Fast moving (30 days)', r.fastMoving, true],
            ['Not moving (90 days)', r.notMoving, false],
          ] as const
        ).map(([title, list, showOut]) => (
          <section className="card" key={title}>
            <header className="card-head">
              <h2>{title}</h2>
            </header>
            <div className="card-body">
              <table className="table dense">
                <thead>
                  <tr>
                    <th>Item</th>
                    {showOut ? <th className="ta-right">Out</th> : null}
                    <th className="ta-right">In store</th>
                  </tr>
                </thead>
                <tbody>
                  {list.length ? (
                    list.map((m) => (
                      <tr key={m.itemId}>
                        <td>
                          {m.name}
                          <div className="cell-sub">{m.unit}</div>
                        </td>
                        {showOut ? <td className="ta-right">{m.out30}</td> : null}
                        <td className="ta-right">{m.inStore}</td>
                      </tr>
                    ))
                  ) : (
                    <tr>
                      <td colSpan={3} className="muted">
                        Nothing to show
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </section>
        ))}
      </div>
    </>
  );
}
