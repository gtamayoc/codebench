export interface Prefs {
  explorer: boolean;
  notes: boolean;
  console: boolean;
  formatBar: boolean;
  showGenerated: boolean;
}

export interface Project {
  name: string;
  path: string;
  prefs: Prefs;
  lastFile: string | null;
  mainFile: string | null;
}

export type RunEvent =
  | { kind: 'compiling' }
  | { kind: 'running' }
  | { kind: 'stdout' | 'stderr'; text: string };

export interface RunResult {
  status: 'OK' | 'COMPILE_ERROR' | 'RUNTIME_ERROR' | 'TIMEOUT' | 'STOPPED' | 'NO_RUNTIME' | 'INTERNAL_ERROR';
  exitCode: number;
  millis: number;
  message: string;
  diagnostics: { line: number; message: string }[];
}

export const fileName = (path: string): string => path.slice(path.lastIndexOf('\\') + 1);

/** La ruta es `folder` o está dentro. */
export const isWithin = (path: string, folder: string): boolean =>
  path === folder || path.startsWith(`${folder}\\`);

export const moved = (path: string, from: string, to: string): string =>
  isWithin(path, from) ? to + path.slice(from.length) : path;
