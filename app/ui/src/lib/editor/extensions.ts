import { defaultKeymap, history, historyKeymap, indentLess, indentMore, insertNewlineKeepIndent } from '@codemirror/commands';
import { java } from '@codemirror/lang-java';
import { python } from '@codemirror/lang-python';
import { HighlightStyle, StreamLanguage, indentUnit, syntaxHighlighting } from '@codemirror/language';
import { kotlin } from '@codemirror/legacy-modes/mode/clike';
import { EditorState, type Extension } from '@codemirror/state';
import {
  EditorView,
  drawSelection,
  highlightActiveLine,
  highlightActiveLineGutter,
  keymap,
  lineNumbers,
  type KeyBinding,
} from '@codemirror/view';
import { tags } from '@lezer/highlight';

export type EditorLanguage = 'java' | 'kotlin' | 'python' | 'text';

export function languageOf(fileName: string): EditorLanguage {
  const lower = fileName.toLowerCase();
  if (lower.endsWith('.java')) return 'java';
  if (lower.endsWith('.kt') || lower.endsWith('.kts')) return 'kotlin';
  if (lower.endsWith('.py')) return 'python';
  return 'text';
}

export function languageExtension(language: EditorLanguage): Extension {
  if (language === 'java') return java();
  if (language === 'kotlin') return StreamLanguage.define(kotlin);
  if (language === 'python') return python();
  return [];
}

export function indentation(tabSize: number): Extension {
  return [EditorState.tabSize.of(tabSize), indentUnit.of(' '.repeat(tabSize))];
}

/** Colores de `JavaHighlighter`. */
const highlight = HighlightStyle.define([
  {
    tag: [tags.keyword, tags.modifier, tags.bool, tags.null, tags.self, tags.atom],
    color: 'var(--syntax-keyword)',
  },
  { tag: [tags.typeName, tags.className, tags.number], color: 'var(--syntax-type)' },
  { tag: [tags.string, tags.character], color: 'var(--syntax-string)' },
  { tag: tags.comment, color: 'var(--syntax-comment)', fontStyle: 'italic' },
  { tag: [tags.annotation, tags.meta], color: 'var(--syntax-annotation)' },
]);

/** Tab inserta espacios (o sangra la selección) y Enter conserva la sangría, como el editor Java. */
const editing: KeyBinding[] = [
  {
    key: 'Tab',
    run: (view) => {
      const { from, to } = view.state.selection.main;
      if (view.state.readOnly) return false;
      if (view.state.doc.lineAt(from).number !== view.state.doc.lineAt(to).number) return indentMore(view);
      view.dispatch(view.state.replaceSelection(view.state.facet(indentUnit)), {
        scrollIntoView: true,
        userEvent: 'input',
      });
      return true;
    },
    shift: indentLess,
  },
  { key: 'Enter', run: insertNewlineKeepIndent },
];

/** Lo común a todos los editores. */
export const base: Extension = [
  lineNumbers(),
  highlightActiveLine(),
  highlightActiveLineGutter(),
  drawSelection(),
  history({ minDepth: 300 }),
  syntaxHighlighting(highlight),
  // Ctrl+Enter es «Ejecutar» en la aplicación: el editor no lo usa.
  keymap.of([...editing, ...defaultKeymap.filter((binding) => binding.key !== 'Mod-Enter'), ...historyKeymap]),
  EditorView.theme({
    '&': { height: '100%', backgroundColor: 'var(--editor-background)', color: 'var(--editor-text)' },
    '&.cm-focused': { outline: 'none' },
    '.cm-scroller': { fontFamily: 'var(--mono-font)', lineHeight: '1.45' },
    '.cm-content': { caretColor: 'var(--accent)', padding: '6px 0' },
    '.cm-gutters': {
      backgroundColor: 'var(--editor-background)',
      color: 'var(--editor-muted)',
      borderRight: '1px solid var(--outline)',
    },
    '.cm-lineNumbers .cm-gutterElement': { minWidth: '34px', padding: '0 8px 0 6px' },
    '.cm-activeLine': { backgroundColor: 'var(--editor-line)' },
    '.cm-activeLineGutter': { backgroundColor: 'var(--editor-line)', color: 'var(--editor-text)' },
    '.cm-cursor': { borderLeftColor: 'var(--accent)' },
    '&.cm-focused > .cm-scroller > .cm-selectionLayer .cm-selectionBackground, .cm-selectionBackground': {
      backgroundColor: 'var(--editor-selection)',
    },
    '.cm-searchMatch': { backgroundColor: 'var(--editor-match)' },
    '.cm-searchMatch-selected': { backgroundColor: 'var(--editor-match-current)' },
    '.cm-panels': { backgroundColor: 'var(--surface-high)', color: 'var(--text)' },
    '.cm-panels-top': { borderBottom: '1px solid var(--outline)' },
    '.cm-tooltip': {
      backgroundColor: 'var(--surface-high)',
      border: '1px solid var(--outline)',
      color: 'var(--text)',
      fontSize: '12px',
    },
    '.cm-diagnostic': { whiteSpace: 'pre-wrap', fontFamily: 'var(--mono-font)' },
  }),
];
