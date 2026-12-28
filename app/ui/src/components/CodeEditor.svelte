<script lang="ts">
  import { redo } from '@codemirror/commands';
  import { setDiagnostics, lintGutter } from '@codemirror/lint';
  import { closeSearchPanel, openSearchPanel, search, searchPanelOpen } from '@codemirror/search';
  import { Compartment, EditorState, Prec, type Extension } from '@codemirror/state';
  import { EditorView, keymap, placeholder as hint, type Panel } from '@codemirror/view';
  import { flushSync, mount, onMount, unmount } from 'svelte';
  import { app } from '../lib/app.svelte';
  import { base, indentation, languageExtension, type EditorLanguage } from '../lib/editor/extensions';
  import FindBar from './FindBar.svelte';

  export interface LineError {
    line: number;
    message: string;
  }

  let {
    language = 'text',
    readonly = false,
    placeholder = '',
    label = '',
    replace = false,
    /** `null` usa el ajuste de la aplicación. */
    wrap = null,
    /** Extensiones propias de quien lo usa; se fijan al abrir el documento. */
    extensions = [],
    onchange,
    oncursor,
  }: {
    language?: EditorLanguage;
    readonly?: boolean;
    placeholder?: string;
    label?: string;
    replace?: boolean;
    wrap?: boolean | null;
    extensions?: Extension;
    onchange?: () => void;
    oncursor?: (line: number, column: number) => void;
  } = $props();

  let host: HTMLDivElement;
  let view: EditorView;

  const languageSlot = new Compartment();
  const accessSlot = new Compartment();
  const layoutSlot = new Compartment();

  const toggle = (target: EditorView) =>
    searchPanelOpen(target.state) ? closeSearchPanel(target) : openSearchPanel(target);

  function findPanel(target: EditorView): Panel {
    const dom = document.createElement('div');
    let bar: ReturnType<typeof mount> & { refresh?: () => void; focus?: () => void };
    return {
      dom,
      top: true,
      mount() {
        bar = mount(FindBar, { target: dom, props: { view: target, replace } });
        // `bind:this` y `onMount` de la barra se ejecutan al vaciar la cola.
        flushSync();
        bar.focus?.();
      },
      update: () => bar?.refresh?.(),
      destroy: () => void unmount(bar),
    };
  }

  function configuration() {
    return [
      languageSlot.of(languageExtension(language)),
      accessSlot.of([
        EditorState.readOnly.of(readonly),
        EditorView.editable.of(!readonly),
        hint(placeholder),
      ]),
      layoutSlot.of([
        indentation(app.settings.tabSize),
        (wrap ?? app.settings.wordWrap) ? EditorView.lineWrapping : [],
      ]),
    ];
  }

  export function createState(text: string): EditorState {
    return EditorState.create({
      doc: text,
      extensions: [
        base,
        lintGutter(),
        extensions,
        search({ top: true, createPanel: findPanel }),
        Prec.high(
          keymap.of([
            { key: 'Mod-f', run: toggle },
            { key: 'Escape', run: closeSearchPanel },
          ]),
        ),
        EditorView.contentAttributes.of({ 'aria-label': label, spellcheck: 'false' }),
        EditorView.updateListener.of((update) => {
          if (update.docChanged) onchange?.();
          if (update.docChanged || update.selectionSet) reportCursor(update.state);
        }),
        configuration(),
      ],
    });
  }

  function reportCursor(state: EditorState) {
    const head = state.selection.main.head;
    const line = state.doc.lineAt(head);
    oncursor?.(line.number, head - line.from + 1);
  }

  function reconfigure() {
    view.dispatch({
      effects: [
        languageSlot.reconfigure(languageExtension(language)),
        accessSlot.reconfigure([
          EditorState.readOnly.of(readonly),
          EditorView.editable.of(!readonly),
          hint(placeholder),
        ]),
        layoutSlot.reconfigure([
          indentation(app.settings.tabSize),
          (wrap ?? app.settings.wordWrap) ? EditorView.lineWrapping : [],
        ]),
      ],
    });
  }

  /** Abre un documento nuevo, sin historial de deshacer. No avisa como si fuera una edición. */
  export function setText(text: string) {
    view.setState(createState(text));
    reportCursor(view.state);
  }

  export const getText = (): string => view.state.doc.toString();

  /** Cursor, deshacer y desplazamiento, para volver luego a este documento. */
  export function capture() {
    return { state: view.state, scroll: view.scrollDOM.scrollTop };
  }

  export function restore(saved: { state: EditorState; scroll: number }) {
    view.setState(saved.state);
    reconfigure();
    view.scrollDOM.scrollTop = saved.scroll;
    reportCursor(view.state);
  }

  export const editorView = (): EditorView => view;
  export const focus = () => view.focus();
  export const toggleSearch = () => void toggle(view);
  /** Abre la barra, o le devuelve el foco si ya está abierta. */
  export const openSearch = () => void openSearchPanel(view);
  export const redoEdit = () => void redo(view);

  export function goToLine(number: number) {
    const line = view.state.doc.line(Math.max(1, Math.min(number, view.state.doc.lines)));
    view.dispatch({
      selection: { anchor: line.from },
      effects: EditorView.scrollIntoView(line.from, { y: 'center' }),
    });
    view.focus();
  }

  /** Subraya las líneas con error, desde su primer carácter visible hasta el último. */
  export function setErrors(errors: LineError[]) {
    const doc = view.state.doc;
    const diagnostics = errors
      .filter((error) => error.line >= 1 && error.line <= doc.lines)
      .map((error) => {
        const line = doc.line(error.line);
        const from = line.from + (line.text.length - line.text.trimStart().length);
        const to = line.from + line.text.trimEnd().length;
        return {
          from: Math.min(from, line.to),
          to: Math.max(Math.min(from, line.to), to),
          severity: 'error' as const,
          message: error.message,
        };
      })
      .sort((a, b) => a.from - b.from);
    view.dispatch(setDiagnostics(view.state, diagnostics));
  }

  onMount(() => {
    view = new EditorView({ state: createState(''), parent: host });
    return () => view.destroy();
  });

  $effect(() => {
    // Se leen aquí para que el efecto dependa de ellos.
    void [language, readonly, placeholder, wrap, app.settings.tabSize, app.settings.wordWrap];
    reconfigure();
  });
</script>

<div class="editor" bind:this={host} style:font-size="{app.settings.editorFontSize}px"></div>

<style>
  .editor {
    min-width: 0;
    min-height: 0;
    height: 100%;
    user-select: text;
    --editor-background: var(--surface);
    --editor-text: var(--text);
    --editor-muted: var(--text-muted);
    --editor-line: #272a30;
    --editor-selection: var(--selection);
    --editor-match: #383229;
    --editor-match-current: #443e32;
    --syntax-keyword: #9fb2ca;
    --syntax-type: #c0ac90;
    --syntax-string: #9bb2a3;
    --syntax-comment: #a7afb8;
    --syntax-annotation: #b5a5c1;
  }
</style>
