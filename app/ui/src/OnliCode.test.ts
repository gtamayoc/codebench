import { clearMocks, mockIPC, mockWindows } from '@tauri-apps/api/mocks';
import { cleanup, fireEvent, render, screen } from '@testing-library/svelte';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { app } from './lib/app.svelte';
import { setTexts, t } from './lib/i18n';
import { runCloseGuards } from './lib/window';
import { handlers } from './mock/handlers';
import { MAIN } from './mock/onli';
import OnliCode from './screens/OnliCode.svelte';

const calls: [string, Record<string, unknown>][] = [];
const named = (command: string) => calls.filter(([name]) => name === command).map(([, args]) => args);

beforeEach(() => {
  const query = new URLSearchParams();
  setTexts((handlers.boot({}, query) as { texts: Record<string, string> }).texts);
  calls.length = 0;
  app.screen = 'onlicode';
  mockWindows('main');
  mockIPC((command, args) => {
    const given = (args ?? {}) as Record<string, unknown>;
    calls.push([command, given]);
    return handlers[command]?.(given, query) ?? null;
  });
});

afterEach(() => {
  cleanup();
  clearMocks();
});

async function openProject() {
  const view = render(OnliCode);
  (await screen.findByRole('button', { name: t('action.open') })).click();
  await vi.waitFor(() => expect(view.container.querySelector('.cm-content')?.textContent).toContain('class Main'));
  const content = view.container.querySelector<HTMLElement>('.cm-content')!;
  const type = () => fireEvent.keyDown(content, { key: 'Tab', keyCode: 9 });
  return { ...view, content, type };
}

test('abre Main.java y guarda solo lo editado, a los 700 ms', async () => {
  const { type } = await openProject();
  expect(named('save_file')).toEqual([]);
  await type();
  await vi.waitFor(() => expect(named('save_file')).toHaveLength(1), { timeout: 2000 });
  expect(named('save_file')[0].content).toBe(`    ${MAIN}`);
  await vi.waitFor(() => expect(document.body.textContent).toContain(t('onlicode.saved')));
});

test('ejecutar guarda antes y muestra la salida con su enlace', async () => {
  const { type } = await openProject();
  await type();
  await fireEvent.keyDown(window, { key: 'Enter', ctrlKey: true });
  await vi.waitFor(() => expect(screen.getByRole('log').textContent).toContain('Total: 6'));
  const order = calls.map(([name]) => name).filter((name) => name === 'save_file' || name === 'run_file');
  expect(order).toEqual(['save_file', 'run_file']);
  expect(screen.getByRole('button', { name: 'Main.java:9' })).toBeTruthy();
  expect(screen.getByRole('log').textContent).toContain(t('onlicode.runtimeError', '1'));
});

test('cerrar el proyecto guarda, recuerda los paneles y vuelve a la lista', async () => {
  const { type } = await openProject();
  await type();
  expect(await runCloseGuards()).toBe(false);
  expect(named('save_file')).toHaveLength(1);
  expect(named('save_project_state').at(-1)?.prefs).toMatchObject({ explorer: true, console: true });
  expect(await screen.findByRole('dialog', { name: t('onlicode.recentProjects') })).toBeTruthy();
});

test('ocultar el explorador no pliega sus carpetas', async () => {
  await openProject();
  const folder = () => screen.getByRole('treeitem', { name: /util/ });
  await fireEvent.click(folder());
  expect(folder().getAttribute('aria-expanded')).toBe('true');
  await fireEvent.keyDown(window, { key: 'b', ctrlKey: true });
  await fireEvent.keyDown(window, { key: 'b', ctrlKey: true });
  expect(folder().getAttribute('aria-expanded')).toBe('true');
});

test('reabrir un proyecto no enseña las notas que se dejaron ocultas', async () => {
  const original = handlers.open_project;
  const openFile = handlers.open_file;
  handlers.open_project = (args, query) => ({ ...(original(args, query) as object), lastFile: 'C:\\demo\\notes.md' });
  handlers.open_file = (args, query) =>
    String(args.path).endsWith('notes.md') ? { isNote: true, content: '' } : openFile(args, query);
  try {
    await openProject();
    expect(named('read_note')).toEqual([]);
    expect(named('save_project_state').filter((args) => (args.prefs as { notes: boolean }).notes)).toEqual([]);
  } finally {
    handlers.open_project = original;
    handlers.open_file = openFile;
  }
});
