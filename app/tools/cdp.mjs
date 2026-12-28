// Maneja la WebView2 del .exe por su puerto de depuración remota: todo ocurre dentro de la página, sin tocar el ratón
// ni el teclado de Windows. Lo usan open-leet.mjs y e2e.mjs.
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

export async function connect(port, timeout = 30_000) {
  const deadline = Date.now() + timeout;
  let page;
  while (!page) {
    if (Date.now() > deadline) throw new Error('no apareció la página');
    try {
      const targets = await (await fetch(`http://127.0.0.1:${port}/json/list`)).json();
      page = targets.find((t) => t.type === 'page' && t.url.startsWith('http://tauri.localhost'));
    } catch {
      // El puerto aún no está abierto.
    }
    if (!page) await sleep(50);
  }
  const socket = new WebSocket(page.webSocketDebuggerUrl);
  await new Promise((resolve, reject) => {
    socket.onopen = resolve;
    socket.onerror = reject;
  });
  const waiting = new Map();
  const errors = [];
  let last = 0;
  socket.onmessage = ({ data }) => {
    const message = JSON.parse(data);
    if (message.method === 'Runtime.exceptionThrown') {
      const { exceptionDetails: details } = message.params;
      errors.push(details.exception?.description ?? details.text);
    }
    if (message.method === 'Runtime.consoleAPICalled' && message.params.type === 'error') {
      errors.push(message.params.args.map((a) => a.description ?? a.value).join(' '));
    }
    waiting.get(message.id)?.(message);
    waiting.delete(message.id);
  };
  socket.onclose = () => {
    for (const done of waiting.values()) done({ error: { message: 'la página se cerró' } });
    waiting.clear();
  };
  const send = (method, params = {}) =>
    new Promise((resolve, reject) => {
      if (socket.readyState !== WebSocket.OPEN) return reject(new Error('la página se cerró'));
      const id = ++last;
      waiting.set(id, (message) => (message.error ? reject(new Error(message.error.message)) : resolve(message.result)));
      socket.send(JSON.stringify({ id, method, params }));
    });
  await send('Runtime.enable');

  async function evaluate(expression) {
    const { result, exceptionDetails } = await send('Runtime.evaluate', {
      expression,
      returnByValue: true,
      awaitPromise: true,
    });
    if (exceptionDetails) throw new Error(exceptionDetails.exception?.description ?? exceptionDetails.text);
    return result.value;
  }

  /** Espera a que la expresión sea verdadera y la devuelve. */
  async function until(expression, what = expression, limit = 30_000) {
    const end = Date.now() + limit;
    for (;;) {
      const value = await evaluate(expression);
      if (value) return value;
      if (Date.now() > end) throw new Error(`no ocurrió: ${what}`);
      await sleep(50);
    }
  }

  // Busca por nombre accesible o texto: primero igual, después que lo contenga. Solo en el diálogo abierto, si hay.
  const find = (name) => `(() => {
    const root = [...document.querySelectorAll('dialog[open]')].at(-1) ?? document;
    const all = [...root.querySelectorAll('button, [role=button], [role=tab], [role=menuitem], [role=option], [role=treeitem]')]
      .filter((e) => !e.disabled && e.getClientRects().length);
    const named = (e) => e.getAttribute('aria-label') ?? e.textContent.trim();
    const name = ${JSON.stringify(name)};
    return all.find((e) => named(e) === name) ?? all.find((e) => named(e).includes(name));
  })()`;

  async function click(name) {
    await until(`(() => { const e = ${find(name)}; if (!e) return false; e.click(); return true; })()`, `botón «${name}»`);
  }

  const KEYS = { Enter: 13, Escape: 27, Tab: 9, F1: 112, F2: 113, a: 65, s: 83, End: 35, Home: 36 };

  async function press(key, { ctrl = false, shift = false } = {}) {
    const event = {
      key,
      code: key.length === 1 ? `Key${key.toUpperCase()}` : key,
      windowsVirtualKeyCode: KEYS[key],
      modifiers: (ctrl ? 2 : 0) | (shift ? 8 : 0),
    };
    const commands = ctrl && key === 'a' ? ['selectAll'] : undefined;
    const text = key === 'Enter' && !ctrl ? '\r' : undefined;
    await send('Input.dispatchKeyEvent', { type: text ? 'keyDown' : 'rawKeyDown', ...event, commands, text });
    await send('Input.dispatchKeyEvent', { type: 'keyUp', ...event });
  }

  /** Sustituye todo el contenido del control, como si se escribiera. */
  async function fill(selector, text) {
    await until(
      // Hasta que el control admita el foco: si no, el texto iría a parar a otro.
      `(() => { const e = document.querySelector(${JSON.stringify(selector)}); if (!e) return false; e.focus();
        return document.activeElement === e; })()`,
      `control ${selector}`,
    );
    await press('a', { ctrl: true });
    await send('Input.insertText', { text });
  }

  return { send, evaluate, until, click, press, fill, errors, sleep, close: () => socket.close() };
}
