/** Acciones de la barra de formato, como `notes/MarkdownFormat.java`. Las posiciones son las del editor. */
export type Action =
  | 'heading'
  | 'bold'
  | 'italic'
  | 'strike'
  | 'inlineCode'
  | 'list'
  | 'task'
  | 'link'
  | 'quote'
  | 'table'
  | 'codeBlock';

export interface Edit {
  text: string;
  selStart: number;
  selEnd: number;
}

const URL = 'https://';
const FENCE = '```';

const edit = (text: string, selStart: number, selEnd: number): Edit => ({ text, selStart, selEnd });

/** `lastIndexOf` de Java: con un inicio negativo no encuentra nada. */
const lineStartAt = (text: string, at: number) => (at > 0 ? text.lastIndexOf('\n', at - 1) + 1 : 0);

const lineEndAt = (text: string, at: number) => {
  const found = text.indexOf('\n', at);
  return found < 0 ? text.length : found;
};

function wrap(text: string, from: number, to: number, marker: string, placeholder: string): Edit {
  if (from === to) {
    const out = text.slice(0, from) + marker + placeholder + marker + text.slice(from);
    const inner = from + marker.length;
    return edit(out, inner, inner + placeholder.length);
  }
  const out = text.slice(0, from) + marker + text.slice(from, to) + marker + text.slice(to);
  return edit(out, from + marker.length, to + marker.length);
}

/** Ninguno, #, ##, ### y vuelta a ninguno. */
function heading(text: string, at: number): Edit {
  const lineStart = lineStartAt(text, at);
  const lineEnd = lineEndAt(text, lineStart);
  const line = text.slice(lineStart, lineEnd);
  const found = /^(#{1,6})[ \t]+/.exec(line);
  const oldPrefix = found ? found[0].length : 0;
  const level = found && found[1].length <= 3 ? found[1].length : 0;
  const next = level === 3 ? 0 : level + 1;
  const prefix = next === 0 ? '' : `${'#'.repeat(next)} `;
  const out = text.slice(0, lineStart) + prefix + line.slice(oldPrefix) + text.slice(lineEnd);
  const caret = lineStart + prefix.length + Math.max(0, at - lineStart - oldPrefix);
  return edit(out, caret, caret);
}

/** Añade el prefijo a cada línea de la selección que no lo tenga. */
function prefixLines(text: string, from: number, to: number, prefix: string): Edit {
  const firstStart = lineStartAt(text, from);
  // Una selección que acaba justo tras un salto de línea no incluye la línea siguiente.
  const last = to > from && text[to - 1] === '\n' ? to - 1 : to;
  const lastEnd = lineEndAt(text, last);
  let out = text.slice(0, firstStart);
  let pos = firstStart;
  let shift = 0;
  let caret = from;
  let caretSet = false;
  for (;;) {
    const lineEnd = lineEndAt(text, pos);
    const line = text.slice(pos, lineEnd);
    const add = line.startsWith(prefix) ? 0 : prefix.length;
    if (from === to && !caretSet && from <= lineEnd) {
      caret = from + shift + add;
      caretSet = true;
    }
    out += (add ? prefix : '') + line;
    shift += add;
    if (lineEnd >= lastEnd) break;
    out += '\n';
    pos = lineEnd + 1;
  }
  out += text.slice(lastEnd);
  return from === to ? edit(out, caret, caret) : edit(out, firstStart, lastEnd + shift);
}

function link(text: string, from: number, to: number, placeholder: string): Edit {
  const label = from === to ? placeholder : text.slice(from, to);
  const out = `${text.slice(0, from)}[${label}](${URL})${text.slice(to)}`;
  const url = from + 1 + label.length + 2;
  return edit(out, url, url + URL.length);
}

function table(text: string, at: number, placeholder: string): Edit {
  const lead = at > 0 && text[at - 1] !== '\n' ? '\n' : '';
  const block = `${lead}| ${placeholder} | ${placeholder} |\n| --- | --- |\n|  |  |\n`;
  const header = at + lead.length + 2;
  return edit(text.slice(0, at) + block + text.slice(at), header, header + placeholder.length);
}

function codeBlock(text: string, from: number, to: number, placeholder: string): Edit {
  const body = from === to ? placeholder : text.slice(from, to);
  const lead = from > 0 && text[from - 1] !== '\n' ? '\n' : '';
  const tail = to < text.length && text[to] !== '\n' ? '\n' : '';
  const out = `${text.slice(0, from)}${lead}${FENCE}\n${body}\n${FENCE}${tail}${text.slice(to)}`;
  const start = from + lead.length + FENCE.length + 1;
  return edit(out, start, start + body.length);
}

export function apply(action: Action, text: string, from: number, to: number, placeholder: string): Edit {
  switch (action) {
    case 'bold':
      return wrap(text, from, to, '**', placeholder);
    case 'italic':
      return wrap(text, from, to, '*', placeholder);
    case 'strike':
      return wrap(text, from, to, '~~', placeholder);
    case 'inlineCode':
      return wrap(text, from, to, '`', placeholder);
    case 'heading':
      return heading(text, from);
    case 'list':
      return prefixLines(text, from, to, '- ');
    case 'task':
      return prefixLines(text, from, to, '- [ ] ');
    case 'quote':
      return prefixLines(text, from, to, '> ');
    case 'link':
      return link(text, from, to, placeholder);
    case 'table':
      return table(text, to, placeholder);
    case 'codeBlock':
      return codeBlock(text, from, to, placeholder);
  }
}
