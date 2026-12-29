import { clearMocks, mockIPC, mockWindows } from '@tauri-apps/api/mocks';
import { cleanup, fireEvent, render, screen } from '@testing-library/svelte';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import ContextMenu from './components/ContextMenu.svelte';
import { app } from './lib/app.svelte';
import { setTexts, t } from './lib/i18n';
import type { Session } from './lib/leet';
import { menu } from './lib/menu.svelte';
import { toasts } from './lib/toast.svelte';
import { runCloseGuards } from './lib/window';
import { handlers } from './mock/handlers';
import { SESSION } from './mock/leet';
import Leet from './screens/leet/Leet.svelte';

let query: URLSearchParams;
let replies: Record<string, (args: Record<string, unknown>, query: URLSearchParams) => unknown>;
const calls: [string, Record<string, unknown>][] = [];
const named = (command: string) => calls.filter(([name]) => name === command).map(([, args]) => args);
const saved = (): Session => JSON.parse(String(named('save_session').at(-1)?.session));

beforeEach(() => {
  query = new URLSearchParams();
  replies = {};
  menu.open = null;
  toasts.current = null;
  setTexts((handlers.boot({}, query) as { texts: Record<string, string> }).texts);
  calls.length = 0;
  app.screen = 'leet';
  mockWindows('main');
  mockIPC((command, args) => {
    const given = (args ?? {}) as Record<string, unknown>;
    calls.push([command, given]);
    return (replies[command] ?? handlers[command])?.(given, query) ?? null;
  });
});

afterEach(() => {
  cleanup();
  clearMocks();
});

async function openSession() {
  const view = render(Leet);
  await vi.waitFor(() => expect(view.container.querySelector('.cm-content')?.textContent).toContain('class Solution'));
  const content = view.container.querySelector<HTMLElement>('.cm-content')!;
  const type = () => fireEvent.keyDown(content, { key: 'Tab', keyCode: 9 });
  return { ...view, type };
}

test('reabre la última sesión y guarda el código editado, a los 700 ms', async () => {
  const { type } = await openSession();
  expect(named('save_session')).toEqual([]);
  await type();
  await vi.waitFor(() => expect(named('save_session')).toHaveLength(1), { timeout: 2000 });
  expect(saved().code).toBe(`    ${SESSION.code}`);
  expect(saved().cases).toEqual(SESSION.cases);
});

/** Los botones de la barra, por su texto. */
const button = (key: string) => screen.getByRole('button', { name: t(key) });
const text = (selector: string) => document.querySelector(selector)?.textContent?.trim();
const headline = () => text('[data-headline]');
const press = (key: string, extra = {}) => fireEvent.keyDown(window, { key, ctrlKey: true, ...extra });
const submit = () => press('Enter', { shiftKey: true });
const caseTabs = (container: HTMLElement) => [...container.querySelectorAll<HTMLElement>('.cases [role="tab"]')];

/** Abre el menú ⋯ de la barra. */
async function more() {
  menu.open = null;
  await fireEvent.click(button('leet.moreActions'));
  return vi.waitFor(() => menu.open!.items.flatMap((item) => (item && 'label' in item ? [item] : [])));
}

/** Elige una entrada del menú ⋯. */
async function choose(key: string) {
  const item = (await more()).find((entry) => entry.label === t(key))!;
  expect(item.disabled).toBeFalsy();
  item.action();
}

test('la barra tiene Ejecutar, Enviar y el menú con todo lo demás', async () => {
  const { container } = await openSession();
  const labels = [...container.querySelectorAll('.toolbar button')].map((b) => b.getAttribute('aria-label') ?? b.textContent?.trim());
  expect(labels).toEqual([t('action.run'), t('action.submit'), t('leet.moreActions')]);
  expect((await more()).map((item) => item.label)).toEqual(
    [
      'judge.menu', 'leet.generate', 'leet.versions', 'leet.compare', 'leet.main', 'panel.console',
      'panel.performance', 'leet.copy', 'leet.export', 'leet.openOriginal', 'action.help',
    ].map((key) => t(key)),
  );
});

