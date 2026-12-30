import { Building2, FlaskConical, MapPin, Monitor, Network, ShieldCheck } from 'lucide-react';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { Tabs, type TabLink } from '@/shared/ui/Tabs';

/** Settings sections as tabs; the network list shows only to those allowed to change it. */
export function SettingsTabs() {
  const me = useCurrentUser().data;
  const items: TabLink[] = [];
  if (hasPermission(me, 'settings.manage')) {
    items.push({ to: '/settings', label: 'Hospital', icon: Building2 });
    items.push({ to: '/settings/security', label: 'Security', icon: ShieldCheck });
    items.push({ to: '/settings/lab', label: 'Lab rules', icon: FlaskConical });
    items.push({ to: '/settings/stock-places', label: 'Stock places', icon: MapPin });
  }
  if (hasPermission(me, 'network.manage')) {
    items.push({ to: '/settings/network', label: 'Network access', icon: Network });
    items.push({ to: '/settings/workstations', label: 'Workstations', icon: Monitor });
  }
  return items.length > 1 ? <Tabs items={items} label="Settings" /> : null;
}
