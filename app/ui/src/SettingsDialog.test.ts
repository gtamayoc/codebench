import { clearMocks, mockIPC, mockWindows } from '@tauri-apps/api/mocks';
import { cleanup, fireEvent, render, screen } from '@testing-library/svelte';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import texts from '../../i18n/es.json';
import SettingsDialog from './components/SettingsDialog.svelte';
import { app } from './lib/app.svelte';
import { setTexts, t } from './lib/i18n';

const calls: [string, unknown][] = [];
const initial = { language: 'es', editorFontSize: 13, tabSize: 4, wordWrap: false, extraJdkFolders: [] };
const closed = vi.fn();

beforeEach(() => {
  setTexts(texts);
  calls.length = 0;
  closed.mockClear();
  app.settings = { ...initial };
  mockWindows('main');
  mockIPC((command, args) => {
    calls.push([command, args]);
    return command === 'pick_folder' ? 'C:\\jdk-25' : null;
  });
});

afterEach(() => {
  cleanup();
  clearMocks();
});

const close = () => fireEvent.click(screen.getByText(t('privacy.close'), { selector: 'button' }));

test('cerrar sin cambios no guarda nada', async () => {
  render(SettingsDialog, { onclose: closed });
  await close();
  expect(closed).toHaveBeenCalled();
  expect(calls).toEqual([]);
});

test('al cerrar guarda los cambios, dentro de los límites, y los aplica', async () => {
  render(SettingsDialog, { onclose: closed });
  await fireEvent.input(screen.getByLabelText(t('settings.fontSize')), { target: { value: '99' } });
  await fireEvent.input(screen.getByLabelText(t('settings.tabSize')), { target: { value: '2' } });
  await fireEvent.click(screen.getByText(t('settings.addJdk')));
  await vi.waitFor(() => screen.getByText('C:\\jdk-25'));
  await close();
  await vi.waitFor(() => expect(closed).toHaveBeenCalled());
  const settings = { ...initial, editorFontSize: 32, tabSize: 2, extraJdkFolders: ['C:\\jdk-25'] };
  expect(calls.at(-1)).toEqual(['save_settings', { settings }]);
  expect(app.settings).toEqual(settings);
});
