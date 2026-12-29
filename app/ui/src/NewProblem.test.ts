import { clearMocks, mockIPC } from '@tauri-apps/api/mocks';
import { cleanup, fireEvent, render, screen } from '@testing-library/svelte';
import { afterEach, expect, test, vi } from 'vitest';
import { setTexts, t } from './lib/i18n';
import { handlers } from './mock/handlers';
import { SESSION } from './mock/leet';
import NewProblem from './screens/leet/NewProblem.svelte';

afterEach(() => {
  cleanup();
  clearMocks();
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
