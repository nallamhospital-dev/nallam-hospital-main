import { KeyRound, ShieldCheck, Smartphone } from 'lucide-react';
import { Link } from 'react-router';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { avatarTone } from '@/shared/lib/avatarTone';
import { formatDateTime } from '@/shared/lib/format';
import { initials } from '@/shared/lib/initials';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Card } from '@/shared/ui/Card';
import { RecentActivityCard } from '../components/RecentActivityCard';

/** My Profile (demo settings.js renderProfile) plus the own-account actions of 01-platform §3. */
export function ProfilePage() {
  const me = useCurrentUser().data;
  if (!me) return null;
  return (
    <div className="grid grid-1-2">
      <section className="card">
        <div className="card-body profile-card">
          <span className={`avatar profile-avatar ${avatarTone(me.fullName)}`} aria-hidden="true">
            {initials(me.fullName)}
          </span>
          <h2 className="mt-2">{me.fullName}</h2>
          {me.designation ? <p className="muted">{me.designation}</p> : null}
          <span className="role-pill">{me.role.name}</span>
          <div className="divider" />
          <dl className="dl">
            <div>
              <dt>Username</dt>
              <dd className="mono">{me.username}</dd>
            </div>
            <div>
              <dt>Last sign-in</dt>
              <dd>
                {me.previousSignIn
                  ? `${formatDateTime(me.previousSignIn.at)} · ${me.previousSignIn.ip}`
                  : 'This is your first sign-in'}
              </dd>
            </div>
          </dl>
          <Alert tone="info">
            If the last sign-in above was not you, change your password now and tell the hospital
            administrator.
          </Alert>
        </div>
      </section>
      <div>
        <Card title="Sign-in and security">
          <div className="profile-actions">
            <Link className="btn btn-secondary" to="/profile/password">
              <KeyRound aria-hidden="true" />
              Change password
            </Link>
            {!me.twoStepAvailable ? null : me.twoStepEnabled ? (
              <Badge tone="success">Two-step sign-in is on</Badge>
            ) : (
              <Link className="btn btn-secondary" to="/profile/two-step">
                <Smartphone aria-hidden="true" />
                Set up two-step sign-in
              </Link>
            )}
          </div>
        </Card>
        <Card title={`Role: ${me.role.name}`} className="mt-2">
          <p className="muted mb-2">
            <ShieldCheck className="ic-inline" aria-hidden="true" /> {me.permissions.length}{' '}
            responsibilities, given by the hospital administrator.
          </p>
          <div className="row">
            {me.permissions.map((p) => (
              <span className="tag tag-info" key={p}>
                {p}
              </span>
            ))}
          </div>
        </Card>
        <RecentActivityCard />
      </div>
    </div>
  );
}
