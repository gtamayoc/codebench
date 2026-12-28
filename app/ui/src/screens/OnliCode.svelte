<script lang="ts">
  import { Channel } from '@tauri-apps/api/core';
  import { onMount, tick, untrack } from 'svelte';
  import CodeEditor from '../components/CodeEditor.svelte';
  import Console from '../components/Console.svelte';
  import FileTree, { type TreeNode } from '../components/FileTree.svelte';
  import NotesPanel from '../components/notes/NotesPanel.svelte';
  import Rail from '../components/Rail.svelte';
  import RunIndicator, { type RunState } from '../components/RunIndicator.svelte';
  import Splitter from '../components/Splitter.svelte';
  import TitleBar from '../components/TitleBar.svelte';
  import { go } from '../lib/app.svelte';
  import { ConsoleBuffer } from '../lib/console.svelte';
  import { ask, confirm } from '../lib/dialogs.svelte';
  import { languageOf } from '../lib/editor/extensions';
  import { t } from '../lib/i18n';
  import { call, isProblem } from '../lib/ipc';
  import { chord } from '../lib/keys';
  import { showMenu, type MenuItem } from '../lib/menu.svelte';
  import { fileName, isWithin, moved, type Prefs, type Project, type RunEvent, type RunResult } from '../lib/onli';
  import { toast } from '../lib/toast.svelte';
  import { onBeforeClose } from '../lib/window';
  import ProjectChooser from './onlicode/ProjectChooser.svelte';

  const SAVE_DELAY = 700;
  const SAVED_MESSAGE = 2000;
  /** Un doble clic en Ejecutar no debe iniciar y detener. */
  const DOUBLE_CLICK_GUARD = 400;
  const NOTES_MIN_WIDTH = 345;

  let project = $state<Project | null>(null);
  /** Volviendo al lanzador: no hay que enseñar la lista de proyectos. */
  let goingHome = $state(false);
  let prefs = $state<Prefs>({ explorer: true, notes: false, console: false, formatBar: true, showGenerated: false });
  let tree = $state.raw<TreeNode | null>(null);
  let selected = $state<string | null>(null);
  let activeFile = $state<string | null>(null);
  /** Último archivo abierto, de código o de notas: el que se recuerda. */
  let lastActive: string | null = null;
  let dirty = $state(false);
  let saveState = $state<'idle' | 'saved' | 'error'>('idle');
  let cursor = $state({ line: 1, column: 1 });
  let running = $state(false);
  let stopping = $state(false);
  let runState = $state<RunState>('idle');
  let runText = $state(t('status.ready'));
  let explorerWidth = $state(240);
  let bottomHeight = $state(0);
  let notesShare = $state(0.4);
  let column = $state<HTMLDivElement>();
  let bottom = $state<HTMLDivElement>();

  let editor = $state<CodeEditor>();
  let notes = $state<NotesPanel>();
  let explorer = $state<FileTree>();
  const console_ = new ConsoleBuffer();

  let saveTimer: ReturnType<typeof setTimeout> | undefined;
  let savedTimer: ReturnType<typeof setTimeout> | undefined;
  /** Los guardados van en fila: uno nunca pisa a otro más nuevo. */
  let saving: Promise<boolean> = Promise.resolve(true);
  let version = 0;
  let lastRunClick = 0;

  const language = $derived(activeFile ? languageOf(activeFile) : 'text');
  const runnable = $derived(language === 'java' || language === 'python');
  const languageLabel = $derived(
    !activeFile ? '' : language === 'java' ? 'Java' : language === 'python' ? 'Python' : t('onlicode.plainText'),
  );
  const showBottom = $derived(prefs.notes || prefs.console);
  /** Las Notas se construyen la primera vez que se muestran: hasta entonces el proyecto no paga su coste. */
  let notesBuilt = $state(false);
  $effect(() => {
    if (prefs.notes) untrack(() => (notesBuilt = true));
  });

  // ── Proyecto ────────────────────────────────────────────────────

  async function openProject(chosen: Project) {
    project = chosen;
    prefs = chosen.prefs;
    tree = null;
    selected = null;
    await refreshTree();
    await tick();
    const main = chosen.mainFile;
    if (chosen.lastFile) {
      // Al reabrir no se enseñan paneles que se dejaron ocultos.
      await openFile(chosen.lastFile, false);
      // La última vez se estaba en una nota: el editor carga Main.java y el panel abre la nota.
      if (!activeFile && main) {
        const note = lastActive;
        await openFile(main);
        lastActive = note;
      }
    } else if (main) {
      await openFile(main);
    }
  }

  async function refreshTree() {
    tree = await call<TreeNode | null>('project_tree', { showGenerated: prefs.showGenerated });
  }

  function persist() {
    if (project) call('save_project_state', { prefs: $state.snapshot(prefs), activeFile: lastActive ?? '' });
  }

  function toggle(panel: 'explorer' | 'notes' | 'console') {
    prefs[panel] = !prefs[panel];
    persist();
  }

  // ── Archivo abierto ─────────────────────────────────────────────

  function resetSaveMessage() {
    clearTimeout(savedTimer);
    saveState = 'idle';
  }

  function show(path: string | null, content: string) {
    clearTimeout(saveTimer);
    activeFile = path;
    editor?.setText(content);
    dirty = false;
    resetSaveMessage();
  }

  const failure = (error: unknown) => (isProblem(error) ? t(error.key, error.arg) : String(error));

  async function openFile(path: string, reveal = true) {
    if (path === activeFile) {
      lastActive = path;
      editor?.focus();
      return;
    }
    let opened: { isNote: boolean; content: string };
    if (!(await save())) {
      toast('error', t('onlicode.saveFailed', fileName(activeFile ?? '')));
      return;
    }
    try {
      opened = await call('open_file', { path });
    } catch (error) {
      const warning = isProblem(error) && (error.key === 'onlicode.fileTooBig' || error.key === 'onlicode.notText');
      toast(warning ? 'warning' : 'error', failure(error));
      return;
    }
    lastActive = path;
    if (opened.isNote) {
      // Las notas van a su panel y el archivo de código abierto no se toca.
      if (reveal) {
        prefs.notes = true;
        persist();
      }
      if (prefs.notes) {
        await tick();
        await notes?.showNote(path);
      }
      return;
    }
    show(path, opened.content);
    await tick();
    editor?.focus();
  }

  function onedit() {
    if (!activeFile) return;
    version++;
    if (!dirty) {
      dirty = true;
      if (saveState === 'saved') resetSaveMessage();
    }
    clearTimeout(saveTimer);
    saveTimer = setTimeout(save, SAVE_DELAY);
  }

  /** Guarda si se ha editado. `false` si no se pudo: el texto sigue en el editor. */
  function save(): Promise<boolean> {
    clearTimeout(saveTimer);
    saving = saving.then(async () => {
      if (!activeFile || !dirty || !editor) return true;
      const path = activeFile;
      const written = version;
      try {
        await call('save_file', { path, content: editor.getText() });
      } catch {
        saveState = 'error';
        return false;
      }
      if (written === version) dirty = false;
      clearTimeout(savedTimer);
      saveState = 'saved';
      savedTimer = setTimeout(() => (saveState = 'idle'), SAVED_MESSAGE);
      return true;
    });
    return saving;
  }

  // ── Explorador ──────────────────────────────────────────────────

  async function createEntry(folder: string, dir: boolean) {
    const name = await ask({
      title: t(dir ? 'onlicode.newFolder' : 'onlicode.newFile'),
      label: t(dir ? 'onlicode.folderName' : 'onlicode.fileName'),
      okText: t('action.create'),
      validate: async (value) => {
        const found = await call<{ key: string; arg: string } | null>('check_new_entry', { folder, name: value });
        return found ? t(found.key, found.arg) : null;
      },
    });
    if (!name) return;
    try {
      const path = await call<string>('create_entry', { folder, name, dir });
      await refreshTree();
      await tick();
      explorer?.reveal(path);
      if (!dir) await openFile(path);
    } catch (error) {
      toast('error', failure(error));
    }
  }

  async function renameEntry(node: TreeNode) {
    const name = await ask({
      title: t('onlicode.rename'),
      label: t('onlicode.renameTo'),
      initial: node.name,
      okText: t('onlicode.rename'),
      validate: async (value) => {
        const found = await call<{ key: string; arg: string } | null>('check_rename', { path: node.path, name: value });
        return found ? t(found.key, found.arg) : null;
      },
    });
    if (!name || name === node.name) return;
    // Lo pendiente se guarda antes, con el nombre antiguo.
    if (!(await save()) || (await notes?.save()) === false) return;
    try {
      const to = await call<string>('rename_entry', { path: node.path, name });
      if (activeFile) activeFile = moved(activeFile, node.path, to);
      if (lastActive) lastActive = moved(lastActive, node.path, to);
      await notes?.forget(node.path);
      await refreshTree();
      await tick();
      explorer?.reveal(to);
    } catch (error) {
      toast('error', failure(error));
    }
  }

  async function deleteEntry(node: TreeNode) {
    // El árbol no enseña los archivos generados: si se van a borrar, se avisa.
    const hidden = node.dir && !prefs.showGenerated ? await call<number>('hidden_files', { path: node.path }) : 0;
    const accepted = await confirm({
      title: t('onlicode.deleteTitle'),
      message: hidden
        ? t('onlicode.deleteConfirmHidden', node.name, String(hidden))
        : t('onlicode.deleteConfirm', node.name),
      okText: t('onlicode.delete'),
    });
    if (!accepted) return;
    // Un guardado pendiente volvería a crear el archivo borrado.
    await save();
    await notes?.save();
    try {
      await call('delete_entry', { path: node.path });
      await notes?.forget(node.path);
      if (activeFile && isWithin(activeFile, node.path)) show(null, '');
    } catch (error) {
      toast('error', failure(error));
    }
    await refreshTree();
  }

  function toggleGenerated() {
    prefs.showGenerated = !prefs.showGenerated;
    persist();
    refreshTree();
  }

  function treeMenu(node: TreeNode | null, x: number, y: number) {
    if (!project) return;
    const folder = !node ? project.path : node.dir ? node.path : node.path.slice(0, node.path.lastIndexOf('\\'));
    const items: MenuItem[] = [];
    if (node && !node.dir) items.push({ label: t('action.open'), shortcut: 'Enter', action: () => openFile(node.path) }, null);
    items.push(
      { label: t('onlicode.newFile'), action: () => createEntry(folder, false) },
      { label: t('onlicode.newFolder'), action: () => createEntry(folder, true) },
    );
    if (node && node.path !== project.path) {
      items.push(
        null,
        { label: t('onlicode.rename'), shortcut: 'F2', action: () => renameEntry(node) },
        { label: t('onlicode.delete'), shortcut: t('shortcut.deleteKey'), action: () => deleteEntry(node) },
      );
    }
    items.push(
      null,
      { label: t('onlicode.refreshTree'), shortcut: 'F5', action: refreshTree },
      { label: t('onlicode.showGenerated'), checked: prefs.showGenerated, action: toggleGenerated },
    );
    showMenu(x, y, items);
  }

  // ── Ejecución ───────────────────────────────────────────────────

  function finish(state: RunState, kind: 'ok' | 'warning' | 'error', text: string) {
    console_.closingLine(kind, text);
    runState = state;
    runText = text;
  }

  async function run() {
    if (running || !runnable || !activeFile) return;
    const file = activeFile;
    running = true;
    stopping = false;
    if (!(await save())) {
      running = false;
      toast('error', t('onlicode.saveFailed', fileName(file)));
      return;
    }
    if (!prefs.console) toggle('console');
    editor?.setErrors([]);
    console_.clear();
    console_.line('info', t('onlicode.runStart', fileName(file)));
    runState = 'working';
    runText = t('status.running');

    let output = false;
    const events = new Channel<RunEvent>();
    events.onmessage = (event) => {
      if (event.kind === 'stdout' || event.kind === 'stderr') {
        output = true;
        console_.append(event.kind === 'stderr' ? 'err' : 'out', event.text);
      } else if (!stopping) {
        runText = t(event.kind === 'compiling' ? 'status.compilingOnly' : 'status.running');
      }
    };
    try {
      const result = await call<RunResult>('run_file', { path: file, onEvent: events });
      // Los últimos fragmentos pueden llegar justo después de la respuesta.
      await tick();
      showOutcome(result, file, output);
    } catch (error) {
      finish('error', 'error', failure(error));
    }
    running = false;
    stopping = false;
    refreshTree();
  }

  function showOutcome(result: RunResult, file: string, output: boolean) {
    switch (result.status) {
      case 'OK':
        if (!output) console_.line('info', t('console.noOutput'));
        finish('ok', 'ok', t('onlicode.finished', String(result.millis)));
        break;
      case 'COMPILE_ERROR':
        console_.append('err', result.message);
        if (file === activeFile && !dirty) editor?.setErrors(result.diagnostics);
        finish('error', 'error', t('onlicode.compileError'));
        break;
      case 'RUNTIME_ERROR':
        finish('error', 'error', t('onlicode.runtimeError', String(result.exitCode)));
        break;
      case 'TIMEOUT':
        console_.closingLine('warning', t('onlicode.timeout', '30'));
        runState = 'warning';
        runText = t('status.timeout');
        break;
      case 'STOPPED':
        finish('warning', 'warning', t('status.stopped'));
        break;
      case 'NO_RUNTIME':
        console_.line('error', t('onlicode.runtimeNotFound', languageOf(file) === 'python' ? 'Python' : 'Java'));
        runState = 'error';
        runText = t('onlicode.runtimeMissing');
        break;
      default:
        console_.line('err', result.message);
        finish('error', 'error', t('status.internalError'));
    }
  }

  function stop() {
    if (!running || stopping) return;
    stopping = true;
    runText = t('status.stopping');
    call('stop_run');
  }

  function runClick() {
    const now = performance.now();
    if (now - lastRunClick < DOUBLE_CLICK_GUARD) return;
    lastRunClick = now;
    if (running) stop();
    else run();
  }

  async function openSource(name: string, line: number) {
    const path = await call<string | null>('find_source', { name, near: activeFile });
    if (!path) {
      toast('info', t('console.notInProject', name));
      return;
    }
    if (path !== activeFile) await openFile(path);
    if (path === activeFile) editor?.goToLine(line);
  }

  // ── Salir ───────────────────────────────────────────────────────

  /** Guarda, detiene y deja el proyecto. Si no se puede guardar, pregunta antes de perder el texto. */
  async function leave(): Promise<boolean> {
    if (!project) return true;
    const code = await save();
    const written = (await notes?.save()) ?? true;
    if (!(code && written)) {
      const accepted = await confirm({
        title: t('onlicode.closeUnsavedTitle'),
        message: t('onlicode.closeUnsaved'),
        okText: t('onlicode.closeAnyway'),
      });
      if (!accepted) return false;
    }
    persist();
    stop();
    clearTimeout(saveTimer);
    project = null;
    activeFile = null;
    lastActive = null;
    dirty = false;
    notesBuilt = false;
    console_.clear();
    runState = 'idle';
    runText = t('status.ready');
    resetSaveMessage();
    return true;
  }

  async function goHome() {
    goingHome = true;
    if (await leave()) await go('launcher');
    else goingHome = false;
  }

  // Cerrar un proyecto vuelve a la lista de proyectos, como en la app Java.
  onMount(() =>
    onBeforeClose(async () => {
      if (!project) return true;
      await leave();
      return false;
    }),
  );

  // ── Teclado y reparto ───────────────────────────────────────────

  const shortcuts: Record<string, (event: KeyboardEvent) => void> = {
    'ctrl+enter': () => run(),
    'ctrl+f2': stop,
    'ctrl+s': () => save(),
    'ctrl+l': () => console_.clear(),
    // Dentro del editor la búsqueda la abre él.
    'ctrl+f': (event) => {
      if (activeFile && !(event.target as Element).closest?.('.cm-editor')) editor?.toggleSearch();
    },
    'ctrl+b': () => toggle('explorer'),
    'ctrl+j': () => toggle('console'),
    'ctrl+shift+n': () => toggle('notes'),
  };

  function onkeydown(event: KeyboardEvent) {
    const action = project && shortcuts[chord(event)];
    if (!action) return;
    event.preventDefault();
    action(event);
  }

  const clamp = (value: number, min: number, max: number) => Math.max(min, Math.min(max, value));
  const hint = (key: string, shortcut: string) => `${t(key)} (${shortcut})`;
