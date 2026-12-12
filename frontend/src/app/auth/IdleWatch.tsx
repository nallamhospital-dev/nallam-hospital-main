import { useQueryClient } from '@tanstack/react-query';
import { Clock } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { fetchMe, logout } from '@/shared/api/auth';
import { forgetUser, handleSignedOut, IDLE_SIGN_OUT_MESSAGE } from '@/shared/hooks/signOut';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';

const ACTIVITY_EVENTS = ['pointerdown', 'keydown', 'wheel', 'touchstart'] as const;
const CHECK_EVERY_MS = 5_000;
/** An active user who makes no server call still keeps the server session alive. */
const KEEP_ALIVE_AFTER_MS = 5 * 60_000;

/**
 * Warns one minute before the idle limit and signs out at it (01-platform §4.2). The server ends
 * the session on its own anyway; this only keeps the screen honest on a shared counter PC.
 */
export function IdleWatch({ idleMinutes }: { idleMinutes: number }) {
  const queryClient = useQueryClient();
  const lastActivity = useRef(0);
  const lastServerTouch = useRef(0);
  const warningRef = useRef(false);
  const [secondsLeft, setSecondsLeft] = useState<number | null>(null);

  useEffect(() => {
    const idleMs = idleMinutes * 60_000;
    const warnMs = idleMs - 60_000;
    lastActivity.current = Date.now();
    lastServerTouch.current = Date.now();

    const touchServer = () => {
      lastServerTouch.current = Date.now();
      fetchMe().catch((error: unknown) => {
        handleSignedOut(error, queryClient);
      });
    };

    const onActivity = () => {
      if (warningRef.current) return;
      lastActivity.current = Date.now();
      if (Date.now() - lastServerTouch.current > KEEP_ALIVE_AFTER_MS) touchServer();
    };

    const tick = () => {
      const idle = Date.now() - lastActivity.current;
      if (idle >= idleMs) {
        window.clearInterval(timer);
        logout()
          .catch(() => undefined)
          .finally(() => {
            forgetUser(queryClient, IDLE_SIGN_OUT_MESSAGE);
          });
      } else if (idle >= warnMs) {
        warningRef.current = true;
        setSecondsLeft(Math.ceil((idleMs - idle) / 1000));
      }
    };

    for (const name of ACTIVITY_EVENTS) {
      window.addEventListener(name, onActivity, { passive: true });
    }
    const timer = window.setInterval(tick, CHECK_EVERY_MS);
    return () => {
      window.clearInterval(timer);
      for (const name of ACTIVITY_EVENTS) window.removeEventListener(name, onActivity);
    };
  }, [idleMinutes, queryClient]);

  if (secondsLeft === null) return null;

  const stay = () => {
    warningRef.current = false;
    lastActivity.current = Date.now();
    lastServerTouch.current = Date.now();
    setSecondsLeft(null);
    fetchMe().catch((error: unknown) => {
      handleSignedOut(error, queryClient);
    });
  };

  return (
    <Modal
      title="Are you still there?"
      size="sm"
      onClose={stay}
      footer={
        <Button variant="primary" onClick={stay}>
          Stay signed in
        </Button>
      }
    >
      <div className="confirm">
        <div className="confirm-ic">
          <Clock aria-hidden="true" />
        </div>
        <div className="confirm-msg" role="timer" aria-live="polite">
          For safety you will be signed out in about {secondsLeft} seconds because nothing has been
          done on this screen for a while.
        </div>
      </div>
    </Modal>
  );
}
