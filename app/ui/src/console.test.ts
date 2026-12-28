import { expect, test } from 'vitest';
import { ConsoleBuffer, MAX_CHARS, MAX_LINES, withSources } from './lib/console.svelte';

test('une fragmentos en líneas y conserva el color de cada parte', () => {
  const buffer = new ConsoleBuffer();
  buffer.append('out', 'ho');
  buffer.append('out', 'la\r\nad');
  buffer.append('err', 'iós');
  buffer.closingLine('ok', 'Fin');
  expect(buffer.lines.map((l) => l.segments.map((s) => `${s.kind}:${s.text}`))).toEqual([
    ['out:hola'],
    ['out:ad', 'err:iós'],
    ['ok:Fin'],
  ]);
  expect(buffer.text()).toBe('hola\nadiós\nFin\n');
});

test('solo conserva las últimas líneas y los últimos 64 KiB', () => {
  const buffer = new ConsoleBuffer();
  for (let i = 0; i < MAX_LINES + 50; i++) buffer.line('out', `${i}`);
  expect(buffer.lines).toHaveLength(MAX_LINES);
  expect(buffer.lines[0].segments[0].text).toBe('50');
  expect(buffer.trimmed).toBe(true);
  buffer.clear();
  expect(buffer.trimmed).toBe(false);
  buffer.append('out', 'x'.repeat(MAX_CHARS * 3));
  expect(buffer.text().length).toBeLessThanOrEqual(MAX_CHARS);
});

test('reconoce las referencias a líneas de Java, Kotlin y Python', () => {
  const found = withSources('at A.f(A.java:3) B.kt:12 File "C:\\p\\x.py", line 4, in <module>')
    .flatMap((piece) => (piece.source ? [piece.source] : []));
  expect(found).toEqual([
    { file: 'A.java', line: 3 },
    { file: 'B.kt', line: 12 },
    { file: 'C:\\p\\x.py', line: 4 },
  ]);
});
