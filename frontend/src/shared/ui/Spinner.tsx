export function Spinner({ dark = false }: { dark?: boolean }) {
  return <span className={dark ? 'spinner spinner-dark' : 'spinner'} aria-hidden="true" />;
}
