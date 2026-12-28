import { cleanup, render } from '@testing-library/svelte';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import texts from '../../i18n/es.json';
import CodeEditor from './components/CodeEditor.svelte';
import { app } from './lib/app.svelte';
import { languageOf } from './lib/editor/extensions';
import { setTexts, t } from './lib/i18n';

beforeEach(() => {
  setTexts(texts);
  app.settings = { ...app.settings, tabSize: 4 };
});
afterEach(cleanup);

function editor(props: Record<string, unknown> = {}) {
  const view = render(CodeEditor, { language: 'java', ...props });
  const instance = view.component;
  const press = (key: string, init: KeyboardEventInit = {}) =>
    instance
      .editorView()
      .contentDOM.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...init }));
  const select = (anchor: number, head = anchor) => instance.editorView().dispatch({ selection: { anchor, head } });
  return { ...view, instance, press, select };
}

test('abrir un documento no cuenta como edición y no tiene nada que deshacer', () => {
  const onchange = vi.fn();
  const { instance, press } = editor({ onchange });
  instance.setText('class A {}');
  press('z', { ctrlKey: true, keyCode: 90 });
  expect(instance.getText()).toBe('class A {}');
  expect(onchange).not.toHaveBeenCalled();
});

test('Tab inserta espacios y Enter conserva la sangría', () => {
  const { instance, press, select } = editor();
  instance.setText('x');
  select(0);
  press('Tab', { keyCode: 9 });
  select(5);
  press('Enter', { keyCode: 13 });
  expect(instance.getText()).toBe('    x\n    ');
});

test('Ctrl+Enter no escribe en el documento', () => {
  const { instance, press } = editor();
  instance.setText('x');
  press('Enter', { ctrlKey: true, keyCode: 13 });
  expect(instance.getText()).toBe('x');
});

test('la búsqueda cuenta las coincidencias', async () => {
  const { instance, press, container } = editor();
  instance.setText('ab Ab ab');
  instance.editorView().dispatch({ selection: { anchor: 0, head: 2 } });
  press('f', { ctrlKey: true, keyCode: 70 });
  await vi.waitFor(() => expect(container.textContent).toContain(t('onlicode.findCount', 1, 3)));
  press('Escape', { keyCode: 27 });
  expect(container.querySelector('[role="search"]')).toBeNull();
});

test('los errores marcan su línea y el cursor informa de su posición', () => {
  const oncursor = vi.fn();
  const { instance, container } = editor({ oncursor });
  instance.setText('a\n  mal();  \nc');
  instance.setErrors([{ line: 2, message: 'no existe' }, { line: 99, message: 'fuera' }]);
  expect(container.querySelector('.cm-lintRange')?.textContent).toBe('mal();');
  expect(container.querySelector('.cm-lint-marker-error')).not.toBeNull();
  instance.goToLine(3);
  expect(oncursor).toHaveBeenLastCalledWith(3, 1);
});

test('el lenguaje se elige por la extensión', () => {
  expect(['A.java', 'a.KT', 'b.py', 'c.txt'].map(languageOf)).toEqual(['java', 'kotlin', 'python', 'text']);
});
