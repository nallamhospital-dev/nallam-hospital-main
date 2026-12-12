import { code128Modules } from '@/shared/lib/code128';

/** The demo's barcodeSVG(): crisp black bars that scale to their box. */
export function Barcode({ text, height = 40 }: { text: string; height?: number }) {
  const quiet = 10;
  const bars: { x: number; w: number }[] = [];
  let x = quiet;
  code128Modules(text).forEach((n, i) => {
    if (i % 2 === 0) bars.push({ x, w: n });
    x += n;
  });
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox={`0 0 ${String(x + quiet)} ${String(height)}`}
      preserveAspectRatio="none"
      className="barcode-svg"
      role="img"
      aria-label={`Barcode ${text}`}
    >
      <g fill="#000">
        {bars.map((b) => (
          <rect key={b.x} x={b.x} y={0} width={b.w} height={height} />
        ))}
      </g>
    </svg>
  );
}