test('Ejecutar prueba solo los casos propios, enseña el fallo y editar deja el resultado anterior', async () => {
  const { container, type } = await openSession();
  await press('Enter');
  await vi.waitFor(() => expect(headline()).toBe(t('status.testsFailed')));
  expect(text('[data-note]')).toBe(t('result.own', '2', '3'));
  expect(named('run_cases')[0].ids).toEqual(['c1', 'c2', 'c3']);
  expect(named('submit_solution')).toEqual([]);
  expect(named('save_session')).toEqual([]);
  // Se enseña el primero que falla, con lo que imprimió.
  expect(text('.result [aria-selected="true"]')).toContain('Repetidos');
  expect([...container.querySelectorAll('.result pre')].map((e) => e.textContent?.trim())).toEqual([
    'nums = [3,3], target = 6', '[0,1]', '[0,0]', 'nums=[3, 3]',
  ]);
  await type();
  await vi.waitFor(() => expect(document.body.textContent).toContain(t('leet.stale')));
});

test('«Probar solo este» ejecuta el caso elegido', async () => {
  const { container } = await openSession();
  await fireEvent.click(caseTabs(container)[1]);
  await fireEvent.click(button('cases.menu'));
  const item = menu.open!.items[0];
  if (item && 'action' in item) item.action();
  await vi.waitFor(() => expect(named('run_cases')).toHaveLength(1));
  expect(named('run_cases')[0].ids).toEqual(['c2']);
});

test('un caso sin esperado enseña lo obtenido y no cuenta como fallo', async () => {
  const { container } = await openSession();
  replies.run_cases = () => ({
    compiled: true, compileOutput: '', diagnostics: [], references: {},
    results: [0, 1, 2].map((index) => ({ index, status: index ? 'PASSED' : 'FAILED', actual: '[1,2]', runNanos: 1, heapUsedBytes: 1, message: '', stdout: '' })),
  });
  await fireEvent.input(container.querySelector('.case-expected')!, { target: { value: '' } });
  await press('Enter');
  await vi.waitFor(() => expect(headline()).toBe(t('result.passed')));
  expect(text('[data-note]')).toBe(`${t('result.own', '2', '2')} · ${t('result.withoutExpected', '1')}`);
  expect(container.querySelector('.result')!.textContent).toContain(t('leet.noExpected'));
});

test('Enviar enseña el veredicto y guarda el envío en su lista', async () => {
  await openSession();
  await submit();
  await vi.waitFor(() => expect(headline()).toBe(t('verdict.ACCEPTED')));
  expect(text('[data-note]')).toBe(t('submit.passed', '145', '145'));
  expect(document.body.textContent).toContain(t('result.localOnly'));
  expect(named('run_cases')).toEqual([]);
  await fireEvent.click(screen.getByRole('tab', { name: t('leet.submissions') }));
  await vi.waitFor(() => expect(named('list_submissions')).toEqual([{ id: 'demo' }]));
});

test('el caso juez que falla se añade a los propios una sola vez', async () => {
  query.set('verdict', 'WRONG_ANSWER');
  const { container } = await openSession();
  await submit();
  await vi.waitFor(() => expect(headline()).toBe(t('verdict.WRONG_ANSWER')));
  await fireEvent.click(button('result.add'));
  expect(button('result.added')).toHaveProperty('disabled', true);
  expect(caseTabs(container)).toHaveLength(4);
  await vi.waitFor(() => expect(named('save_session')).toHaveLength(1), { timeout: 2000 });
  expect(saved().cases.at(-1)).toMatchObject({ input: 'nums = [-3,4,3,90], target = 0', expected: '[0,2]', data: true });
});

test('sin casos juez, Enviar abre «Preparar juez» y explica por qué', async () => {
  query.set('judge', 'none');
  await openSession();
  await submit();
  await vi.waitFor(() => expect(text('dialog [role="note"]')).toBe(t('judge.missing')));
  expect(headline()).toBeUndefined();
});

