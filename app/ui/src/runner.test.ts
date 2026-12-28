import { clearMocks, mockIPC } from '@tauri-apps/api/mocks';
import { afterEach, beforeEach, expect, test } from 'vitest';
import { setTexts, t } from './lib/i18n';
import type { Diagnostic, Session, TestCase } from './lib/leet';
import { handlers } from './mock/handlers';
import { SESSION } from './mock/leet';
import { markOf, Runner, tally, type RanCase } from './screens/leet/runner.svelte';

let session: Session;
let code: string;
let shown: Diagnostic[][];
let runner: Runner;
let replies: Record<string, (args: Record<string, unknown>, query: URLSearchParams) => unknown>;

type Listener = { onEvent: { onmessage: (event: unknown) => void } };

beforeEach(() => {
  const query = new URLSearchParams();
  setTexts((handlers.boot({}, query) as { texts: Record<string, string> }).texts);
  session = structuredClone(SESSION);
  code = session.code;
  shown = [];
  replies = {};
  mockIPC((command, args) => {
    const given = (args ?? {}) as Record<string, unknown>;
    return (replies[command] ?? handlers[command])?.(given, query) ?? null;
  });
  runner = new Runner({
    session: () => session,
    json: () => JSON.stringify(session),
    code: () => code,
    showErrors: (errors) => shown.push(errors),
  });
});

afterEach(clearMocks);

const ran = (status: string | null, changes: Partial<TestCase> = {}, reference?: string): RanCase =>
  ({ test: { ...session.cases[0], ...changes }, result: status ? { status } : undefined, reference }) as RanCase;

test('sin esperado no hay acierto ni fallo, salvo que responda la referencia o haya un error', () => {
  const open = { hasExpected: false };
  expect(markOf(ran('FAILED', open))).toBe('NONE');
  expect(markOf(ran('FAILED', open, '[0,1]'))).toBe('FAILED');
  expect(markOf(ran('ERROR', open))).toBe('ERROR');
  expect(tally([ran('PASSED'), ran('FAILED', open)])).toEqual({ passed: 1, total: 1, failed: false });
  expect(tally([ran('PASSED'), ran('TIMEOUT', open)]).failed).toBe(true);
});

test('marca los casos y olvida la marca del que se edita', async () => {
  await runner.run(['c1', 'c3']);
  expect(runner.marks).toEqual({ c1: 'PASSED', c3: 'FAILED' });
  runner.caseChanged('c1');
  expect(runner.marks).toEqual({ c3: 'FAILED' });
  runner.codeChanged();
  expect(runner.marks).toEqual({});
});

test('un error de compilación se subraya solo si el código sigue igual', async () => {
  const diagnostics = [{ line: 3, message: 'falta ;' }];
  replies.run_cases = () => ({ compiled: false, compileOutput: 'falta ;', diagnostics, results: [], references: {} });
  await runner.run(['c1']);
  expect(shown).toEqual([[], diagnostics]);
  expect(runner.compiled).toMatchObject({ state: 'error', errors: diagnostics });

  replies.run_cases = () => {
    code = 'otro';
    return { compiled: false, compileOutput: 'falta ;', diagnostics, results: [], references: {} };
  };
  await runner.run(['c1']);
  expect(shown.at(-1)).toEqual([]);
  expect(runner.outcome).toMatchObject({ kind: 'run', stale: true });
});

test('enviar da el avance y solo hay una ejecución a la vez', async () => {
  let finish: (value: unknown) => void = () => {};
  let listener!: Listener;
  replies.submit_solution = (args) => {
    listener = args as unknown as Listener;
    return new Promise((resolve) => (finish = resolve));
  };
  const sending = runner.submit();
  await Promise.resolve();
  listener.onEvent.onmessage({ done: 40, total: 145 });
  expect(runner.text).toBe(t('judge.progress', '40', '145'));
  await runner.run(['c1']);
  expect(runner.outcome?.kind).toBe('submit');
  finish(handlers.submit_solution({ onEvent: { onmessage: () => {} } }, new URLSearchParams('verdict=TIME_LIMIT')));
  await sending;
  expect([runner.running, runner.state, runner.text]).toEqual([false, 'warning', t('verdict.TIME_LIMIT')]);
});

test('si no se puede enviar, se conserva el resultado que había', async () => {
  await runner.run(['c1']);
  replies.submit_solution = () => {
    throw { key: 'judge.missing', arg: '' };
  };
  await expect(runner.submit()).rejects.toMatchObject({ key: 'judge.missing' });
  expect(runner.outcome?.kind).toBe('run');
  expect(runner.running).toBe(false);
});

test('detener un envío no deja veredicto', async () => {
  let finish: (value: unknown) => void = () => {};
  replies.submit_solution = () => new Promise((resolve) => (finish = resolve));
  const sending = runner.submit();
  await Promise.resolve();
  runner.stop();
  finish(handlers.submit_solution({ onEvent: { onmessage: () => {} } }, new URLSearchParams()));
  await sending;
  expect(runner.outcome).toMatchObject({ kind: 'submit', result: null, stopped: true });
});
