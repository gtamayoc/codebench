/** Simula el núcleo para ver la interfaz en un navegador. `?screen=leet&keys=ctrl+j` */
import { mockIPC, mockWindows } from '@tauri-apps/api/mocks';
import { handlers } from './handlers';

const query = new URLSearchParams(location.search);

mockWindows('main');
mockIPC((command, args) => {
  const handler = handlers[command];
  if (!handler) console.warn('comando sin simular', command);
  return handler?.((args ?? {}) as Record<string, unknown>, query) ?? null;
});

const sleep = (ms: number) => new Promise((done) => setTimeout(done, ms));

/** Pasos para dejar la pantalla como se quiere capturar: `click=texto` y `keys=ctrl+j`. */
async function drive() {
  for (const [step, value] of query) {
    if (step !== 'click' && step !== 'keys') continue;
    await sleep(250);
    if (step === 'click') {
      const all = [...document.querySelectorAll<HTMLElement>('button, [role="button"], [role="tab"], [role="treeitem"]')];
      const named = (element: HTMLElement) => element.getAttribute('aria-label') ?? element.textContent?.trim();
      (all.find((element) => named(element) === value) ?? all.find((element) => named(element)?.includes(value)))?.click();
    } else {
      const parts = value.split('+');
      const key = parts.pop() ?? '';
      (document.activeElement ?? document.body).dispatchEvent(
        new KeyboardEvent('keydown', {
          key,
          bubbles: true,
          ctrlKey: parts.includes('ctrl'),
          shiftKey: parts.includes('shift'),
        }),
      );
    }
  }
}

/** `perf`: escribe en la línea 2.500 y muestra lo que tarda cada pulsación, con el diseño recalculado. */
async function measure() {
  if (!query.has('perf')) return;
  const { EditorView } = await import('@codemirror/view');
  const view = EditorView.findFromDOM(document.querySelector<HTMLElement>('.cm-editor')!)!;
  const at = view.state.doc.line(2500).to;
  view.dispatch({ selection: { anchor: at }, scrollIntoView: true });
  await sleep(500);
  const times: number[] = [];
  for (let i = 0; i < 60; i++) {
    const from = view.state.selection.main.head;
    const start = performance.now();
    view.dispatch({ changes: { from, insert: 'x' }, selection: { anchor: from + 1 }, scrollIntoView: true });
    view.coordsAtPos(from + 1);
    times.push(performance.now() - start);
    await sleep(20);
  }
  times.sort((a, b) => a - b);
  const report = document.createElement('pre');
  report.style.cssText = 'position:fixed;inset:auto 8px 8px auto;z-index:99;background:#000;color:#fff;padding:8px';
  report.dataset.report = '';
  report.textContent = `lines ${view.state.doc.lines}\nmedian ${times[30].toFixed(2)} ms\np95 ${times[57].toFixed(2)} ms\nmax ${times[59].toFixed(2)} ms`;
  document.body.append(report);
}

/** `count`: cuántos controles se ven, para comparar rediseños. */
function countControls() {
  if (!query.has('count')) return;
  const visible = [...document.querySelectorAll('button, input, select, textarea, [role=row][tabindex], .cm-content')].filter(
    (element) => element.checkVisibility(),
  );
  const report = document.createElement('i');
  report.hidden = true;
  report.dataset.report = '';
  report.textContent = `controles visibles: ${visible.length}`;
  document.body.append(report);
}

import('../main')
  .then(drive)
  .then(measure)
  // tools/capture.mjs espera a esto antes de fotografiar.
  .then(() => sleep(400))
  .then(countControls)
  .then(() => Object.assign(window, { __ready: true }));