test('mientras algo corre, el botón que lo empezó lo detiene', async () => {
  let finish: (value: unknown) => void = () => {};
  replies.submit_solution = () => new Promise((resolve) => (finish = resolve));
  await openSession();
  await fireEvent.click(button('action.submit'));
  const stop = await screen.findByRole('button', { name: t('action.stop') });
  expect(stop.classList).toContain('submit');
  expect(button('action.run')).toHaveProperty('disabled', true);
  // El segundo clic de un doble clic no lo detiene.
  await fireEvent.click(stop);
  expect(named('stop_run')).toEqual([]);
  await press('F2');
  expect(named('stop_run')).toHaveLength(1);
  finish({ verdict: 'STOPPED', diagnostics: [] });
  await vi.waitFor(() => expect(headline()).toBe(t('status.stopped')));
  expect(button('action.submit')).toHaveProperty('disabled', false);
});

test('cargar un envío cambia también el lenguaje, y Deshacer restaura ambos', async () => {
  const { container } = await openSession();
  const code = () => container.querySelector('.editor-card .cm-content')!.textContent;
  const language = () => screen.getByLabelText<HTMLSelectElement>(t('label.language')).value;
  await fireEvent.click(screen.getByRole('tab', { name: t('leet.submissions') }));
  await fireEvent.click(await screen.findByText(t('verdict.WRONG_ANSWER')));
  await fireEvent.click(screen.getByRole('button', { name: t('submissions.load'), hidden: true }));
  await vi.waitFor(() => expect(code()).toContain('kotlin'));
  expect(language()).toBe('KOTLIN');
  toasts.current!.action!();
  await vi.waitFor(() => expect(language()).toBe('JAVA'));
  expect(code()).toContain('class Solution');
});

test('al exportar se elige si van los casos juez, y sin marcarlo no van', async () => {
  await openSession();
  const exported = async (check: boolean) => {
    await choose('leet.export');
    const include = await screen.findByLabelText(t('export.judge', '145'));
    if (check) await fireEvent.click(include);
    await fireEvent.click(screen.getByRole('button', { name: t('leet.export'), hidden: true }));
    await vi.waitFor(() => expect(document.querySelector('dialog')).toBeNull());
    return named('export_problem').at(-1);
  };
  expect(await exported(false)).toMatchObject({ includeJudge: false, fileName: 'two sum.codebench.json' });
  expect(await exported(true)).toMatchObject({ includeJudge: true });
});

test('unos casos juez desactualizados no se pueden exportar', async () => {
  query.set('judge', 'outdated');
  await openSession();
  await choose('leet.export');
  expect(await screen.findByLabelText(t('export.judge', '145'))).toHaveProperty('disabled', true);
});

test('guardar una versión la añade a la sesión', async () => {
  await openSession();
  await choose('leet.versions');
  await fireEvent.click(await screen.findByRole('button', { name: t('action.saveVersion'), hidden: true }));
  await vi.waitFor(() => expect(named('save_session')).toHaveLength(1));
  expect(saved().versions.map((v) => v.name)).toEqual(['v1', 'v2']);
});

test('cerrar la ventana guarda, anota el cierre correcto y vuelve al lanzador', async () => {
  const { type } = await openSession();
  await type();
  expect(await runCloseGuards()).toBe(false);
  expect(named('save_session')).toHaveLength(1);
  expect(named('close_session')).toEqual([{ id: 'demo' }]);
  await vi.waitFor(() => expect(app.screen).toBe('launcher'));
});

test('con el panel lateral oculto los casos se siguen ejecutando', async () => {
  await openSession();
  await fireEvent.click(button('leet.problem'));
  await press('Enter');
  await vi.waitFor(() => expect(named('run_cases')).toHaveLength(1));
});

test('el enunciado se lee con formato y «Editar» abre la ficha', async () => {
  const { container } = await openSession();
  await vi.waitFor(() => expect(container.querySelector('aside .view b')).toBeTruthy());
  await fireEvent.click(button('leet.edit'));
  expect(container.querySelector('aside .view')).toBeNull();
  await fireEvent.click(screen.getByRole('tab', { name: t('leet.signature') }));
  expect(container.querySelector<HTMLInputElement>('aside input.mono')!.value).toBe('twoSum');
});

