import type { handlers } from './handlers';

const ROOT = 'C:\\demo\\workspace\\onlicode-projects\\algoritmos';

const TEXT = `# Notas del proyecto

Repaso de **colecciones** y *complejidad*. Ver [la guía](https://docs.oracle.com/).

## Pendiente

- [x] Recorrer la lista
- [ ] Medir con 1.000 elementos

> La media es O(1) por inserción.

\`\`\`
for (int n : numbers) total += n;
\`\`\`

| Estructura | Búsqueda |
| --- | --- |
| HashMap | O(1) |
`;

const HTML = `<h1>Notas del proyecto</h1>
<p>Repaso de <b>colecciones</b> y <i>complejidad</i>. Ver <a href="https://docs.oracle.com/">la guía</a>.</p>
<h2>Pendiente</h2>
<ul>
<li><a href="task:6">[x]</a> Recorrer la lista
</li>
<li><a href="task:7">[ ]</a> Medir con 1.000 elementos
</li></ul>
<blockquote>
<p>La media es O(1) por inserción.</p>
</blockquote>
<pre><code>for (int n : numbers) total += n;</code></pre>
<table><tr><th>Estructura</th><th>Búsqueda</th></tr><tr><td>HashMap</td><td>O(1)</td></tr></table>
`;

const note = (name: string, root: boolean, content: string) => ({
  path: root ? `${ROOT}\\${name}` : `${ROOT}\\notes\\${name}`,
  name,
  root,
  content,
  error: null,
  savedAt: new Date(2026, 10, 26, 16, 5).getTime(),
});

export const notesHandlers: typeof handlers = {
  notes_look: (_, query) => ({ light: query.has('light'), editorFont: null, viewFont: null }),
  list_notes: () => [note('notes.md', true, TEXT), note('apuntes.md', false, '# Apuntes\n')],
  render_markdown: () => HTML,
  save_note: () => Date.now(),
  task_box: (args) => String(args.source).indexOf('[ ]') + 1,
};
