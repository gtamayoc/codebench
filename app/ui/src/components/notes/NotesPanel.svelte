<script lang="ts">
  import { onMount, tick, untrack } from 'svelte';
  import { t } from '../../lib/i18n';
  import { call, isProblem } from '../../lib/ipc';
  import { chord } from '../../lib/keys';
  import { showMenuUnder, type MenuItem } from '../../lib/menu.svelte';
  import { apply, type Action } from '../../lib/notes/format';
  import { chars, words } from '../../lib/notes/stats';
  import { markdownStyler } from '../../lib/notes/styler';
  import { toast } from '../../lib/toast.svelte';
  import CodeEditor from '../CodeEditor.svelte';
  import Icon from '../Icon.svelte';

  interface Note {
    path: string;
    name: string;
    root: boolean;
    content: string;
    error: { key: string; arg: string } | null;
    savedAt: number | null;
  }

  interface Tab extends Note {
    dirty: boolean;
    failed: boolean;
    version: number;
  }

  type Mode = 'edit' | 'split' | 'preview';

  const SAVE_DELAY = 700;
  const PREVIEW_DELAY = 300;
  const FONTS = ['Inter', 'Segoe UI', 'Georgia', 'JetBrains Mono', 'Consolas'];
  const TEMPLATES = [
    { base: 'nota-rapida', label: 'onlicode.noteTplQuick', text: 'onlicode.noteTplQuickText' },
    { base: 'documentacion-tecnica', label: 'onlicode.noteTplDocs', text: 'onlicode.noteTplDocsText' },
    { base: 'apuntes', label: 'onlicode.noteTplNotes', text: 'onlicode.noteTplNotesText' },
    { base: 'nueva-nota', label: 'onlicode.noteTplBlank', text: null },
  ];
  const FORMATS: { action: Action; glyph: string; label: string }[] = [
    { action: 'heading', glyph: 'H', label: 'onlicode.fmtHeading' },
    { action: 'bold', glyph: 'B', label: 'onlicode.fmtBold' },
    { action: 'italic', glyph: 'I', label: 'onlicode.fmtItalic' },
    { action: 'strike', glyph: 'S', label: 'onlicode.fmtStrike' },
    { action: 'inlineCode', glyph: '‹›', label: 'onlicode.fmtInlineCode' },
    { action: 'list', glyph: '•', label: 'onlicode.fmtList' },
    { action: 'task', glyph: '☐', label: 'onlicode.fmtTask' },
    { action: 'link', glyph: '↗', label: 'onlicode.fmtLink' },
    { action: 'quote', glyph: '❝', label: 'onlicode.fmtQuote' },
    { action: 'table', glyph: '▦', label: 'onlicode.fmtTable' },
    { action: 'codeBlock', glyph: '{ }', label: 'onlicode.fmtCodeBlock' },
  ];

  let {
    formatBar,
    ontoggleformat,
    onfilecreated,
  }: { formatBar: boolean; ontoggleformat: () => void; onfilecreated: () => void } = $props();

  let tabs = $state<Tab[]>([]);
  let current = $state<string | null>(null);
  let mode = $state<Mode>('edit');
  /** El texto de la nota abierta: de él salen el recuento y la vista. */
  let source = $state('');
  let html = $state('');
  let look = $state<{ light: boolean; editorFont: string | null; viewFont: string | null }>({
    light: false,
    editorFont: null,
    viewFont: null,
  });
  let editor = $state<CodeEditor>();
  let preview = $state<HTMLDivElement>();

  /** Cursor, deshacer y desplazamiento de cada pestaña que se dejó. */
  const kept = new Map<string, ReturnType<CodeEditor['capture']>>();
  let saveTimer: ReturnType<typeof setTimeout> | undefined;
  let previewTimer: ReturnType<typeof setTimeout> | undefined;
  let saving: Promise<boolean> = Promise.resolve(true);
  let savingPath = $state<string | null>(null);
  let rendering = 0;
  let ready: Promise<void> = Promise.resolve();

  const active = $derived(tabs.find((tab) => tab.path === current));
  const hasContent = $derived(source.trim() !== '');
  const fontFamily = (name: string | null, fallback: string) => (name ? `'${name}', ${fallback}` : fallback);

  const count = (value: number, plural: string, singular: string) =>
    value === 1 ? t(singular) : t(plural, value);

  function saveState(tab: Tab): string {
    if (tab.path === savingPath) return t('onlicode.statusSaving');
    if (tab.failed) return t('onlicode.statusError');
    if (tab.dirty || tab.savedAt === null) return t('onlicode.statusUnsaved');
    const time = new Date(tab.savedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false });
    return t('onlicode.statusSaved', time);
  }

  const status = $derived(
    active
      ? t(
          'onlicode.statusLine',
          count(words(source), 'onlicode.statusWords', 'onlicode.statusWordOne'),
          count(chars(source), 'onlicode.statusChars', 'onlicode.statusCharOne'),
          saveState(active),
        )
      : '',
  );

  const failure = (error: unknown) => (isProblem(error) ? t(error.key, error.arg) : String(error));
  const asTab = (note: Note): Tab => ({ ...note, dirty: false, failed: false, version: 0 });

  async function load() {
    look = (await call<typeof look | null>('notes_look')) ?? look;
    let notes: Note[];
    try {
      notes = (await call<Note[] | null>('list_notes')) ?? [];
    } catch (error) {
      toast('error', failure(error));
      return;
    }
    tabs = notes.map(asTab);
    // Sin notes.md pero con otras notas, se abre la primera que existe.
    const first = tabs.length > 1 && tabs[0].savedAt === null && !tabs[0].error ? 1 : 0;
    await show(tabs[first].path);
  }

  async function show(path: string) {
    await tick();
    if (!editor) return;
    if (current && current !== path) kept.set(current, editor.capture());
    const tab = tabs.find((candidate) => candidate.path === path);
    if (!tab) return;
    current = path;
    await tick();
    const saved = kept.get(path);
    if (saved) editor.restore(saved);
    else editor.setText(tab.content);
    source = editor.getText();
    if (!source.trim()) mode = 'edit';
    if (mode !== 'edit') await render();
  }

  async function switchTo(path: string) {
    if (path === current) return;
    if (active && !(await save())) return;
    await show(path);
    focusContent();
  }

  function focusContent() {
    if (mode === 'preview') preview?.focus();
    else editor?.focus();
  }

  export async function showNote(path: string) {
    await ready;
    if (!tabs.some((tab) => tab.path === path)) {
      if (!(await save())) return;
      try {
        tabs.push(asTab(await call<Note>('read_note', { path })));
      } catch (error) {
        toast('error', failure(error));
        return;
      }
    }
    await switchTo(path);
    focusContent();
  }

  function onedit() {
    const tab = active;
    if (!tab || !editor) return;
    source = editor.getText();
    tab.content = source;
    tab.dirty = true;
    tab.version++;
    clearTimeout(saveTimer);
    saveTimer = setTimeout(save, SAVE_DELAY);
    if (mode === 'split') {
      clearTimeout(previewTimer);
      previewTimer = setTimeout(render, PREVIEW_DELAY);
    }
  }

  /** Guarda lo editado en todas las pestañas. `false` si algo no se pudo guardar. */
  export function save(): Promise<boolean> {
    clearTimeout(saveTimer);
    saving = saving.then(async () => {
      let saved = true;
      for (const tab of tabs.filter((candidate) => candidate.dirty && !candidate.error)) {
        const version = tab.version;
        savingPath = tab.path;
        const creating = tab.savedAt === null;
        try {
          tab.savedAt = (await call<number | null>('save_note', { path: tab.path, content: tab.content })) ?? Date.now();
          tab.failed = false;
          if (version === tab.version) tab.dirty = false;
          if (creating) onfilecreated();
        } catch {
          if (!tab.failed) toast('error', t('onlicode.saveFailed', tab.name));
          tab.failed = true;
          saved = false;
        }
        savingPath = null;
      }
      return saved;
    });
    return saving;
  }

  async function close(path: string) {
    const index = tabs.findIndex((tab) => tab.path === path);
    if (index <= 0 || !(await save())) return;
    const wasActive = current === path;
    tabs.splice(index, 1);
    kept.delete(path);
    if (wasActive) {
      current = null;
      await show(tabs[index - 1].path);
    }
    focusContent();
  }

  /** Deja de mostrar las notas que se renombraron o borraron: guardarlas las volvería a crear. */
  export async function forget(path: string) {
    const gone = (tab: Tab) => tab.path === path || tab.path.startsWith(`${path}\\`);
    const open = tabs.find((tab) => tab.path === current);
    if (!tabs.some(gone)) return;
    for (const tab of tabs.filter(gone)) kept.delete(tab.path);
    const root = tabs[0];
    tabs = tabs.filter((tab) => tab === root || !gone(tab));
    // La principal no se cierra: si ya no existe, queda vacía y sin crear.
    if (gone(tabs[0])) Object.assign(tabs[0], { content: '', savedAt: null, dirty: false, error: null });
    if (open && gone(open)) {
      current = null;
      await show(tabs[0].path);
    }
  }

  async function create(template: (typeof TEMPLATES)[number]) {
    if (!(await save())) return;
    const content = template.text ? t(template.text) : '';
    let path: string;
    try {
      path = await call<string>('create_note', { base: template.base, content });
    } catch (error) {
      toast('error', failure(error));
      return;
    }
    mode = 'edit';
    onfilecreated();
    await showNote(path);
    // El cursor queda al final de la primera línea, que es el título.
    const view = editor?.editorView();
    view?.dispatch({ selection: { anchor: view.state.doc.line(1).to } });
    editor?.focus();
  }

  async function render() {
    clearTimeout(previewTimer);
    const mine = ++rendering;
    const result = (await call<string | null>('render_markdown', { source })) ?? '';
    if (mine === rendering) html = result;
  }

  async function setMode(next: Mode) {
    if (next === mode || (next !== 'edit' && !hasContent) || !(await save())) return;
    mode = next;
    if (next !== 'edit') await render();
    await tick();
    focusContent();
  }

  async function toggleTask(line: number) {
    const view = editor?.editorView();
    if (!view || !active || active.error) return;
    const at = await call<number | null>('task_box', { source, line });
    if (at === null || at >= view.state.doc.length) return;
    const mark = view.state.sliceDoc(at, at + 1);
    // Un solo cambio: un solo paso de deshacer.
    view.dispatch({ changes: { from: at, to: at + 1, insert: mark === ' ' ? 'x' : ' ' }, userEvent: 'input' });
    await render();
  }

  function onpreviewclick(event: MouseEvent) {
    const link = (event.target as Element).closest('a');
    if (!link) return;
    // La vista nunca navega: las casillas se marcan aquí y las webs se abren en el navegador.
    event.preventDefault();
    const href = link.getAttribute('href') ?? '';
    if (href.startsWith('task:')) toggleTask(Number(href.slice(5)));
    else call('open_url', { url: href }).catch((error) => toast('warning', failure(error)));
  }

  function format(action: Action) {
    const view = editor?.editorView();
    if (!view || !active || active.error) return;
    const placeholder = t(
      action === 'codeBlock' ? 'onlicode.fmtCode' : action === 'table' ? 'onlicode.fmtColumn' : 'onlicode.fmtText',
    );
    const before = view.state.doc.toString();
    const { from, to } = view.state.selection.main;
    const result = apply(action, before, from, to, placeholder);
    // Solo cambia el tramo distinto, para que deshacer y el desplazamiento se comporten.
    let start = 0;
    while (start < before.length && before[start] === result.text[start]) start++;
    let end = 0;
    const limit = Math.min(before.length, result.text.length) - start;
    while (end < limit && before[before.length - 1 - end] === result.text[result.text.length - 1 - end]) end++;
    view.dispatch({
      changes: { from: start, to: before.length - end, insert: result.text.slice(start, result.text.length - end) },
      selection: { anchor: result.selStart, head: result.selEnd },
      scrollIntoView: true,
      userEvent: 'input',
    });
    view.focus();
  }

  function setLook(change: Partial<typeof look>) {
    Object.assign(look, change);
    call('set_notes_look', { look: $state.snapshot(look) });
  }

  function options(button: Element) {
    const fonts = (key: 'editorFont' | 'viewFont'): MenuItem[] =>
      FONTS.map((name) => ({ label: name, checked: look[key] === name, action: () => setLook({ [key]: name }) }));
    showMenuUnder(button, [
      { label: t('onlicode.notesLight'), checked: look.light, action: () => setLook({ light: !look.light }) },
      { label: t('onlicode.notesFormatBar'), checked: formatBar, action: ontoggleformat },
      null,
      { header: t('onlicode.notesEditorFont') },
      ...fonts('editorFont'),
      null,
      { header: t('onlicode.notesViewFont') },
      ...fonts('viewFont'),
    ]);
  }

  function newNoteMenu(button: Element) {
    showMenuUnder(
      button,
      TEMPLATES.map((template) => ({ label: t(template.label), action: () => create(template) })),
    );
  }

  async function find() {
    if (mode === 'preview') await setMode('edit');
    if (mode !== 'preview') editor?.openSearch();
  }

  /** Los atajos propios de las Notas, como en la app Java. */
  function onkeydown(event: KeyboardEvent) {
    const key = chord(event);
    // Dentro del editor Ctrl+F ya lo atiende él.
    const inEditor = !!(event.target as Element).closest?.('.cm-editor');
    if (key === 'ctrl+s') {
      if (mode === 'edit' && hasContent) void setMode('preview');
      else void save();
    } else if (key === 'ctrl+h' || (key === 'ctrl+f' && !inEditor)) void find();
    else if (key === 'ctrl+shift+z') editor?.redoEdit();
    else return;
    event.preventDefault();
    event.stopPropagation();
  }

  onMount(() => {
    untrack(() => (ready = load()));
    return () => {
      clearTimeout(saveTimer);
      clearTimeout(previewTimer);
    };
  });
