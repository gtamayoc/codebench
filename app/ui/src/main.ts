import { mount } from 'svelte';
import App from './App.svelte';
import './app.css';
import { start } from './lib/app.svelte';
import { setTexts } from './lib/i18n';
import { call, type Boot } from './lib/ipc';
import { suppressBrowserDefaults } from './lib/keys';
import { toast } from './lib/toast.svelte';
import { watchClose } from './lib/window';

const target = document.getElementById('app');
if (!target) throw new Error('Falta el elemento #app');

suppressBrowserDefaults();

// Los textos llegan antes de montar: la interfaz no parpadea con claves sin traducir.
call<Boot>('boot').then(async (boot) => {
  setTexts(boot.texts);
  document.documentElement.lang = boot.language;
  start(boot);
  mount(App, { target });
  await watchClose();
  if (boot.dataFallback) toast('warning', boot.texts['app.dataFallback'].replace('{0}', boot.dataFallback));
});
