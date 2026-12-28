/** La ayuda sin conexión: las páginas de `ayuda/`, incluidas en la app, y su búsqueda (como `help/` en Java). */
const ORDER = [
  'inicio.html',
  'atajos.html',
  'leet.html',
  'onlicode.html',
  'versiones-java.html',
  'java-8.html',
  'java-9-10.html',
  'java-11.html',
  'java-14-17.html',
  'java-21.html',
];
const SNIPPET_LENGTH = 140;
const CONTEXT_BEFORE = 50;
/** `\s` de Java: solo los espacios ASCII. */
const SPACES = /[ \t\n\v\f\r]+/g;

export interface Topic {
  file: string;
  title: string;
  html: string;
  text: string;
}

export interface Hit {
  topic: Topic;
  snippet: string;
  score: number;
}

const decode = (text: string) =>
  text
    .replaceAll('&lt;', '<')
    .replaceAll('&gt;', '>')
    .replaceAll('&quot;', '"')
    .replaceAll('&#39;', "'")
    .replaceAll('&amp;', '&');

/** `String.trim()` de Java: quita los caracteres hasta el espacio. */
const trim = (text: string) => text.replace(/^[\0- ]+|[\0- ]+$/g, '');

export function parsePage(file: string, html: string): Topic {
  const title = /<title>([\s\S]*?)<\/title>/i.exec(html);
  const body = html.replace(/<head>[\s\S]*?<\/head>/gi, ' ').replace(/<[^>]+>/g, ' ');
  return { file, title: title ? trim(decode(title[1])) : '', html, text: trim(decode(body).replace(SPACES, ' ')) };
}

const pages = import.meta.glob<string>('../../../../ayuda/*.html', { query: '?raw', import: 'default', eager: true });

const rank = (file: string) => {
  const index = ORDER.indexOf(file);
  return index < 0 ? ORDER.length : index;
};

export const topics: Topic[] = Object.entries(pages)
  .map(([path, html]) => parsePage(path.slice(path.lastIndexOf('/') + 1), html))
  .sort((a, b) => rank(a.file) - rank(b.file) || a.file.localeCompare(b.file));

/** Sin acentos ni mayúsculas, carácter a carácter: las posiciones siguen valiendo en el texto original. */
export function fold(text: string): string {
  let folded = '';
  for (let i = 0; i < text.length; i++) {
    const base = text[i].normalize('NFD').replace(/\p{M}/gu, '');
    folded += (base ? base[0] : text[i]).toLowerCase()[0];
  }
  return folded;
}

const count = (haystack: string, word: string) => haystack.split(word).length - 1;

function snippet(text: string, position: number): string {
  const start = position < 0 ? 0 : Math.max(0, position - CONTEXT_BEFORE);
  const end = Math.min(text.length, start + SNIPPET_LENGTH);
  return `${start > 0 ? '… ' : ''}${trim(text.slice(start, end))}${end < text.length ? ' …' : ''}`;
}

/** Los temas que contienen todas las palabras, de más a menos coincidencias. */
export function search(pool: Topic[], query: string): Hit[] {
  const words = fold(query).split(SPACES).filter(Boolean);
  const hits: Hit[] = [];
  if (!words.length) return hits;
  for (const topic of pool) {
    const title = fold(topic.title);
    const body = fold(topic.text);
    let score = 0;
    let first = -1;
    const all = words.every((word) => {
      const inTitle = count(title, word);
      const inBody = count(body, word);
      score += inTitle * 5 + Math.min(inBody, 20);
      if (first < 0 && inBody > 0) first = body.indexOf(word);
      return inTitle + inBody > 0;
    });
    if (all) hits.push({ topic, snippet: snippet(topic.text, first), score });
  }
  return hits.sort((a, b) => b.score - a.score);
}
