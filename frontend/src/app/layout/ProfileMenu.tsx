import { useMutation, useQueryClient } from '@tanstack/react-query';
import { ChevronDown, LifeBuoy, LogOut, Settings, UserRound } from 'lucide-react';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { logout, type Me } from '@/shared/api/auth';
import { forgetUserOnRequest } from '@/shared/hooks/signOut';
import { hasPermission } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { initials } from '@/shared/lib/initials';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { usePopover } from './usePopover';

/** The demo's profile button and menu in the top bar, with the "Sign out?" check. */
export function ProfileMenu({ me }: { me: Me }) {
  const { open, setOpen, wrapRef } = usePopover();
  const [confirming, setConfirming] = useState(false);
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const toast = useToast();

  const signOut = useMutation({
    mutationFn: logout,
    onSettled: () => {
      forgetUserOnRequest(queryClient);
      toast('You have been signed out.', 'info');
      void navigate('/login', { replace: true });
    },
  });

  const close = () => {
    setOpen(false);
  };

  return (
    <div className="pop-wrap" ref={wrapRef}>
      <button
        type="button"
        className="profile-btn"
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => {
          setOpen(!open);
        }}
      >
        <span className="avatar" aria-hidden="true">
          {initials(me.fullName)}
        </span>
        <span className="pb-txt">
          <strong>{me.fullName}</strong>
          <small>{me.role.name}</small>
        </span>
        <ChevronDown aria-hidden="true" />
      </button>
      {open ? (
        <div className="popover profile-pop" role="menu">
          <div className="pp-head">
            <span className="avatar avatar-lg" aria-hidden="true">
              {initials(me.fullName)}
            </span>
            <div>
              <strong>{me.fullName}</strong>
              {me.designation ? <div className="muted small">{me.designation}</div> : null}
              <span className="role-pill">{me.role.name}</span>
            </div>
          </div>
          <Link className="pp-item" role="menuitem" to="/profile" onClick={close}>
            <UserRound aria-hidden="true" />
            My profile
          </Link>
          {hasPermission(me, 'settings.manage') ? (
            <Link className="pp-item" role="menuitem" to="/settings" onClick={close}>
              <Settings aria-hidden="true" />
              Settings
            </Link>
          ) : null}
          <Link className="pp-item" role="menuitem" to="/help" onClick={close}>
            <LifeBuoy aria-hidden="true" />
            Help &amp; Support
          </Link>
          <button
            type="button"
            className="pp-item danger"
            role="menuitem"
            onClick={() => {
              close();
              setConfirming(true);
            }}
          >
            <LogOut aria-hidden="true" />
            Sign out
          </button>
        </div>
      ) : null}
      {confirming ? (
        <ConfirmDialog
          title="Sign out?"
          message="You will be returned to the login screen."
          confirmLabel="Sign out"
          icon={LogOut}
          busy={signOut.isPending}
          onConfirm={() => {
            signOut.mutate();
          }}
          onCancel={() => {
            setConfirming(false);
          }}
        />
      ) : null}
    </div>
  );
}
