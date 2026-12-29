import { useQuery } from '@tanstack/react-query';
import { Hourglass } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchLabDisplay, LAB_DESK_KEY } from '../desk';

const clockText = () =>
  new Date().toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' });

const toggleFullScreen = () => {
  if (document.fullscreenElement) void document.exitFullscreen();
  else void document.documentElement.requestFullscreen().catch(() => undefined);
};

/**
 * The waiting-room token screen (demo labdesk.js renderDisplay, K11 §6): today's cleared counter
 * tokens only — no names, no casualty. Redraws every 30 s; the clock every 5 s; F = full screen.
 * A new token remounts the "Now calling" box, so its flash plays again.
 */
export function LabDisplayPage() {
  const [clock, setClock] = useState(clockText);
  const board = useQuery({
    queryKey: [...LAB_DESK_KEY, 'display'],
    queryFn: ({ signal }) => fetchLabDisplay(signal),
    refetchInterval: 30_000,
  });
  useEffect(() => {
    const tick = window.setInterval(() => {
      setClock(clockText());
    }, 5_000);
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'f' || e.key === 'F') toggleFullScreen();
    };
    document.addEventListener('keydown', onKey);
    return () => {
      window.clearInterval(tick);
      document.removeEventListener('keydown', onKey);
    };
  }, []);

  const d = board.data;
  if (!d) return <Spinner dark />;
  const waiting = d.next.length + d.more;
  return (
    <div className="tb2">
      <header className="tb2-head">
        <div className="tb2-brand">
          <b>Nallam Hospital</b>
          <span>Laboratory · Sample collection</span>
        </div>
        <div className="tb2-clock">{clock}</div>
        <button type="button" className="tb2-fs" onClick={toggleFullScreen} title="Full screen (F)">
          ⛶ Full screen
        </button>
      </header>
      <main className="tb2-main">
        <section
          key={d.nowCalling ?? 'idle'}
          className={`tb2-now ${d.nowCalling ? 'flash' : 'idle'}`}
        >
          <span className="tb2-label">Now calling</span>
          {d.nowCalling ? (
            <>
              <strong className="tb2-token">{d.nowCalling}</strong>
              <p>
                Please come to the <b>sample collection room</b>
              </p>
            </>
          ) : (
            <>
              <Hourglass className="tb2-idle" aria-hidden />
              <p>
                {waiting
                  ? 'Please wait — your token will be called here'
                  : 'No one is waiting right now'}
              </p>
            </>
          )}
          {d.alsoCalled.length ? (
            <div className="tb2-also">
              <span>Also called</span>
              {d.alsoCalled.map((t) => (
                <b key={t}>{t}</b>
              ))}
            </div>
          ) : null}
        </section>
        <section className="tb2-next">
          <span className="tb2-label">
            Next in line <em>{waiting}</em>
          </span>
          <div className="tb2-list">
            {d.next.length ? (
              d.next.map((t) => (
                <b key={t.token} className={t.priority !== 'ROUTINE' ? 'pri' : ''}>
                  {t.token}
                  {t.priority !== 'ROUTINE' ? <small>Priority</small> : null}
                </b>
              ))
            ) : (
              <p className="tb2-empty">No tokens waiting</p>
            )}
            {d.more > 0 ? (
              <b className="more">
                +{d.more}
                <small>more</small>
              </b>
            ) : null}
          </div>
        </section>
      </main>
      <footer className="tb2-foot">
        Keep your bill with the SID number ready · Reports can be received on WhatsApp
      </footer>
    </div>
  );
}
