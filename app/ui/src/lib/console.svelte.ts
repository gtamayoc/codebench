/** Contenido de una consola: distingue por color salida, errores y mensajes de la aplicación. */
export type ConsoleKind = 'out' | 'err' | 'info' | 'ok' | 'warning' | 'error';

export interface Segment {
  kind: ConsoleKind;
  text: string;
}

export interface Line {
  id: number;
  segments: Segment[];
}

export const MAX_LINES = 2_000;
export const MAX_CHARS = 64 * 1024;

const length = (line: Line) => line.segments.reduce((total, s) => total + s.text.length, 1);

export class ConsoleBuffer {
  /** Las líneas no se modifican: cambiar una crea otra, y solo esa se vuelve a pintar. */
  lines = $state.raw<Line[]>([]);
  trimmed = $state(false);
  #next = 0;
  /** La última línea aún no acabó en salto. */
  #open = false;
  #chars = 0;

  get isEmpty(): boolean {
    return this.lines.length === 0;
  }

  text(): string {
    const full = this.lines.map((line) => line.segments.map((s) => s.text).join('')).join('\n');
    return this.#open || !full ? full : `${full}\n`;
  }

  clear(): void {
    this.lines = [];
    this.trimmed = false;
    this.#open = false;
    this.#chars = 0;
  }

  append(kind: ConsoleKind, text: string): void {
    const clean = text.replaceAll('\r', '');
    if (!clean) return;
    const lines = this.lines.slice();
    const parts = clean.slice(-MAX_CHARS * 2).split('\n');
    for (let i = 0; i < parts.length; i++) {
      const last = i === parts.length - 1;
      // Tras el último salto no hay línea nueva hasta que llegue texto.
      if (last && !parts[i]) break;
      if (this.#open && lines.length) {
        const current = lines[lines.length - 1];
        const segments = current.segments.slice();
        const tail = segments[segments.length - 1];
        if (tail && tail.kind === kind) {
          segments[segments.length - 1] = { kind, text: tail.text + parts[i] };
        } else if (parts[i]) {
          segments.push({ kind, text: parts[i] });
        }
        lines[lines.length - 1] = { id: current.id, segments };
        this.#chars += parts[i].length;
      } else {
        lines.push({ id: this.#next++, segments: [{ kind, text: parts[i] }] });
        this.#chars += parts[i].length + 1;
      }
      this.#open = last;
    }
    this.lines = this.#trim(lines);
  }

  line(kind: ConsoleKind, text: string): void {
    this.append(kind, `${text}\n`);
  }

  /** Última línea de una ejecución: en su propia línea aunque la salida no acabe en salto. */
  closingLine(kind: ConsoleKind, text: string): void {
    this.#open = false;
    this.line(kind, text);
  }

  #trim(lines: Line[]): Line[] {
    let drop = 0;
    while (lines.length - drop > MAX_LINES || (this.#chars > MAX_CHARS && lines.length - drop > 1)) {
      this.#chars -= length(lines[drop]);
      drop++;
    }
    let kept = drop ? lines.slice(drop) : lines;
    // Una única línea enorme no tiene un corte limpio: se corta por caracteres.
    if (this.#chars > MAX_CHARS && kept.length === 1) {
      let excess = this.#chars - MAX_CHARS;
      const segments = kept[0].segments.slice();
      while (excess > 0 && segments.length) {
        const cut = Math.min(excess, segments[0].text.length);
        segments[0] = { kind: segments[0].kind, text: segments[0].text.slice(cut) };
        excess -= cut;
        if (!segments[0].text) segments.shift();
        if (!cut) break;
      }
      kept = [{ id: kept[0].id, segments }];
      this.#chars = length(kept[0]);
      drop++;
    }
    if (drop) this.trimmed = true;
    return kept;
  }
}

export type Piece = { text: string; source?: { file: string; line: number } };

/** `Main.java:3`, `Solution.kt:12` y `File "x.py", line 4`. */
const SOURCE = /([\w$-]+\.(?:java|kt)):(\d+)|File "([^"]+)", line (\d+)/g;

export function withSources(text: string): Piece[] {
  const pieces: Piece[] = [];
  let done = 0;
  for (const match of text.matchAll(SOURCE)) {
    if (match.index > done) pieces.push({ text: text.slice(done, match.index) });
    pieces.push({
      text: match[0],
      source: { file: match[1] ?? match[3], line: Number(match[2] ?? match[4]) },
    });
    done = match.index + match[0].length;
  }
  if (done < text.length) pieces.push({ text: text.slice(done) });
  return pieces;
}
