/* eslint-disable no-console -- this file is the one sanctioned door to the browser console (docs/ai/09) */

// debug/info only while developing; warn/error always. Never pass patient data here.
const verbose = import.meta.env.DEV;

export const logger = {
  debug: (message: string, ...details: unknown[]): void => {
    if (verbose) console.debug(message, ...details);
  },
  info: (message: string, ...details: unknown[]): void => {
    if (verbose) console.info(message, ...details);
  },
  warn: (message: string, ...details: unknown[]): void => {
    console.warn(message, ...details);
  },
  error: (message: string, ...details: unknown[]): void => {
    console.error(message, ...details);
  },
};
