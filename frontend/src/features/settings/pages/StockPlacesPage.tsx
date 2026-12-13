import { useQuery } from '@tanstack/react-query';
import { Users } from 'lucide-react';
import { useState } from 'react';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Card } from '@/shared/ui/Card';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchStockPlaces, STOCK_PLACES_KEY } from '../api';
import { PlaceStaffModal } from '../components/PlaceStaffModal';
import { SettingsTabs } from '../components/SettingsTabs';
import { messageOf } from '../errors';

/**
 * Settings → Stock places: the fixed places of K01 §5 (docs/modules/03-masters.md) and who works at
 * each one (D-047).
 */
export function StockPlacesPage() {
  const query = useQuery({
    queryKey: STOCK_PLACES_KEY,
    queryFn: ({ signal }) => fetchStockPlaces(signal),
  });
  const [staff, setStaff] = useState<{ id: number; name: string } | null>(null);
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
                  <th />
                </tr>
              </thead>
              <tbody>
                {query.data.map((l) => (
                  <tr key={l.id}>
                    <td className="mono">{l.code}</td>
                    <td>{l.name}</td>
                    <td>{l.type}</td>
                    <td className="muted">{l.note ?? ''}</td>
                    <td className="ta-right">
                      {['WARD', 'DEPT'].includes(l.type) ? (
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() => {
                            setStaff({ id: l.id, name: l.name });
                          }}
                        >
                          <Users aria-hidden="true" />
                          Staff
                        </Button>
                      ) : null}
                    </td>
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
      {staff ? (
        <PlaceStaffModal
          place={staff}
          onClose={() => {
            setStaff(null);
          }}
        />
      ) : null}
    </>
  );
}