</script>

<!-- svelte-ignore a11y_no_static_element_interactions: solo recoge los atajos de sus campos. -->
<div class={['notes', { light: look.light }]} {onkeydown}>
  <header>
    <div class="tabs" role="tablist" aria-label={t('onlicode.notes')}>
      {#each tabs as tab (tab.path)}
        <div class={['tab', { active: tab.path === current }]}>
          <button role="tab" aria-selected={tab.path === current} title={tab.name} onclick={() => switchTo(tab.path)}>
            {tab.name}
          </button>
          {#if !tab.root}
            <button
              class="close"
              title={t('onlicode.notesCloseTab', tab.name)}
              aria-label={t('onlicode.notesCloseTab', tab.name)}
              onclick={() => close(tab.path)}><Icon name="close" size={10} /></button
            >
          {/if}
        </div>
      {/each}
    </div>
    <button
      class="add"
      title={t('onlicode.notesNewNote')}
      aria-label={t('onlicode.notesNewNote')}
      onclick={(event) => newNoteMenu(event.currentTarget)}>+</button
    >
    <div class="modes">
      {#each [['edit', 'onlicode.modeEdit'], ['split', 'onlicode.modeSplit'], ['preview', 'onlicode.modePreview']] as const as [value, label] (value)}
        <button
          class={['chip', { on: mode === value }]}
          aria-pressed={mode === value}
          disabled={value !== 'edit' && !hasContent}
          onclick={() => setMode(value)}>{t(label)}</button
        >
      {/each}
      <button
        class="chip"
        title={t('onlicode.notesOptions')}
        aria-label={t('onlicode.notesOptions')}
        onclick={(event) => options(event.currentTarget)}><Icon name="dots" size={14} /></button
      >
    </div>
  </header>

  {#if formatBar && mode !== 'preview'}
    <div class="format" role="toolbar" aria-label={t('onlicode.notesFormatBar')}>
      {#each FORMATS as item (item.action)}
        <button
          class={item.action}
          title={t(item.label)}
          aria-label={t(item.label)}
          disabled={!!active?.error}
          onmousedown={(event) => event.preventDefault()}
          onclick={() => format(item.action)}>{item.glyph}</button
        >
      {/each}
    </div>
  {/if}

  <div class="content">
    <!-- El editor sigue montado en la vista previa: conserva cursor y deshacer. -->
    <div class={['source', { hidden: mode === 'preview' }]} style:--mono-font={fontFamily(look.editorFont, "'JetBrains Mono', Consolas, monospace")}>
      {#if active?.error}
        <p class="unreadable" role="alert">{t(active.error.key, active.error.arg)}</p>
      {/if}
      <CodeEditor
        bind:this={editor}
        replace
        wrap
        readonly={!active || !!active.error}
        placeholder={active?.error ? '' : t('onlicode.notesPlaceholder')}
        label={t('onlicode.notes')}
        extensions={markdownStyler}
        onchange={onedit}
      />
    </div>
    {#if mode !== 'edit'}
      <!-- El HTML lo genera el núcleo escapando todo el texto del usuario. -->
      <!-- svelte-ignore a11y_no_noninteractive_tabindex, a11y_no_noninteractive_element_interactions, a11y_click_events_have_key_events -->
      <div
        class="preview markdown"
        role="document"
        tabindex="0"
        bind:this={preview}
        style:font-family={fontFamily(look.viewFont, 'var(--ui-font)')}
        onclick={onpreviewclick}
        onauxclick={(event) => event.preventDefault()}
        ondblclick={(event) => {
          if (!(event.target as Element).closest('a')) setMode('edit');
        }}
      >
        {@html html}
      </div>
    {/if}
  </div>
  <footer role="status">{status}</footer>
</div>

<style>
  .notes {
    display: flex;
    flex-direction: column;
    height: 100%;
    min-height: 0;
    --notes-bg: var(--surface);
    --notes-text: var(--text);
    --notes-heading: var(--on-accent);
    --notes-muted: var(--text-muted);
    --notes-link: var(--accent-text);
    --notes-code: var(--surface-high);
    --notes-rule: var(--outline);
    --notes-caret: var(--accent);
  }

  .light {
    --notes-bg: #fff;
    --notes-text: #24292f;
    --notes-heading: #111214;
    --notes-muted: #57606a;
    --notes-link: #2f5f94;
    --notes-code: #f1f3f5;
    --notes-rule: #d8dce1;
    --notes-caret: #3d6da4;
  }

  header {
    display: flex;
    flex: none;
    flex-wrap: wrap;
    align-items: center;
    column-gap: 4px;
    border-bottom: 1px solid var(--outline);
    background: var(--background);
  }

  .tabs {
    display: flex;
    flex: 0 1 auto;
    min-width: 0;
    overflow-x: auto;
    scrollbar-width: none;
  }

  .tab {
    display: flex;
    flex: none;
    align-items: center;
    color: var(--text-muted);
  }

  .tab.active {
    background: var(--surface-high);
    color: var(--text);
  }

  .tabs button,
  .add,
  .modes button,
  .format button {
    border: 0;
    background: transparent;
    cursor: pointer;
  }

  .tab button {
    padding: 6px 10px;
    font-size: 12px;
  }

  .tab .close {
    display: grid;
    place-items: center;
    padding: 2px;
    margin-right: 4px;
  }

  .add {
    flex: none;
    align-self: stretch;
    padding: 0 10px;
    color: var(--text-muted);
    font-size: 16px;
  }

  .modes {
    display: flex;
    flex: none;
    gap: 2px;
    margin-left: auto;
    padding: 2px 4px 2px 0;
  }

  .chip {
    display: inline-flex;
    align-items: center;
    height: 24px;
    padding: 0 8px;
    border-radius: 3px;
    color: var(--text-muted);
    font-size: 12px;
  }

  .chip:hover:enabled,
  .format button:hover:enabled,
  .add:hover,
  .close:hover {
    background: var(--surface-hover);
  }

  .chip.on {
    background: var(--surface-high);
    color: var(--text);
  }

  button:disabled {
    color: var(--disabled-text);
    cursor: default;
  }

  .format {
    display: flex;
    flex: none;
    flex-wrap: wrap;
    gap: 2px;
    padding: 2px 6px;
    border-bottom: 1px solid var(--outline);
    background: var(--surface);
  }

  .format button {
    min-width: 28px;
    height: 24px;
    border-radius: 3px;
    color: var(--text-muted);
  }

  .format .bold {
    font-weight: 700;
  }

  .format .italic {
    font-style: italic;
  }

  .format .strike {
    text-decoration: line-through;
  }

  .content {
    display: flex;
    flex: 1;
    min-height: 0;
    background: var(--notes-bg);
  }

  .source {
    display: flex;
    flex: 1 1 0;
    flex-direction: column;
    min-width: 0;
    min-height: 0;
  }

  .source :global(.editor) {
    flex: 1;
    --editor-background: var(--notes-bg);
    --editor-text: var(--notes-text);
    --editor-muted: var(--notes-muted);
    --editor-line: transparent;
  }

  .source :global(.md-heading),
  .source :global(.md-bold) {
    color: var(--notes-heading);
    font-weight: 700;
  }

  .source :global(.md-italic) {
    font-style: italic;
  }

  .source :global(.md-strike) {
    color: var(--notes-muted);
    text-decoration: line-through;
  }

  .source :global(.md-code),
  .source :global(.md-codeBlock) {
    background: var(--notes-code);
  }

  .source :global(.md-link) {
    color: var(--notes-link);
  }

  .source :global(.md-quote) {
    color: var(--notes-muted);
  }

  .source :global(.md-rule) {
    color: var(--notes-rule);
  }

  .source :global(.md-listMark),
  .source :global(.md-taskBox) {
    color: var(--notes-caret);
  }

  .light .source :global(.cm-gutters) {
    border-right-color: var(--notes-rule);
  }

  .unreadable {
    padding: 6px 10px;
    color: var(--error);
    font-size: 12px;
  }

  .hidden {
    display: none;
  }

  .preview {
    flex: 1 1 0;
    min-width: 0;
    overflow: auto;
    padding: 8px 14px;
    border-left: 1px solid var(--notes-rule);
    color: var(--notes-text);
  }

  footer {
    flex: none;
    padding: 3px 10px;
    border-top: 1px solid var(--notes-rule);
    background: var(--notes-bg);
    color: var(--notes-muted);
    font-size: 12px;
  }
</style>