</script>

<svelte:window {onkeydown} />

<div class="workspace">
  <TitleBar title={t('onlicode.title')} detail={project?.name ?? ''} />
  <div class="body">
    <Rail
      top={[
        { icon: 'home', label: t('onlicode.home'), action: goHome },
        { icon: 'folder', label: t('onlicode.explorer'), hint: hint('onlicode.explorer', 'Ctrl+B'), active: prefs.explorer, action: () => toggle('explorer') },
        { icon: 'note', label: t('onlicode.notes'), hint: hint('onlicode.notes', 'Ctrl+Shift+N'), active: prefs.notes, action: () => toggle('notes') },
        { icon: 'console', label: t('onlicode.console'), hint: hint('onlicode.console', 'Ctrl+J'), active: prefs.console, action: () => toggle('console') },
      ]}
    />
    {#if project}
      <aside class={{ hidden: !prefs.explorer }} style:width="{explorerWidth}px">
        {#if tree}
          <FileTree
            bind:this={explorer}
            bind:selected
            root={tree}
            label={t('onlicode.explorer')}
            onopen={(node) => openFile(node.path)}
            onmenu={treeMenu}
            onrename={renameEntry}
            ondelete={deleteEntry}
            onrefresh={refreshTree}
          />
        {/if}
      </aside>
      {#if prefs.explorer}
        <Splitter
          direction="vertical"
          label={t('onlicode.explorer')}
          onmove={(delta) => (explorerWidth = clamp(explorerWidth + delta, 140, 520))}
        />
      {/if}
      <div class="column" bind:this={column}>
        <section class="card editor-card">
          <div class="tabbar">
            <span class="mono muted" aria-hidden="true">&lt;&gt;</span>
            <span class="small">{activeFile ? fileName(activeFile) : ''}</span>
            {#if dirty}<span class="dot" title={t('onlicode.unsaved')}>●</span>{/if}
            <span class="spacer"></span>
            <button
              class={['btn', 'run', running ? 'stop' : 'primary']}
              disabled={running ? stopping : !runnable}
              title={t(running ? 'tooltip.stop' : !activeFile ? 'onlicode.noFile' : !runnable ? 'onlicode.cannotRun' : 'onlicode.runTooltip')}
              onclick={runClick}
            >
              {t(stopping ? 'status.stopping' : running ? 'onlicode.stop' : 'onlicode.run')}
            </button>
          </div>
          <div class="editor-body">
            <CodeEditor
              bind:this={editor}
              {language}
              readonly={!activeFile}
              placeholder={activeFile ? '' : t('onlicode.noFile')}
              label={activeFile ? fileName(activeFile) : t('onlicode.noFile')}
              onchange={onedit}
              oncursor={(line, at) => (cursor = { line, column: at })}
            />
          </div>
        </section>
        <!-- El panel inferior solo se oculta: las Notas y la consola conservan su estado. -->
        <div class={['below', { hidden: !showBottom }]}>
          <Splitter
            direction="horizontal"
            label={t('onlicode.console')}
            onmove={(delta) => {
              const total = column?.clientHeight ?? 600;
              bottomHeight = clamp((bottom?.clientHeight ?? total * 0.35) - delta, 90, total - 120);
            }}
          />
        </div>
        <div
          class={['bottom', { hidden: !showBottom }]}
          bind:this={bottom}
          style:height={bottomHeight ? `${bottomHeight}px` : '35%'}
        >
          {#if notesBuilt}
            <section
              class={['card', 'notes', { hidden: !prefs.notes }]}
              style:flex={prefs.console ? `0 1 ${notesShare * 100}%` : '1 1 100%'}
              style:min-width="{NOTES_MIN_WIDTH}px"
            >
              <NotesPanel
                bind:this={notes}
                formatBar={prefs.formatBar}
                ontoggleformat={() => {
                  prefs.formatBar = !prefs.formatBar;
                  persist();
                }}
                onfilecreated={refreshTree}
              />
            </section>
          {/if}
          {#if prefs.notes && prefs.console}
            <Splitter
              direction="vertical"
              label={t('onlicode.notes')}
              onmove={(delta) => (notesShare = clamp(notesShare + delta / (bottom?.clientWidth ?? 800), 0.2, 0.8))}
            />
          {/if}
          <section class={['card', 'console-card', { hidden: !prefs.console }]}>
            <header>
              <h2>{t('onlicode.console')}</h2>
              <span class="spacer"></span>
              <RunIndicator state={runState} text={runText} />
              <button class="btn small" title={t('tooltip.clearConsole')} disabled={console_.isEmpty} onclick={() => console_.clear()}>
                {t('onlicode.clear')}
              </button>
            </header>
            <div class="console-body">
              <Console buffer={console_} emptyText={t('onlicode.consoleEmpty')} onsource={openSource} />
            </div>
          </section>
        </div>
      </div>
    {/if}
  </div>
  <footer class="status">
    <span>{languageLabel}</span>
    <span class={{ 'error-text': saveState === 'error' }} role="status">
      {saveState === 'saved' ? t('onlicode.saved') : saveState === 'error' ? t('onlicode.saveError') : ''}
    </span>
    <span class="spacer"></span>
    <span>Ln {cursor.line}, Col {cursor.column}</span>
  </footer>
</div>

{#if !project && !goingHome}
  <ProjectChooser onchoose={openProject} oncancel={() => go('launcher')} />
{/if}

<style>
  .workspace {
    display: flex;
    flex-direction: column;
    height: 100%;
    border: 1px solid var(--outline);
  }

  .body {
    display: flex;
    flex: 1;
    min-height: 0;
  }

  aside {
    flex: none;
    min-width: 0;
  }

  .column {
    display: flex;
    flex: 1;
    flex-direction: column;
    min-width: 0;
    min-height: 0;
  }

  .card {
    display: flex;
    flex-direction: column;
    min-width: 0;
    min-height: 0;
    background: var(--surface);
  }

  .editor-card {
    flex: 1;
  }

  .editor-body,
  .console-body {
    flex: 1;
    min-height: 0;
  }

  .tabbar {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 2px 6px 2px 10px;
    border-bottom: 1px solid var(--outline);
  }

  .dot {
    color: var(--accent);
    font-size: 12px;
  }

  .run {
    min-width: 110px;
  }

  .bottom {
    display: flex;
    flex: none;
    min-height: 0;
  }

  .console-card {
    flex: 1;
  }

  .console-card header {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
    padding-right: 6px;
    border-bottom: 1px solid var(--outline);
    background: var(--background);
  }

  h2 {
    padding: 5px 12px;
    background: var(--surface-high);
    font-size: 13px;
  }

  .status {
    display: flex;
    flex: none;
    gap: 12px;
    padding: 3px 8px;
    border-top: 1px solid var(--outline);
    background: var(--surface);
    color: var(--text-muted);
    font-size: 12px;
  }

  .hidden {
    display: none !important;
  }
</style>
