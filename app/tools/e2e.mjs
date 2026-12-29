// Recorrido de docs/ACEPTACION.md sobre CodeBench.exe. Uso: node e2e.mjs <puerto> <etapa> <carpeta>  (lo llama e2e.ps1)
import { existsSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import { connect } from './cdp.mjs';

const [port, stage, folder] = process.argv.slice(2);
const read = (file) => JSON.parse(readFileSync(new URL(`../i18n/${file}`, import.meta.url), 'utf8'));
const texts = { ...read('es.json'), ...read('extra.es.json') };
const t = (key, ...args) => args.reduce((s, a, i) => s.replaceAll(`{${i}}`, a), texts[key] ?? key);

const page = await connect(Number(port));
let failures = 0;
async function check(name, action) {
  const start = Date.now();
  try {
    const detail = await action();
    console.log(`OK    ${name} (${Date.now() - start} ms)${detail ? ` · ${detail}` : ''}`);
  } catch (error) {
    failures++;
    console.log(`FALLA ${name} · ${error.message.split('\n')[0]}`);
    const shot = await page.send('Page.captureScreenshot');
    writeFileSync(join(folder, `falla-${stage}-${failures}.png`), Buffer.from(shot.data, 'base64'));
  }
}
const expect = (value, what) => {
  if (!value) throw new Error(what);
};
const json = (path) => JSON.parse(readFileSync(join(folder, path), 'utf8'));
const sessions = () =>
  readdirSync(join(folder, 'workspace/sessions'))
    .filter((name) => name.endsWith('.json') && name !== 'state.json')
    .map((name) => json(`workspace/sessions/${name}`));

const EDITOR = '.editor-card .cm-content';
const METHOD = 'canMakeArithmeticProgression';
const solution = (body) =>
  `import java.util.*;\npublic class Solution {\npublic boolean ${METHOD}(int[] arr) {\n${body}\n}\n` +
  `public static void main(String[] args) {\nSystem.out.println("main-" + 6 * 7);\n}\n}\n`;
const SCAN = 'for (int i = 2; i < arr.length; i++) if (arr[i] - arr[i - 1] != arr[1] - arr[0]) return false;\nreturn true;';
const GOOD = `Arrays.sort(arr);\n${SCAN}`;
const SLOWER = `for (int k = 0; k < 200; k++) Arrays.sort(arr.clone());\n${GOOD}`;
/** Correcta pero O(n²): solo cae con las entradas grandes del juez. */
const QUADRATIC =
  'for (int i = 0; i < arr.length; i++) for (int j = i + 1; j < arr.length; j++)\n' +
  `if (arr[j] < arr[i]) { int x = arr[i]; arr[i] = arr[j]; arr[j] = x; }\n${SCAN}`;
const KOTLIN =
  `class Solution {\nfun ${METHOD}(arr: IntArray): Boolean {\narr.sort()\n` +
  'for (i in 2 until arr.size) if (arr[i] - arr[i - 1] != arr[1] - arr[0]) return false\nreturn true\n}\n}\n';

const text = (selector) => page.evaluate(`document.querySelector(${JSON.stringify(selector)})?.textContent.trim() ?? ''`);
const code = () => page.evaluate(`[...document.querySelectorAll('${EDITOR} .cm-line')].map((l) => l.textContent).join('\\n')`);
const count = (selector) => page.evaluate(`document.querySelectorAll(${JSON.stringify(selector)}).length`);
/** Abre el menú ⋯ y elige una opción. */
async function more(label) {
  await page.click(t('leet.moreActions'));
  await page.click(label);
}

/** Pulsa el atajo y espera a que termine lo que arranque. Devuelve lo que tardó el juez en juzgar. */
async function launch(keys, limit = 120_000) {
  await page.evaluate(`(() => { window.__done = 0; window.__busy = false; window.__first = 0; window.__watch?.disconnect();
    const bar = document.querySelector('.toolbar'), header = document.querySelector('.dock header');
    window.__watch = new MutationObserver(() => {
      if (!window.__first && /Caso \\d+ de \\d+/.test(header.textContent)) window.__first = performance.now();
      if (bar.querySelector('.run:disabled, .run.stop')) window.__busy = true;
      else if (window.__busy && !window.__done) window.__done = performance.now();
    });
    for (const target of [bar, header])
      window.__watch.observe(target, { subtree: true, childList: true, characterData: true, attributes: true });
    return true; })()`);
  await page.press('Enter', keys);
  await page.until('window.__done > 0', 'fin de la ejecución', limit);
  await page.sleep(150);
  return page.evaluate('window.__first ? window.__done - window.__first : 0');
}
/** «Ejecutar»: los casos propios. */
async function run() {
  await launch({ ctrl: true });
  return text('[data-headline]');
}
/** «Enviar»: los casos juez. */
async function submit(verdict) {
  const judging = await launch({ ctrl: true, shift: true }, 300_000);
  const headline = await text('[data-headline]');
  expect(headline === t(`verdict.${verdict}`), `${headline} · ${await text('.result')}`.slice(0, 300));
  const stats = await text('[data-stats]');
  return [await text('[data-note]'), judging ? `juzgado en ${(judging / 1000).toFixed(1)} s` : '', stats]
    .filter(Boolean)
    .join(' · ')
    .replace(/\s+/g, ' ');
}
const caseStates = () => page.evaluate(`[...document.querySelectorAll('.result [role=tab]')].map((e) => e.title)`);

/**
 * Como en la app Java, la X de Leet vuelve al lanzador, la de un proyecto de OnliCode a la lista de proyectos y la de
 * esa lista al lanzador; solo en el lanzador cierra la aplicación.
 */
async function quit() {
  for (let i = 0; i < 4; i++) {
    await page.click(t('window.close'));
    await page.sleep(500);
  }
}

async function addCase(input, expected) {
  await page.click(t('cases.add'));
  await page.fill('#param-0', input);
  await page.fill('.cases textarea.case-expected', expected);
}

async function leet() {
  await check('el lanzador abre Leet a 1140×720, o lo que quepa en la pantalla', async () => {
    await page.click('Leet Mode');
    await page.until(`!!document.querySelector('dialog[open]')`, 'diálogo inicial');
    if (!(await page.evaluate(`document.body.textContent.includes(${JSON.stringify(t('leet.blank'))})`))) {
      await page.click(t('action.newSession'));
    }
    // Como `window_layout`: la de GitHub es de 1024×768.
    const fits = 'innerWidth === Math.min(1140, screen.availWidth) && innerHeight === Math.min(720, screen.availHeight)';
    await page.until(fits, 'tamaño de la ventana', 5000);
    return page.evaluate('`${innerWidth}×${innerHeight}`');
  });
  await check('crea un problema con restricciones y firma', async () => {
    const field = (key) => `dialog[open] .problem textarea[aria-label="${t(key)}"]`;
    await page.click(t('leet.blank'));
    await page.fill('dialog[open] .problem > label.field input', 'Progresión e2e');
    await page.fill(field('leet.statement'), 'Di si el arreglo puede ordenarse como progresión aritmética.');
    await page.click(t('leet.constraints'));
    await page.fill(field('leet.constraints'), '2 <= arr.length <= 100000\n-10^6 <= arr[i] <= 10^6');
    await page.click(t('leet.signature'));
    await page.fill('dialog[open] .problem label.row input', METHOD);
    await page.fill(field('leet.signature'), 'arr: int[]\n-> boolean');
    await page.sleep(300);
    await page.click(t('leet.create'));
    await page.until(`!document.querySelector('dialog[open]') && !!document.querySelector('${EDITOR}')`, 'editor');
    await page.fill(EDITOR, solution(GOOD));
    await addCase('[3,5,7,9]', 'true');
    await addCase('[1,2,4,8]', 'false');
    const controls = await page.evaluate(`[...document.querySelectorAll('button, input, select, textarea, [role=tab]')]
      .filter((e) => e.getClientRects().length && !e.closest('.cm-editor, .hidden')).length`);
    return `${controls} controles visibles`;
  });
  await check('ejecuta mis casos y los aprueba', async () => {
    const headline = await run();
    expect(headline === t('result.passed'), headline);
    return text('[data-note]');
  });
  await check('Ctrl+Enter en el editor no lo modifica', async () => {
    await page.evaluate(`document.querySelector('${EDITOR}').focus()`);
    const before = await code();
    await run();
    expect((await code()) === before, 'el atajo cambió el código');
  });
  await check('detecta un resultado incorrecto', async () => {
    await page.click(t('panel.tests'));
    await page.evaluate(`document.querySelector('.cases [role=tab]').click()`);
    await page.fill('.cases textarea.case-expected', 'false');
    const headline = await run();
    expect(headline === t('status.testsFailed'), headline);
    await page.click(t('panel.tests'));
    await page.fill('.cases textarea.case-expected', 'true');
  });
  await check('muestra un error de compilación y lo subraya', async () => {
    await page.fill(EDITOR, solution('return tru;'));
    const headline = await run();
    expect(headline === t('verdict.COMPILE_ERROR'), headline);
    await page.until(`!!document.querySelector('.cm-lintRange-error, .cm-lint-marker-error')`, 'subrayado', 5000);
  });
  await check('captura una excepción y corta un bucle infinito', async () => {
    await page.fill(EDITOR, solution('throw new RuntimeException("boom");'));
    await run();
    expect((await caseStates()).every((s) => s.endsWith(t('mark.ERROR'))), (await caseStates()).join(', '));
    await page.fill(EDITOR, solution('while (true) {}'));
    await run();
    expect((await caseStates()).every((s) => s.endsWith(t('mark.TIMEOUT'))), (await caseStates()).join(', '));
    await page.fill(EDITOR, solution(GOOD));
    expect((await run()) === t('result.passed'), 'no se recuperó');
  });
  await check('sin juez, «Enviar» abre «Preparar juez» y explica por qué', async () => {
    await page.press('Enter', { ctrl: true, shift: true });
    await page.until(
      `document.querySelector('dialog[open] .why')?.textContent.includes(${JSON.stringify(t('judge.missing'))})`,
      'diálogo del juez',
    );
  });
  await check('prepara el juez de 145 casos', async () => {
    await page.click(t('judge.build'));
    const created = t('judge.created', '145');
    await page.until(
      `document.querySelector('dialog[open] [role=status].ok')?.textContent.includes(${JSON.stringify(created)})`,
      created,
      300_000,
    );
    const summary = await text('dialog[open] [role=status].ok');
    await page.click(t('window.close'));
    return summary;
  });
  await check('envía y recibe «Aceptado»', async () => submit('ACCEPTED'));
  await check('envía y recibe «Respuesta incorrecta»', async () => {
    await page.fill(EDITOR, solution('return false;'));
    return submit('WRONG_ANSWER');
  });
  await check('añade el caso fallido a mis casos una sola vez', async () => {
    const before = await count('.cases [role=tab]');
    await page.click(t('result.add'));
    await page.until(`document.querySelectorAll('.cases [role=tab]').length === ${before + 1}`, 'caso añadido', 5000);
    expect(
      await page.evaluate(`[...document.querySelectorAll('.result button')]
        .some((b) => b.disabled && b.textContent.trim() === ${JSON.stringify(t('result.added'))})`),
      'se puede añadir otra vez',
    );
    return `${before + 1} casos propios`;
  });
  await check('envía una solución O(n²) y recibe «Tiempo límite excedido»', async () => {
    await page.fill(EDITOR, solution(QUADRATIC));
    return submit('TIME_LIMIT');
  });
  await check('lista los envíos y carga el primero en el editor', async () => {
    await page.click(t('leet.submissions'));
    await page.until(`document.querySelectorAll('aside .list button').length === 3`, 'tres envíos', 5000);
    await page.evaluate(`[...document.querySelectorAll('aside .list button')].at(-1).click()`);
    await page.click(t('submissions.load'));
    await page.until(`document.querySelector('${EDITOR}').textContent.includes('Arrays.sort(arr);')`, 'código cargado');
  });
  // Las métricas las llena «Ejecutar main».
  await check('ejecuta main y muestra tiempo y memoria', async () => {
    await more(t('leet.main'));
    await page.until(`document.body.textContent.includes('main-42')`, 'salida de main', 60_000);
    await more(t('panel.performance'));
    const shown = await page.until(
      `[...document.querySelectorAll('.dock-body:not(.hidden)')].map((e) => e.innerText).join(' ').replace(/\\s+/g, ' ').trim()`,
      'métricas',
    );
    expect(/\d+([.,]\d+)? ?(ms|s)\b/.test(shown) && /MB/.test(shown), shown);
    await page.click(t('panel.result'));
    return shown.slice(0, 90);
  });
  await check('guarda dos versiones y las compara', async () => {
    const save = async () => {
      await more(t('leet.versions'));
      await page.click(t('action.saveVersion'));
    };
    await save();
    await page.click(t('window.close'));
    await page.fill(EDITOR, solution(SLOWER));
    await save();
    await page.click(t('action.compare'));
    await page.until(`document.querySelectorAll('dialog[open] fieldset input').length >= 2`, 'candidatas');
    await page.evaluate(`(() => { const boxes = [...document.querySelectorAll('dialog[open] fieldset input')];
      boxes.forEach((box, i) => { if (box.checked !== i >= boxes.length - 2) box.click(); }); })()`);
    await page.evaluate(`document.querySelector('dialog[open] button.compare').click()`);
    const done = t('compare.done', '5');
    await page.until(
      `document.querySelector('dialog[open] [role=status]').textContent.includes(${JSON.stringify(done)})`,
      'comparación',
      180_000,
    );
    const rows = await page.evaluate(
      `[...document.querySelectorAll('dialog[open] tbody tr')].map((r) => [...r.cells].map((c) => c.textContent.trim()).join(' | '))`,
    );
    expect(rows.length === 2, rows.join(' // '));
    await page.click(t('window.close'));
    return rows.join(' // ');
  });
  await check('en Kotlin, «Ejecutar» y «Enviar» funcionan', async () => {
    const language = (value, file) =>
      page
        .evaluate(`(() => { const s = document.querySelector('select[aria-label="${t('label.language')}"]');
          s.value = '${value}'; s.dispatchEvent(new Event('change', { bubbles: true })); return true; })()`)
        .then(() => page.until(`document.querySelector('.editor-card .tabbar').textContent.includes('${file}')`, file));
    await language('KOTLIN', 'Solution.kt');
    await page.fill(EDITOR, KOTLIN);
    await launch({ ctrl: true }, 180_000);
    // El caso añadido desde el juez es uno más.
    const headline = await text('[data-headline]');
    expect(headline === t('result.passed'), `${headline} · ${await text('.result')}`.slice(0, 300));
    const detail = await submit('ACCEPTED');
    await language('JAVA', 'Solution.java');
    return detail;
  });
  await check('ayuda y ajustes (F1, tamaño de letra)', async () => {
    await page.press('F1');
    await page.until(`document.querySelectorAll('dialog[open] [role=option]').length === 10`, 'diez temas', 5000);
    await page.click(t('window.close'));
    await page.click(t('action.settings'));
    await page.fill('dialog[open] input[type=number]', '16');
    await page.click(t('window.close'));
    await page.until(`getComputedStyle(document.querySelector('.editor-card .editor')).fontSize === '16px'`, 'letra');
    await page.sleep(300);
    expect(JSON.stringify(json('workspace/config.json')).includes('16'), 'config.json');
  });
  await check('cierra guardando', async () => {
    await page.fill(EDITOR, solution(GOOD) + '// e2e-fin\n');
    await page.click(t('window.close'));
    await page.until(`document.body.textContent.includes('Leet Mode')`, 'lanzador', 10_000);
  });
}

async function reopen() {
  await check('al reabrir conserva código, versiones, casos, juez y envíos', async () => {
    const [saved] = sessions();
    expect(saved.code.includes('// e2e-fin'), 'el código no se guardó');
    expect(saved.versions.length === 2, `versiones: ${saved.versions.length}`);
    expect(saved.cases.length === 3, `casos: ${saved.cases.length}`);
    const judge = json(`workspace/judge/${saved.id}.json`);
    expect(judge.cases.length === 145, `casos juez: ${judge.cases.length}`);
    expect(json('workspace/state.json').cleanExit === true, 'cierre no anotado');
    await page.click('Leet Mode');
    await page.until(`!!document.querySelector('dialog[open], ${EDITOR}')`, 'sesión');
    await page.sleep(300);
    if (await page.evaluate(`!!document.querySelector('dialog[open]')`)) await page.click(t('action.open'));
    await page.until(`document.querySelector('${EDITOR}')?.textContent.includes('e2e-fin')`, 'código guardado');
    await page.click(t('leet.submissions'));
    await page.until(`document.querySelectorAll('aside .list button').length === 4`, 'cuatro envíos', 5000);
  });
  await check('registra ejecuciones y envíos en el historial', async () => {
    const db = new DatabaseSync(join(folder, 'workspace/history.db'), { readOnly: true });
    const total = db.prepare('SELECT COUNT(*) AS total FROM executions').get().total;
    const sent = db.prepare("SELECT COUNT(*) AS total FROM executions WHERE kind = 'submit'").get().total;
    db.close();
    expect(sent === 4, `envíos: ${sent}`);
    expect(total > sent, `filas: ${total}`);
    return `${total} filas, ${sent} envíos`;
  });
}

async function onli() {
  const project = (name) => join(folder, 'proyecto', name);
  await check('OnliCode abre un proyecto reciente', async () => {
    await page.click('OnliCode');
    await page.click(t('action.open'));
    await page.until(`document.querySelectorAll('[role=treeitem]').length >= 2`, 'explorador');
  });
  for (const [file, output] of [
    ['Main.java', 'salida-java-42'],
    ['script.py', 'salida-python-42'],
  ]) {
    await check(`ejecuta ${file}`, async () => {
      await page.click(file);
      const prefix = output.slice(0, -2);
      await page.until(`document.querySelector('.cm-content')?.textContent.includes('${prefix}')`, 'archivo abierto');
      await page.press('Enter', { ctrl: true });
      await page.until(`document.body.textContent.includes('${output}')`, output, 60_000);
    });
  }
  await check('escribe una nota, la guarda y la previsualiza', async () => {
    await page.press('N', { ctrl: true, shift: true });
    await page.until(`!!document.querySelector('.source .cm-content')`, 'panel de notas');
    await page.fill('.source .cm-content', '# Título e2e\n\n- [ ] tarea\n');
    const end = Date.now() + 5000;
    while (!(existsSync(project('notes.md')) && readFileSync(project('notes.md'), 'utf8').includes('Título e2e'))) {
      expect(Date.now() < end, 'notes.md no se escribió');
      await page.sleep(100);
    }
    await page.click(t('onlicode.modePreview'));
    await page.until(`document.querySelector('.preview h1')?.textContent === 'Título e2e'`, 'vista previa', 5000);
  });
}

async function compat() {
  await check('abre datos anteriores y los conserva', async () => {
    const kept = (s) =>
      JSON.stringify({
        cases: s.cases.map((c) => [c.name, c.input, c.expected]),
        versions: s.versions.map((v) => [v.name, v.code]),
        notes: s.notes ?? '',
      });
    const before = sessions();
    await page.click('Leet Mode');
    await page.until(`!!document.querySelector('dialog[open], ${EDITOR}')`, 'sesiones');
    await page.sleep(500);
    if (await page.evaluate(`!!document.querySelector('dialog[open]')`)) await page.click(t('action.open'));
    await page.until(`document.querySelector('${EDITOR}')?.textContent.length > 0`, 'editor');
    await page.evaluate(`document.querySelector('${EDITOR}').focus()`);
    await page.press('End', { ctrl: true });
    await page.send('Input.insertText', { text: '\n// editado-en-rust' });
    await page.press('s', { ctrl: true });
    await page.sleep(1200);
    const after = sessions();
    expect(after.length === before.length, 'cambió el número de sesiones');
    const edited = after.find((s) => s.code.includes('editado-en-rust'));
    expect(edited, 'el cambio no se guardó');
    for (const old of before) {
      const now = after.find((s) => s.id === old.id);
      expect(now && kept(now) === kept(old), `cambiaron casos, versiones o notas de «${old.name}»`);
      const same = old.id === edited.id ? now.code.startsWith(old.code.trimEnd()) : now.code === old.code;
      expect(same, `cambió el código de «${old.name}»`);
    }
    return after.map((s) => `${s.name}: ${s.cases.length} casos, ${s.versions.length} versiones, notas ${(s.notes ?? '').length}`).join(' · ');
  });
}

await { leet, reopen, onli, compat }[stage]();
await check('sin errores en la consola de la página', async () => expect(!page.errors.length, page.errors.join(' · ')));
// Al cerrarse la aplicación la conexión se corta: el error es lo esperado.
await quit().catch(() => {});
page.close();
process.exit(failures ? 1 : 0);
