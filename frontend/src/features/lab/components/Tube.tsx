import { CONTAINER, type Container } from '../api';

/** The small tube with the colour of its cap, as the lab knows it. */
export function Tube({ container }: { container: Container }) {
  return (
    <span className={`lx-tube tc-${container.toLowerCase()}`} title={CONTAINER[container].name}>
      <b />
      <i />
    </span>
  );
}
