/** The demo's avatarTone(): one of 8 fixed colours, always the same for a name (utils.js). */
export function avatarTone(name: string): string {
  let hash = 7;
  for (const ch of name) {
    hash = (Math.imul(hash, 31) + ch.charCodeAt(0)) >>> 0;
  }
  return `av-${String(hash % 8)}`;
}
