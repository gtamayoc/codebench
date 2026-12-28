/** Rangos de Markdown del texto fuente, como `notes/MarkdownSpans.java`, para colorear el editor de notas. */
export type Kind =
  | 'heading'
  | 'bold'
  | 'italic'
  | 'strike'
  | 'code'
  | 'codeBlock'
  | 'link'
  | 'quote'
  | 'rule'
  | 'listMark'
  | 'taskBox';

export interface Span {
  start: number;
  end: number;
  kind: Kind;
}

// `\s` de Java: solo los espacios ASCII.
const S = '[ \\t\\n\\v\\f\\r]';
const HEADING = new RegExp(`^${S}*(#{1,6})(?:(${S}+)(.*))?$`);
const RULE = new RegExp(`^${S}*-{3,}${S}*$`);
const FENCE = new RegExp(`^${S}*\`\`\`.*$`);
const FENCE_END = new RegExp(`^${S}*\`\`\`${S}*$`);
const QUOTE = new RegExp(`^(${S}*>${S}?)(.*)$`);
const ITEM = new RegExp(`^(${S}*)([-*]|\\d+\\.)(${S}+)(.*)$`);
const TASK = new RegExp(`^\\[([ xX])\\](?:(${S}+)(.*))?$`);
/** `Character.isWhitespace`. */
const WHITE = /[\t-\r\x1c- \u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]/;

export function findSpans(source: string): Span[] {
  const spans: Span[] = [];
  let lineStart = 0;
  let fenceStart = -1;
  for (;;) {
    const newline = source.indexOf('\n', lineStart);
    const lineEnd = newline < 0 ? source.length : newline;
    const contentEnd = lineEnd > lineStart && source[lineEnd - 1] === '\r' ? lineEnd - 1 : lineEnd;
    const content = source.slice(lineStart, contentEnd);
    if (fenceStart >= 0) {
      if (FENCE_END.test(content)) {
        spans.push({ start: fenceStart, end: contentEnd, kind: 'codeBlock' });
        fenceStart = -1;
      }
    } else if (FENCE.test(content)) {
      fenceStart = lineStart;
    } else {
      line(source, lineStart, contentEnd, spans);
    }
    if (newline < 0) break;
    lineStart = newline + 1;
  }
  if (fenceStart >= 0) spans.push({ start: fenceStart, end: source.length, kind: 'codeBlock' });
  return spans;
}

function line(source: string, start: number, end: number, spans: Span[]): void {
  const content = source.slice(start, end);
  if (RULE.test(content)) {
    spans.push({ start, end, kind: 'rule' });
    return;
  }
  const heading = HEADING.exec(content);
  if (heading) {
    spans.push({ start, end, kind: 'heading' });
    if (heading[3] !== undefined) inline(source, end - heading[3].length, end, spans);
    return;
  }
  const quote = QUOTE.exec(content);
  if (quote) {
    spans.push({ start, end, kind: 'quote' });
    inline(source, start + quote[1].length, end, spans);
    return;
  }
  const item = ITEM.exec(content);
  if (item) {
    const mark = start + item[1].length;
    spans.push({ start: mark, end: mark + item[2].length, kind: 'listMark' });
    const body = mark + item[2].length + item[3].length;
    const task = TASK.exec(item[4]);
    if (task) {
      spans.push({ start: body, end: body + 3, kind: 'taskBox' });
      if (task[3] !== undefined) inline(source, end - task[3].length, end, spans);
    } else {
      inline(source, body, end, spans);
    }
    return;
  }
  inline(source, start, end, spans);
}

function inline(s: string, from: number, to: number, spans: Span[]): void {
  let i = from;
  while (i < to) {
    const next = token(s, i, to, spans);
    i = next > i ? next : i + 1;
  }
}

function token(s: string, i: number, to: number, spans: Span[]): number {
  const c = s[i];
  const add = (end: number, kind: Kind) => {
    spans.push({ start: i, end, kind });
    return end;
  };
  if (c === '`') {
    const close = s.indexOf('`', i + 1);
    if (close > i + 1 && close < to) return add(close + 1, 'code');
  } else if (c === '[') {
    const labelEnd = s.indexOf(']', i + 1);
    if (labelEnd >= 0 && labelEnd + 1 < to && s[labelEnd + 1] === '(') {
      const urlEnd = s.indexOf(')', labelEnd + 2);
      if (urlEnd >= 0 && urlEnd < to) return add(urlEnd + 1, 'link');
    }
  } else if (to - i >= 2 && (s.startsWith('**', i) || s.startsWith('~~', i))) {
    const close = s.indexOf(c + c, i + 2);
    if (close > i + 2 && close + 2 <= to) return add(close + 2, c === '*' ? 'bold' : 'strike');
  } else if (c === '*' && i + 1 < to && !WHITE.test(s[i + 1])) {
    for (let k = i + 2; k < to; k++) {
      if (s[k] === '*' && s[k - 1] !== '*' && !WHITE.test(s[k - 1]) && (k + 1 >= to || s[k + 1] !== '*')) {
        return add(k + 1, 'italic');
      }
    }
  }
  return i;
}
