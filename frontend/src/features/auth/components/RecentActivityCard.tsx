import { useQuery } from '@tanstack/react-query';
import { apiFetch } from '@/shared/api/http';
import { formatDateTime } from '@/shared/lib/format';
import { Card } from '@/shared/ui/Card';

interface Activity {
  at: string;
  action: string;
  ip: string | null;
  workstation: string | null;
}

function label(action: string): string {
  const words = action.toLowerCase().replace(/_/g, ' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}

/** The demo's "My Recent Activity": the signed-in person's own last audit entries. */
export function RecentActivityCard() {
  const { data } = useQuery({
    queryKey: ['me', 'activity'],
    queryFn: ({ signal }) => apiFetch<Activity[]>('/api/v1/auth/me/activity', { signal }),
  });
  return (
    <Card title="My Recent Activity" className="mt-2">
      {data?.length ? (
        <ul className="list-plain">
          {data.map((a) => (
            <li className="list-row" key={`${a.at}-${a.action}`}>
              <div>
                <strong>{label(a.action)}</strong>
                <div className="cell-sub">
                  {[a.ip ? `IP ${a.ip}` : null, a.workstation].filter(Boolean).join(' · ')}
                </div>
              </div>
              <span className="tiny muted">{formatDateTime(a.at)}</span>
            </li>
          ))}
        </ul>
      ) : (
        <p className="muted">No recorded activity yet.</p>
      )}
    </Card>
  );
}
