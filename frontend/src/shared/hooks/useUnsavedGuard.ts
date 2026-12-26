import { useEffect, useRef } from 'react';
import { useBlocker, type Blocker } from 'react-router';

export interface UnsavedGuard {
  blocker: Blocker;
  /** Call right before leaving on purpose, for example after a successful save. */
  release: () => void;
}

/** Holds the page while typed work is not saved; show the question with <LeaveDialog />. */
export function useUnsavedGuard(dirty: boolean): UnsavedGuard {
  const released = useRef(false);
  const blocker = useBlocker(
    ({ currentLocation, nextLocation }) =>
      dirty &&
      !released.current &&
      nextLocation.pathname !== currentLocation.pathname &&
      // An ended session must always reach the sign-in page.
      nextLocation.pathname !== '/login',
  );
  useEffect(() => {
    if (!dirty) return;
    const ask = (e: BeforeUnloadEvent) => {
      if (!released.current) e.preventDefault();
    };
    window.addEventListener('beforeunload', ask);
    return () => {
      window.removeEventListener('beforeunload', ask);
    };
  }, [dirty]);
  return {
    blocker,
    release: () => {
      released.current = true;
    },
  };
}
