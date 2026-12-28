// Capturas de la interfaz en Edge sin ventana, con el núcleo simulado (ui/mock.html).
//   node tools/capture.mjs <carpeta> <nombre>:<ancho>x<alto>:<consulta> ...
import { spawn } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createServer } from 'vite';

const edge = 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';
const app = fileURLToPath(new URL('..', import.meta.url));
const [folder, ...shots] = process.argv.slice(2);
if (!shots.length) throw new Error('Uso: capture.mjs <carpeta> <nombre>:<ancho>x<alto>:<consulta> ...');
mkdirSync(folder, { recursive: true });

const sleep = (ms) => new Promise((done) => setTimeout(done, ms));

const server = await createServer({
  configFile: join(app, 'vite.config.ts'),
  root: join(app, 'ui'),
  server: { port: 1421, strictPort: true },
  logLevel: 'error',
});
await server.listen();

// Perfil propio y desechable: no toca el Edge del usuario.
const profile = mkdtempSync(join(tmpdir(), 'codebench-capture-'));
const browser = spawn(edge, [
  '--headless=new',
  '--disable-gpu',
  '--no-first-run',
  '--hide-scrollbars',
  '--remote-debugging-port=0',
  `--user-data-dir=${profile}`,
  'about:blank',
]);

/** Cliente mínimo del protocolo DevTools sobre una pestaña. */
async function connect() {
  const file = join(profile, 'DevToolsActivePort');
  for (let i = 0; !existsSync(file) && i < 100; i++) await sleep(100);
  const port = readFileSync(file, 'utf8').split('\n')[0];
  const targets = await (await fetch(`http://127.0.0.1:${port}/json/list`)).json();
  const socket = new WebSocket(targets.find((target) => target.type === 'page').webSocketDebuggerUrl);
  await new Promise((done, failed) => {
    socket.onopen = done;
    socket.onerror = failed;
  });
  const pending = new Map();
  let next = 0;
  socket.onmessage = ({ data }) => {
    const message = JSON.parse(data);
    if (message.method === 'Runtime.exceptionThrown') {
      console.error(message.params.exceptionDetails.exception?.description);
    }
    pending.get(message.id)?.(message);
    pending.delete(message.id);
  };
  return (method, params = {}) =>
    new Promise((done, failed) => {
      const id = ++next;
      pending.set(id, (message) => (message.error ? failed(new Error(message.error.message)) : done(message.result)));
      socket.send(JSON.stringify({ id, method, params }));
    });
}

try {
  const send = await connect();
  const evaluate = async (expression) =>
    (await send('Runtime.evaluate', { expression, returnByValue: true })).result.value;
  await send('Runtime.enable');
  for (const shot of shots) {
    const [name, size, ...rest] = shot.split(':');
    const [width, height] = size.split('x').map(Number);
    await send('Emulation.setDeviceMetricsOverride', { width, height, deviceScaleFactor: 1, mobile: false });
    await send('Page.navigate', { url: `http://localhost:1421/mock.html?${rest.join(':')}` });
    await sleep(100);
    for (let i = 0; i < 150 && !(await evaluate('window.__ready === true')); i++) await sleep(100);
    await sleep(300);
    const { data } = await send('Page.captureScreenshot', { format: 'png' });
    const out = resolve(folder, `${name}.png`);
    writeFileSync(out, Buffer.from(data, 'base64'));
    const report = await evaluate("document.querySelector('[data-report]')?.textContent ?? ''");
    console.log(out + (report ? `\n${report}` : ''));
  }
} finally {
  browser.kill();
  await server.close();
  await sleep(500);
  rmSync(profile, { recursive: true, force: true, maxRetries: 10, retryDelay: 300 });
}
process.exit(0);
