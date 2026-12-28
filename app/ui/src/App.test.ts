import { readFileSync } from 'node:fs';
import { clearMocks, mockIPC, mockWindows } from '@tauri-apps/api/mocks';
import { cleanup, render, screen, waitFor } from '@testing-library/svelte';
import { afterEach, beforeEach, expect, test } from 'vitest';
import texts from '../../i18n/es.json';
import App from './App.svelte';
import { app } from './lib/app.svelte';
import { confirm, dialogs } from './lib/dialogs.svelte';
import { setTexts, t } from './lib/i18n';

const calls: [string, unknown][] = [];

beforeEach(() => {
  setTexts(texts);
  calls.length = 0;
  app.screen = 'launcher';
  app.lastMode = 'onlicode';
  mockWindows('main');
  mockIPC((command, args) => {
    calls.push([command, args]);
    return null;
  });
});

afterEach(() => {
  cleanup();
  clearMocks();
});

test('el lanzador enfoca el último modo y abre el elegido', async () => {
  render(App);
  const last = screen.getByRole('button', { name: /OnliCode/ });
  expect(document.activeElement).toBe(last);
  expect(last.textContent).toContain(t('launcher.lastMode'));
  screen.getByRole('button', { name: /Leet Mode/ }).click();
  await waitFor(() => expect(app.screen).toBe('leet'));
  // Lo que venga después es de la pantalla abierta.
  expect(calls.slice(0, 2)).toEqual([
    ['set_last_mode', { mode: 'leet' }],
    ['window_layout', { screen: 'leet' }],
  ]);
});

test('una confirmación empieza en Cancelar y devuelve la elección', async () => {
  render(App);
  const answer = confirm({ title: 'Borrar', message: '¿Seguro?', okText: 'Eliminar' });
  await waitFor(() => screen.getByText('¿Seguro?'));
  expect(document.activeElement?.textContent?.trim()).toBe(t('action.cancel'));
  screen.getByRole('button', { name: 'Eliminar' }).click();
  expect(await answer).toBe(true);
  expect(dialogs.open).toHaveLength(0);
});

test('los textos rellenan sus huecos', () => {
  expect(t('name.reserved', 'CON')).toBe('CON es un nombre reservado de Windows');
  expect(t('clave.inexistente')).toBe('clave.inexistente');
});

test('usa el fondo del tema', () => {
  // Vitest entrega el CSS vacío al importarlo: se lee del disco.
  const css = readFileSync('ui/src/app.css', 'utf8');
  expect(css.toLowerCase()).toContain('--background: #191a1c');
});
