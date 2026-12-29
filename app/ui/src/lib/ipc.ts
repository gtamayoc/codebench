import { invoke } from '@tauri-apps/api/core';
import { t } from './i18n';

export interface Settings {
  language: string;
  editorFontSize: number;
  tabSize: number;
  wordWrap: boolean;
  extraJdkFolders: string[];
}

export interface Boot {
  version: string;
  language: string;
  texts: Record<string, string>;
  settings: Settings;
  lastMode: string;
  dataFallback: string | null;
}

/** Fallo de un comando: clave del texto que lo explica y su argumento. */
export interface Problem {
  key: string;
  arg: string;
}

export function isProblem(value: unknown): value is Problem {
  return typeof value === 'object' && value !== null && 'key' in value && 'arg' in value;
}

/** El texto que explica un fallo, venga de un comando o de la propia interfaz. */
export const failure = (error: unknown): string =>
  isProblem(error) ? t(error.key, error.arg) : error instanceof Error ? error.message : String(error);

export const call = <T = void>(command: string, args?: Record<string, unknown>): Promise<T> =>
  invoke<T>(command, args);
