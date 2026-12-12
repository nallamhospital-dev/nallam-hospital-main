import { Link } from 'react-router';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useBranding } from '@/shared/hooks/useBranding';
import { Card } from '@/shared/ui/Card';

// Only facts that hold today: each module adds its own guide and questions when it is built.
const FAQS: readonly (readonly [string, string])[] = [
  [
    'I forgot my password.',
    'Ask the hospital administrator. They set a temporary password, and you choose your own at the next sign-in.',
  ],
  [
    'My account says it is locked.',
    'After 5 wrong passwords the account locks for 15 minutes, longer if it happens again. Wait, or ask the administrator to unlock it.',
  ],
  [
    'Why was I signed out?',
    'For safety the system signs you out after a period without use, and 12 hours after sign-in. Signing in on another computer also ends the first session.',
  ],
  [
    'I cannot see a screen I need.',
    'The menu shows only the screens your role can open. Ask the administrator to give your role that responsibility.',
  ],
  [
    'I lost the phone I use for two-step sign-in.',
    'Use one of your recovery codes to sign in, then ask the administrator to reset two-step sign-in so you can set up the new phone.',
  ],
];

/** Help & Support (demo help.js): how to get around, and the common sign-in questions. */
export function HelpPage() {
  const hospital = useBranding();
  const me = useCurrentUser().data;
  return (
    <>
      <div className="callout mb-2">
        <div className="grow">
          <h2>Help for {me?.role.name ?? 'staff'}</h2>
          <p className="small">How to find your way around {hospital.name}'s system.</p>
        </div>
      </div>
      <Card title="Your daily workflow">
        <ol className="help-steps">
          <li>
            Start from <Link to="/home">Home</Link> — it shows the work you can start today.
          </li>
          <li>Use the menu on the left; you only see the screens your role can open.</li>
          <li>
            Keep your account safe from <Link to="/profile">My profile</Link>: change your password
            and set up two-step sign-in there.
          </li>
          <li>Sign out when you leave the counter. Never share your account.</li>
        </ol>
      </Card>
      <Card title="Frequently asked questions" className="mt-2">
        {FAQS.map(([q, a]) => (
          <details className="faq" key={q}>
            <summary>{q}</summary>
            <p>{a}</p>
          </details>
        ))}
      </Card>
    </>
  );
}
