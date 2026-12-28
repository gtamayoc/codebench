import { call, type Boot, type Settings } from './ipc';

export type Screen = 'launcher' | 'onlicode' | 'leet';

export const app = $state<{
  screen: Screen;
  lastMode: string;
  settings: Settings;
}>({
  screen: 'launcher',
  lastMode: 'leet',
  settings: { language: 'es', editorFontSize: 13, tabSize: 4, wordWrap: false, extraJdkFolders: [] },
});

export function start(boot: Boot): void {
  app.lastMode = boot.lastMode;
  app.settings = boot.settings;
}

/** Cambia de pantalla y ajusta antes la ventana a su tamaño. */
export async function go(screen: Screen): Promise<void> {
  await call('window_layout', { screen });
  app.screen = screen;
}