test('cada parámetro tiene su campo; una entrada ilegible se escribe entera', async () => {
  const { container } = await openSession();
  await vi.waitFor(() => expect(container.querySelector<HTMLInputElement>('#param-1')?.value).toBe('9'));
  await fireEvent.input(container.querySelector('#param-1')!, { target: { value: '4' } });
  await vi.waitFor(() => expect(named('save_session')).toHaveLength(1), { timeout: 2000 });
  expect(saved().cases[0].input).toBe('nums = [2,7,11,15], target = 4');

  replies.input_fields = () => [];
  await fireEvent.click(caseTabs(container)[1]);
  await vi.waitFor(() =>
    expect(container.querySelector<HTMLTextAreaElement>('.case-input')?.value).toBe('nums = [3,2,4], target = 6'),
  );
});

test('un caso se añade, se duplica y se borra con Deshacer', async () => {
  const { container } = await openSession();
  const names = () => caseTabs(container).map((tab) => tab.querySelector('.name')!.textContent);
  const pick = async (key: string) => {
    await fireEvent.click(button('cases.menu'));
    const item = menu.open!.items.find((entry) => entry && 'label' in entry && entry.label === t(key));
    if (item && 'action' in item) item.action();
  };
  await fireEvent.click(button('cases.add'));
  expect(names()).toEqual(['Ejemplo 1', 'Ejemplo 2', 'Repetidos', 'Caso 4']);
  await fireEvent.click(caseTabs(container)[0]);
  await pick('cases.duplicate');
  await vi.waitFor(() => expect(names()[1]).toBe('Ejemplo 1 (copia)'));
  await pick('action.delete');
  await vi.waitFor(() => expect(names()).toHaveLength(4));
  toasts.current!.action!();
  await vi.waitFor(() => expect(names()[1]).toBe('Ejemplo 1 (copia)'));
});

/** Lo que responde un comando que falla. */
const broken = () => {
  throw { key: 'error.message', arg: 'Dato no legible' };
};
const warned = () => vi.waitFor(() => expect(toasts.current?.text).toBe('Dato no legible'));

test('si no se pueden revisar los casos, se avisa y no se ejecutan', async () => {
  await openSession();
  replies.check_cases = broken;
  await press('Enter');
  await warned();
  expect(named('run_cases')).toEqual([]);
});

test('una firma no válida se explica con su texto y no se ejecuta', async () => {
  await openSession();
  replies.parse_signature = broken;
  await press('Enter');
  await warned();
  expect(named('run_cases')).toEqual([]);
});

test('si no se pueden generar casos, la opción está desactivada y dice por qué', async () => {
  await openSession();
  render(ContextMenu);
  for (const [reply, why] of [[() => 'gen.unsupported', t('gen.unsupported')], [broken, 'Dato no legible']] as const) {
    replies.check_generator = reply;
    await more();
    const item = await screen.findByRole('menuitem', { name: `${t('leet.generate')} ${why}` });
    expect(item).toHaveProperty('disabled', true);
  }
  replies.check_generator = () => null;
  await more();
  expect(await screen.findByRole('menuitem', { name: t('leet.generate') })).toHaveProperty('disabled', false);
});

test('los ajustes del generador que no se pueden comprobar no lanzan la generación', async () => {
  await openSession();
  await choose('leet.generate');
  await vi.waitFor(() => expect(document.querySelector('#generator')).not.toBeNull());
  replies.check_generator = broken;
  await fireEvent.submit(document.querySelector('#generator')!);
  await vi.waitFor(() => expect(text('dialog .error-text')).toBe('Dato no legible'));
  expect(named('generate_cases')).toEqual([]);
});

test('si no se puede saber qué casos juez hay, no se abre la exportación', async () => {
  await openSession();
  replies.judge_info = broken;
  await choose('leet.export');
  await warned();
  expect(document.querySelector('dialog')).toBeNull();
});
