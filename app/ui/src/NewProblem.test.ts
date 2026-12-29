import { clearMocks, mockIPC } from '@tauri-apps/api/mocks';
import { cleanup, fireEvent, render, screen } from '@testing-library/svelte';
import { afterEach, expect, test, vi } from 'vitest';
import DialogHost from './components/DialogHost.svelte';
import { dialogs } from './lib/dialogs.svelte';
import { setTexts, t } from './lib/i18n';
import { handlers } from './mock/handlers';
import { SESSION } from './mock/leet';
import NewProblem from './screens/leet/NewProblem.svelte';

afterEach(() => {
  cleanup();
  clearMocks();
  dialogs.open = [];
});

test('una descarga lenta no pisa lo escrito mientras tanto', async () => {
  const query = new URLSearchParams();
  setTexts((handlers.boot({}, query) as { texts: Record<string, string> }).texts);
  let arrive: (json: string) => void = () => {};
  mockIPC((command, args) => {
    if (command === 'leetcode_link') return null;
    if (command === 'fetch_problem') return new Promise<string>((resolve) => (arrive = resolve));
    return handlers[command]?.((args ?? {}) as Record<string, unknown>, query) ?? null;
  });
  render(NewProblem, { oncreate: () => {}, oncancel: () => {} });
  const title = await screen.findByLabelText<HTMLInputElement>(t('leet.title'));
  await fireEvent.input(screen.getByPlaceholderText('https://'), { target: { value: 'https://x.test/p' } });
  await fireEvent.click(screen.getByText(t('leet.url')));
  await vi.waitFor(() => expect(document.body.textContent).toContain(t('leet.loading')));
  await fireEvent.input(title, { target: { value: 'Mi problema' } });
  arrive(JSON.stringify(SESSION));
  await new Promise((done) => setTimeout(done, 20));
  expect(title.value).toBe('Mi problema');
  expect(document.body.textContent).toContain(t('leet.fetchCancelled'));
});

test('si no se pueden leer los casos juez de la ficha, se dice', async () => {
  const query = new URLSearchParams();
  setTexts((handlers.boot({}, query) as { texts: Record<string, string> }).texts);
  mockIPC((command, args) => {
    if (command === 'judge_info') throw { key: 'error.message', arg: 'Dato no legible' };
    return handlers[command]?.((args ?? {}) as Record<string, unknown>, query) ?? null;
  });
  render(NewProblem, { oncreate: () => {}, oncancel: () => {} });
  await vi.waitFor(() => expect(document.body.textContent).toContain('Dato no legible'));
});

/** Abre desde un archivo una ficha con estos casos y devuelve el título del borrador. */
async function openFile(cases: typeof SESSION.cases) {
  const query = new URLSearchParams();
  setTexts((handlers.boot({}, query) as { texts: Record<string, string> }).texts);
  mockIPC((command, args) => {
    if (command === 'import_problem') return JSON.stringify({ ...SESSION, name: 'Ficha ajena', cases });
    return handlers[command]?.((args ?? {}) as Record<string, unknown>, query) ?? null;
  });
  render(DialogHost);
  render(NewProblem, { oncreate: () => {}, oncancel: () => {} });
  const title = await screen.findByLabelText<HTMLInputElement>(t('leet.title'));
  await fireEvent.click(screen.getByText(t('leet.file')));
  return title;
}

const CODE = 'new int[]{Runtime.getRuntime().availableProcessors()}, 9';
const WITH_CODE = [SESSION.cases[0], { ...SESSION.cases[1], input: CODE, data: false }];

test('una ficha con código enseña el código y no se carga si se cancela', async () => {
  const title = await openFile(WITH_CODE);
  const cancel = await vi.waitFor(() => {
    expect(document.body.textContent).toContain(t('leet.codeTitle'));
    return document.activeElement as HTMLButtonElement;
  });
  expect(document.querySelector('pre')?.textContent).toContain(CODE);
  // Solo el ejemplo que es código, y el foco en «Cancelar».
  expect(document.querySelector('pre')?.textContent).not.toContain(SESSION.cases[0].input);
  expect(cancel.textContent?.trim()).toBe(t('action.cancel'));
  await fireEvent.click(cancel);
  await vi.waitFor(() => expect(document.body.textContent).toContain(t('leet.fetchCancelled')));
  expect(title.value).toBe('');
});

test('una ficha con código se carga si se acepta', async () => {
  const title = await openFile(WITH_CODE);
  await fireEvent.click(await screen.findByText(t('leet.codeAccept')));
  await vi.waitFor(() => expect(title.value).toBe('Ficha ajena'));
});

test('una ficha solo con datos se carga sin preguntar', async () => {
  const title = await openFile(SESSION.cases);
  await vi.waitFor(() => expect(title.value).toBe('Ficha ajena'));
  expect(dialogs.open).toEqual([]);
});
