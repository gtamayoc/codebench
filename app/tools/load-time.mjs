// Imprime el instante (ms desde la época Unix) en que la página de la WebView2 terminó de cargar.
// Uso: node load-time.mjs <puerto de depuración remota>   (lo llama measure.ps1)
const port = Number(process.argv[2]);
const deadline = Date.now() + 30_000;
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function findPage() {
  while (Date.now() < deadline) {
    try {
      const targets = await (await fetch(`http://127.0.0.1:${port}/json/list`)).json();
      const page = targets.find((t) => t.type === 'page' && t.url.startsWith('http://tauri.localhost'));
      if (page) return page;
    } catch {
      // El puerto aún no está abierto.
    }
    await sleep(50);
  }
  throw new Error('no apareció la página');
}

const page = await findPage();
const socket = new WebSocket(page.webSocketDebuggerUrl);
await new Promise((resolve, reject) => {
  socket.onopen = resolve;
  socket.onerror = reject;
});

let id = 0;
function evaluate(expression) {
  const request = ++id;
  socket.send(JSON.stringify({ id: request, method: 'Runtime.evaluate', params: { expression, returnByValue: true } }));
  return new Promise((resolve) => {
    socket.addEventListener('message', function listener(event) {
      const message = JSON.parse(event.data);
      if (message.id !== request) return;
      socket.removeEventListener('message', listener);
      resolve(message.result.result.value);
    });
  });
}

let loaded = 0;
while (!loaded) {
  if (Date.now() > deadline) throw new Error('la página no terminó de cargar');
  loaded = await evaluate(
    `(() => { const n = performance.getEntriesByType('navigation')[0];
       return n && n.loadEventEnd > 0 ? performance.timeOrigin + n.loadEventEnd : 0; })()`,
  );
  if (!loaded) await sleep(50);
}
socket.close();
console.log(Math.round(loaded));
