import { clearMocks, mockIPC } from '@tauri-apps/api/mocks';
import { cleanup, fireEvent, render, screen } from '@testing-library/svelte';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { dialogs } from './lib/dialogs.svelte';
import { setTexts, t } from './lib/i18n';
import { handlers } from './mock/handlers';
import { SESSION } from './mock/leet';
import JudgeDialog from './screens/leet/JudgeDialog.svelte';

const calls: [string, Record<string, unknown>][] = [];
const named = (command: string) => calls.filter(([name]) => name === command).map(([, args]) => args);
let query: URLSearchParams;
let replies: Record<string, (args: Record<string, unknown>, query: URLSearchParams) => unknown>;

beforeEach(() => {
  query = new URLSearchParams();
  replies = {};
  calls.length = 0;
  setTexts((handlers.boot({}, query) as { texts: Record<string, string> }).texts);
  mockIPC((command, args) => {
    const given = (args ?? {}) as Record<string, unknown>;
    calls.push([command, given]);
    return (replies[command] ?? handlers[command])?.(given, query) ?? null;
  });
});

afterEach(() => {
  cleanup();
  clearMocks();
  dialogs.open = [];
});

function open() {
  const events = { onchange: vi.fn(), onsignature: vi.fn(), onclose: vi.fn() };
  render(JudgeDialog, {
    session: JSON.stringify(SESSION),
    id: 'demo',
    language: 'JAVA',
    references: [
      { name: 'Editor actual', code: 'editor' },
      { name: 'v1', code: 'versión' },
    ],
    ...events,
  });
  return events;
}

/** El botón, cuando ya se puede usar o ha terminado de cargar el diálogo. */
const button = async (key: string) => {
  await vi.waitFor(() => expect(document.querySelector('[data-judge-summary], [data-autofocus]')).toBeTruthy());
  return screen.findByRole('button', { name: t(key), hidden: true });
};

test('propone los límites, marca los supuestos con texto y crea los casos', async () => {
  query.set('judge', 'none');
  const { onchange } = open();
  await screen.findByText(t('judge.none'));
  const create = await button('judge.build');
  expect(screen.getAllByText(t('judge.unconfirmed'))).toHaveLength(1);
  // Al tocar el valor supuesto, queda confirmado.
  await fireEvent.input(screen.getByLabelText(`nums: ${t('judge.value')}, ${t('gen.min')}`), { target: { value: '-5' } });
  expect(screen.queryByText(t('judge.unconfirmed'))).toBeNull();

  await fireEvent.click(create);
  await vi.waitFor(() => expect(onchange).toHaveBeenCalled());
  const [sent] = named('build_judge');
  expect(sent).toMatchObject({ count: 145, timeLimitMs: 2000, reference: { language: 'JAVA', code: 'editor' } });
  expect((sent.limits as { value: unknown }[])[0].value).toEqual({ min: -5, max: 1000 });
  expect(document.body.textContent).toContain(t('judge.created', '145'));
  expect(document.body.textContent).toContain(t('judge.discarded', '12'));
});

test('con un juez, usa su referencia y permite cambiar solo el límite de tiempo', async () => {
  open();
  await button('judge.rebuild');
  const time = screen.getByLabelText(new RegExp(t('judge.time')));
  await fireEvent.input(time, { target: { value: '100' } });
  expect(await button('judge.saveTime')).toHaveProperty('disabled', true);
  await fireEvent.input(time, { target: { value: '3000' } });
  await fireEvent.click(await button('judge.saveTime'));
  await vi.waitFor(() => expect(named('set_time_limit')).toEqual([{ id: 'demo', timeLimitMs: 3000 }]));
  expect(named('build_judge')).toEqual([]);

  await fireEvent.click(await button('judge.rebuild'));
  await vi.waitFor(() => expect(named('build_judge')).toHaveLength(1));
  expect(named('build_judge')[0].reference).toMatchObject({ code: SESSION.code });
});

test('sin firma lo explica y lleva a completarla', async () => {
  query.set('nosignature', '');
  const { onsignature } = open();
  await fireEvent.click(await button('judge.goSignature'));
  expect(document.body.textContent).toContain(t('judge.noSignature'));
  expect(onsignature).toHaveBeenCalled();
});

test('una referencia que falla un caso propio se explica y no cambia el juez', async () => {
  replies.build_judge = () => ({ kind: 'failed', message: 'No acierta «Ejemplo 1»', detail: 'Esperado: 1' });
  const { onchange } = open();
  await fireEvent.click(await button('judge.rebuild'));
  await vi.waitFor(() => expect(document.body.textContent).toContain('No acierta «Ejemplo 1»'));
  expect(document.querySelector('pre')?.textContent).toBe('Esperado: 1');
  expect(onchange).not.toHaveBeenCalled();
});

test('si pocos casos comprueban la respuesta, pregunta antes de guardar', async () => {
  replies.build_judge = () => ({
    kind: 'built', cases: 100, timingOnly: 40, requested: 100, discarded: 0, reduced: false, lowCoverage: true,
  });
  const { onchange } = open();
  await fireEvent.click(await button('judge.rebuild'));
  await vi.waitFor(() => expect(dialogs.open).toHaveLength(1));
  expect(named('keep_judge')).toEqual([]);
  const [question] = dialogs.open;
  if (question.kind === 'confirm') question.done(false);
  await vi.waitFor(() => expect(named('keep_judge')).toEqual([{ id: 'demo', keep: false }]));
  await vi.waitFor(() => expect(document.body.textContent).toContain(t('judge.discardedKept')));
  expect(onchange).not.toHaveBeenCalled();
});

test('detener mientras se crean pide parar y conserva el anterior', async () => {
  let finish: (value: unknown) => void = () => {};
  replies.build_judge = () => new Promise((resolve) => (finish = resolve));
  open();
  await fireEvent.click(await button('judge.rebuild'));
  await fireEvent.click(await button('action.stop'));
  expect(named('stop_run')).toHaveLength(1);
  finish({ kind: 'stopped' });
  await vi.waitFor(() => expect(document.body.textContent).toContain(t('judge.stoppedKept')));
});
