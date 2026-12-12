import { ShieldCheck, Users } from 'lucide-react';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { Tabs, type TabLink } from '@/shared/ui/Tabs';

/** Users and Roles are two tabs of one screen; each shows only to those allowed to open it. */
export function UserAccountsTabs() {
  const me = useCurrentUser().data;
  const items: TabLink[] = [];
  if (hasPermission(me, 'users.manage')) items.push({ to: '/users', label: 'Users', icon: Users });
  if (hasPermission(me, 'roles.manage'))
    items.push({ to: '/users/roles', label: 'Roles & responsibilities', icon: ShieldCheck });
  return items.length > 1 ? <Tabs items={items} label="User accounts" /> : null;
}
