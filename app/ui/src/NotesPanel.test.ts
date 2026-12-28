import { clearMocks, mockIPC } from '@tauri-apps/api/mocks';
import { cleanup, fireEvent, render, screen } from '@testing-library/svelte';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import NotesPanel from './components/notes/NotesPanel.svelte';
import { setTexts, t } from './lib/i18n';
import { handlers } from './mock/handlers';

const calls: [string, Record<string, unknown>][] = [];
const named = (command: string) => calls.filter(([name]) => name === command).map(([, args]) => args);

beforeEach(() => {
  const query = new URLSearchParams();
  setTexts((handlers.boot({}, query) as { texts: Record<string, string> }).texts);
  calls.length = 0;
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

async function openPanel() {
  const view = render(NotesPanel, { formatBar: true, ontoggleformat: () => {}, onfilecreated: () => {} });
  const content = view.container.querySelector<HTMLElement>('.cm-content')!;
  await vi.waitFor(() => expect(content.textContent).toContain('Notas del proyecto'));
  return { ...view, content };
}

test('abrir no escribe nada y un formato se guarda a los 700 ms', async () => {
  await openPanel();
  expect(named('save_note')).toEqual([]);
  await fireEvent.click(screen.getByRole('button', { name: t('onlicode.fmtBold') }));
  await vi.waitFor(() => expect(named('save_note')).toHaveLength(1), { timeout: 2000 });
  expect(named('save_note')[0].content).toMatch(/^\*\*texto\*\*# Notas del proyecto/);
});

test('las casillas de la vista cambian el texto', async () => {
  const { component } = await openPanel();
  await fireEvent.click(screen.getByRole('button', { name: t('onlicode.modeSplit') }));
  const boxes = await screen.findAllByRole('link', { name: '[ ]' });
  await fireEvent.click(boxes[0]);
  await vi.waitFor(async () => {
    await component.save();
    expect(String(named('save_note').at(-1)?.content)).toContain('- [x] Medir');
  });
});

test('una nota borrada deja de mostrarse y no se vuelve a crear', async () => {
  const { component } = await openPanel();
  const tab = () => screen.queryByRole('tab', { name: 'apuntes.md' });
  await fireEvent.click(tab()!);
  await component.forget('C:\\demo\\workspace\\onlicode-projects\\algoritmos\\notes');
  await vi.waitFor(() => expect(tab()).toBeNull());
  expect(screen.getByRole('tab', { name: 'notes.md' }).getAttribute('aria-selected')).toBe('true');
  await component.save();
  expect(named('save_note')).toEqual([]);
});

test('Ctrl+S pasa de editar a la vista, y Ctrl+H desde ella vuelve a editar y busca', async () => {
  const { container, content } = await openPanel();
  const edit = screen.getByRole('button', { name: t('onlicode.modeEdit') });
  const preview = screen.getByRole('button', { name: t('onlicode.modePreview') });
  await fireEvent.keyDown(content, { key: 's', ctrlKey: true });
  await vi.waitFor(() => expect(preview.getAttribute('aria-pressed')).toBe('true'));
  await fireEvent.keyDown(preview, { key: 'h', ctrlKey: true });
  await vi.waitFor(() => expect(container.querySelector('.cm-search, .cm-panel')).toBeTruthy());
  expect(edit.getAttribute('aria-pressed')).toBe('true');
});
