import { useQuery } from '@tanstack/react-query';
import { Alert } from '@/shared/ui/Alert';
import { Card } from '@/shared/ui/Card';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchStockPlaces, STOCK_PLACES_KEY } from '../api';
import { SettingsTabs } from '../components/SettingsTabs';
import { messageOf } from '../errors';

/** Settings → Stock places: the fixed places of K01 §5 (read-only, docs/modules/03-masters.md). */
export function StockPlacesPage() {
  const query = useQuery({
    queryKey: STOCK_PLACES_KEY,
    queryFn: ({ signal }) => fetchStockPlaces(signal),
  });
  return (
    <>
      <PageHeader subtitle="Where stock can be. Only the Central Store receives stock from suppliers." />
      <SettingsTabs />
      <Card title="Stock places" flush>
        {query.data ? (
          <div className="table-scroll">
            <table className="table dense">
              <thead>
                <tr>
                  <th>Code</th>
                  <th>Place</th>
                  <th>Kind</th>
                  <th>Note</th>
                </tr>
              </thead>
              <tbody>
                {query.data.map((l) => (
                  <tr key={l.id}>
                    <td className="mono">{l.code}</td>
                    <td>{l.name}</td>
                    <td>{l.type}</td>
                    <td className="muted">{l.note ?? ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : query.isError ? (
          <Alert tone="danger">{messageOf(query.error)}</Alert>
        ) : (
          <Spinner dark />
        )}
      </Card>
    </>
  );
}
