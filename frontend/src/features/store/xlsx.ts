const BROKEN =
  'This Excel file could not be read. Open it, save it again as .xlsx or CSV, and retry.';
// A small file can unpack to something huge; no supplier bill comes near this.
const MAX_UNPACKED = 30 * 1024 * 1024;

async function inflate(bytes: Uint8Array<ArrayBuffer>): Promise<string> {
  const reader = new Blob([bytes])
    .stream()
    .pipeThrough(new DecompressionStream('deflate-raw'))
    .getReader();
  const decoder = new TextDecoder();
  let out = '';
  let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) return out + decoder.decode();
    size += value.byteLength;
    if (size > MAX_UNPACKED) {
      await reader.cancel();
      throw new Error(BROKEN);
    }
    out += decoder.decode(value, { stream: true });
  }
}

/** The named text files inside the zip that an .xlsx is. */
function unzip(buf: ArrayBuffer) {
  const view = new DataView(buf);
  const name = new TextDecoder();
  let end = buf.byteLength - 22;
  while (end >= 0 && view.getUint32(end, true) !== 0x06054b50) end--;
  if (end < 0) throw new Error(BROKEN);
  const files = new Map<string, { packed: boolean; size: number; at: number }>();
  let p = view.getUint32(end + 16, true);
  for (let i = view.getUint16(end + 10, true); i > 0; i--) {
    if (view.getUint32(p, true) !== 0x02014b50) break;
    const nameLength = view.getUint16(p + 28, true);
    files.set(name.decode(new Uint8Array(buf, p + 46, nameLength)), {
      packed: view.getUint16(p + 10, true) !== 0,
      size: view.getUint32(p + 20, true),
      at: view.getUint32(p + 42, true),
    });
    p += 46 + nameLength + view.getUint16(p + 30, true) + view.getUint16(p + 32, true);
  }
  return {
    names: [...files.keys()],
    text: async (path: string): Promise<string | null> => {
      const f = files.get(path);
      if (!f) return null;
      const start = f.at + 30 + view.getUint16(f.at + 26, true) + view.getUint16(f.at + 28, true);
      const raw = new Uint8Array(buf, start, f.size);
      return f.packed ? inflate(raw) : name.decode(raw);
    },
  };
}

const column = (ref: string) =>
  Array.from(ref.replace(/\d+$/, '')).reduce((n, ch) => n * 26 + ch.charCodeAt(0) - 64, 0) - 1;

/** Reads the first sheet as text cells (demo grn-import.js), so no spreadsheet library is needed. */
export async function readXlsx(buf: ArrayBuffer): Promise<string[][]> {
  try {
    const zip = unzip(buf);
    const parse = (t: string) => new DOMParser().parseFromString(t, 'application/xml');
    const textOf = (el: Element) =>
      [...el.getElementsByTagName('t')].map((t) => t.textContent).join('');
    const strings = await zip.text('xl/sharedStrings.xml');
    const shared = strings ? [...parse(strings).getElementsByTagName('si')].map(textOf) : [];

    const book = await zip.text('xl/workbook.xml');
    const links = await zip.text('xl/_rels/workbook.xml.rels');
    const firstId = book && parse(book).getElementsByTagName('sheet')[0]?.getAttribute('r:id');
    const target =
      links &&
      [...parse(links).getElementsByTagName('Relationship')]
        .find((r) => r.getAttribute('Id') === firstId)
        ?.getAttribute('Target')
        ?.replace(/^\/?(xl\/)?/, 'xl/');
    const path = target ?? zip.names.find((n) => /^xl\/worksheets\/sheet\d+\.xml$/.test(n));
    const sheet = path ? await zip.text(path) : null;
    if (!sheet) throw new Error(BROKEN);

    const table: string[][] = [];
    for (const row of parse(sheet).getElementsByTagName('row')) {
      const cells: string[] = [];
      for (const c of row.getElementsByTagName('c')) {
        const type = c.getAttribute('t');
        const value = c.getElementsByTagName('v')[0]?.textContent ?? '';
        const ref = c.getAttribute('r');
        cells[ref ? column(ref) : cells.length] =
          type === 's' ? (shared[Number(value)] ?? '') : type === 'inlineStr' ? textOf(c) : value;
      }
      table.push(Array.from(cells, (v: string | undefined) => (v ?? '').trim()));
    }
    return table;
  } catch {
    throw new Error(BROKEN);
  }
}
