<script lang="ts">
  import { onDestroy, onMount, tick } from 'svelte';
  import CodeEditor from '../../components/CodeEditor.svelte';
  import Console from '../../components/Console.svelte';
  import Icon from '../../components/Icon.svelte';
  import Rail from '../../components/Rail.svelte';
  import RunIndicator from '../../components/RunIndicator.svelte';
  import Splitter from '../../components/Splitter.svelte';
  import TitleBar from '../../components/TitleBar.svelte';
  import { app, go } from '../../lib/app.svelte';
  import { ConsoleBuffer, type ConsoleKind } from '../../lib/console.svelte';
  import { confirm } from '../../lib/dialogs.svelte';
  import { t } from '../../lib/i18n';
  import { call, failure, isProblem } from '../../lib/ipc';
  import { chord } from '../../lib/keys';
  import {
    fileName,
    formatDate,
    newCase,
    type Diagnostic,
    type Entry,
    type Execution,
    type FailedCase,
    type JudgeInfo,
    type Session,
    type Status,
    type Version,
  } from '../../lib/leet';
  import { showMenuUnder } from '../../lib/menu.svelte';
  import { overlays } from '../../lib/overlays.svelte';
  import { toast } from '../../lib/toast.svelte';
  import { onBeforeClose } from '../../lib/window';
  import Cases from './Cases.svelte';
  import Compare from './Compare.svelte';
  import ExportDialog from './ExportDialog.svelte';
  import Generator, { type GeneratorSettings } from './Generator.svelte';
  import JudgeDialog from './JudgeDialog.svelte';
  import Metrics from './Metrics.svelte';
  import Result from './Result.svelte';
  import { Runner } from './runner.svelte';
  import Sessions from './Sessions.svelte';
  import Statement from './Statement.svelte';
  import Submissions from './Submissions.svelte';
  import Versions from './Versions.svelte';

  type Candidate = { name: string; code: string };
  type Extra = 'console' | 'performance';
  type Dock = 'cases' | 'result' | Extra;

  const SAVE_DELAY = 700;

  let session = $state<Session>();
  let choosing = $state(false);
  let side = $state<'statement' | 'submissions'>('statement');
  let sideOpen = $state(true);
  let sideWidth = $state(320);
  let dock = $state<Dock | null>('cases');
  /** La consola o el rendimiento, abiertos desde el menú como una pestaña más. */
  let extra = $state<Extra | null>(null);
  let dockHeight = $state(270);
  let toolchains = $state<{ home: string; label: string }[]>([]);
  /** Kotlin necesita un JDK 17 o posterior para compilar; sin él no se ofrece como lenguaje nuevo. */
  let kotlinReady = $state(false);
  let dirty = $state(false);
  let cursor = $state({ line: 1, column: 1 });
  let status = $state<{ icon: 'idle' | 'ok' | 'warning' | 'error'; text: string }>({ icon: 'idle', text: t('status.ready') });
  let metrics = $state<Execution | null>(null);
  /** Envíos terminados desde que se abrió la pantalla. */
  let sent = $state(0);
  let versionsOpen = $state(false);
  let exporting = $state<{ examples: string[]; judge: JudgeInfo | null } | null>(null);
  let comparing = $state<{ candidates: Candidate[]; session: string } | null>(null);
  let generating = $state<{ references: Candidate[]; session: string } | null>(null);

  let judging = $state<{ references: Candidate[]; session: string; why: string } | null>(null);

  let editor = $state<CodeEditor>();
  let cases = $state<Cases>();
  let problem = $state<Statement>();
  const console_ = new ConsoleBuffer();
  const runner = new Runner({
    session: () => session!,
    json: () => json(),
    code: () => editor!.getText(),
    showErrors: (errors) => editor!.setErrors(errors),
  });

  let saveTimer: ReturnType<typeof setTimeout> | undefined;
  let saving: Promise<boolean> = Promise.resolve(true);
  let version = 0;
  /** La sesión abierta se borró desde el diálogo: no se vuelve a guardar. */
  let deleted = false;

  const language = $derived(session?.language === 'KOTLIN' ? 'kotlin' : 'java');
  const running = $derived(runner.running);
  const jdk = $derived(
    toolchains.find((tool) => tool.home.toLowerCase() === session?.jdkHome?.toLowerCase()) ?? toolchains[0],
  );
  $effect(() => {
    void app.settings.extraJdkFolders;
    void loadToolchains();
  });
  const json = () => {
    session!.code = editor!.getText();
    return JSON.stringify(session);
  };

  // ── Sesión ──────────────────────────────────────────────────────

  async function loadToolchains() {
    toolchains = (await call<typeof toolchains | null>('toolchains')) ?? [];
    kotlinReady = (await call<boolean | null>('kotlin_ready')) ?? false;
  }

  async function load(next: Session) {
    clearTimeout(saveTimer);
    choosing = false;
    deleted = false;
    session = next;
    dirty = false;
    await tick();
    editor!.setText(session.code);
    metrics = null;
    console_.clear();
    runner.reset();
    dock = 'cases';
    extra = null;
    status = { icon: 'idle', text: t('status.ready') };
    const missing = session.jdkHome && jdk?.home.toLowerCase() !== session.jdkHome.toLowerCase();
    if (missing) status = { icon: 'warning', text: t('status.jdkUnavailable', jdk?.label ?? t('status.none')) };
    editor!.focus();
  }

  function scheduleSave() {
    dirty = true;
    version++;
    clearTimeout(saveTimer);
    saveTimer = setTimeout(save, SAVE_DELAY);
  }

  /** Guarda lo pendiente. `false` si no se pudo. */
  function save(): Promise<boolean> {
    clearTimeout(saveTimer);
    saving = saving.then(async () => {
      if (!session || !editor || deleted) return true;
      const owner = session;
      const saved = version;
      try {
        const at = await call<number>('save_session', { session: json() });
        owner.updatedAt = at ?? Date.now();
        if (saved === version) dirty = false;
        return true;
      } catch {
        status = { icon: 'error', text: t('status.saveFailed') };
        return false;
      }
    });
    return saving;
  }

  function oncode() {
    scheduleSave();
    runner.codeChanged();
  }

  async function switchSession() {
    if (running || !(await save())) return;
    choosing = true;
  }

  function chooserCancelled() {
    choosing = false;
    if (!session || deleted) void leave(true);
  }

  async function leave(force = false) {
    if (session && !force && !(await save())) {
      const accepted = await confirm({
        title: t('onlicode.closeUnsavedTitle'),
        message: t('onlicode.closeUnsaved'),
        okText: t('onlicode.closeAnyway'),
      });
      if (!accepted) return;
    }
    runner.stop();
    clearTimeout(saveTimer);
    await call('close_session', { id: deleted ? null : (session?.id ?? null) });
    await go('launcher');
  }

  // ── Versiones ───────────────────────────────────────────────────

  async function saveVersion() {
    if (!session) return;
    const name = `v${session.versions.length + 1}`;
    session.versions.push({ name, savedAt: Date.now(), code: editor!.getText() });
    if (await save()) toast('ok', t('status.versionSaved', name));
  }

  function replaceCode(code: string) {
    const view = editor!.editorView();
    view.dispatch({ changes: { from: 0, to: view.state.doc.length, insert: code }, userEvent: 'input' });
  }

  /** Pone un código en el editor, con el lenguaje que tenía, y permite volver atrás. */
  function putCode(name: string, code: string, nextLanguage = session!.language) {
    if (running) return;
    const before = { code: editor!.getText(), language: session!.language };
    if (before.code === code && before.language === nextLanguage) {
      toast('info', t('status.versionSame', name));
      return;
    }
    const owner = session!.id;
    const put = (wanted: typeof before) => {
      session!.language = wanted.language;
      replaceCode(wanted.code);
      scheduleSave();
    };
    put({ code, language: nextLanguage });
    toast('ok', t('status.versionLoaded', name), t('action.undo'), () => {
      if (session?.id === owner && !runner.running) put(before);
    });
  }

  const loadVersion = (wanted: Version) => putCode(wanted.name, wanted.code);
  const loadSubmission = (entry: Entry) =>
    putCode(t('submissions.one', formatDate(entry.at)), entry.code, entry.language);

  function candidates(): Candidate[] {
    return [
      { name: t('candidate.editor'), code: editor!.getText() },
      ...session!.versions.map((v) => ({ name: v.name, code: v.code })),
    ];
  }

  // ── Lenguaje y JDK ──────────────────────────────────────────────

  async function changeLanguage(next: string) {
    if (!session || next === session.language) return;
    type Sample = [string, { name: string; input: string; expected: string }[]];
    const [before, after] = await Promise.all([
      call<Sample>('sample_of', { language: session.language }),
      call<Sample>('sample_of', { language: next }),
    ]);
    // El ejemplo sin tocar cambia con el lenguaje; lo escrito por el usuario, no.
    if (editor!.getText() === before[0]) replaceCode(after[0]);
    const untouched =
      session.cases.length === before[1].length &&
      session.cases.every((c, i) => c.input === before[1][i].input && c.expected === before[1][i].expected);
    if (untouched) {
      session.cases = after[1].map((c) => newCase(c.name, c.input, c.expected));
    }
    session.language = next;
    scheduleSave();
  }

  async function addJdk() {
    let added: number | null;
    try {
      added = await call<number | null>('add_jdk_folder', { title: t('chooser.jdkTitle') });
    } catch (error) {
      toast('error', failure(error));
      return;
    }
    if (added === null) return;
    // Sin esto, Ajustes guardaría después la lista de carpetas anterior.
    app.settings = (await call<typeof app.settings | null>('current_settings')) ?? app.settings;
    await loadToolchains();
    status = added
      ? { icon: 'ok', text: t('status.jdkAdded', String(added)) }
      : { icon: 'warning', text: t('status.noNewJdk') };
  }

  // ── Ejecución ───────────────────────────────────────────────────

  /** Un fallo de la aplicación, no de la solución. */
  function fail(error: unknown) {
    if (runner.running) runner.end('error', t('status.internalError'));
    console_.closingLine('error', t('error.internal', failure(error)));
    openExtra('console');
  }

  const statusKey: Record<Status, string> = {
    OK: 'status.ok',
    COMPILE_ERROR: 'status.compileError',
    RUNTIME_ERROR: 'status.runtimeError',
    TIMEOUT: 'status.timeout',
    STOPPED: 'status.stopped',
    INTERNAL_ERROR: 'status.internalError',
  };

  function section(titleKey: string, kind: ConsoleKind, text: string) {
    if (!text) return;
    console_.line('info', t(titleKey));
    console_.append(kind, text.endsWith('\n') ? text : `${text}\n`);
  }

  async function runMain() {
    if (running || !session) return;
    metrics = null;
    console_.clear();
    editor!.setErrors([]);
    openExtra('console');
    const source = editor!.getText();
    console_.line('info', t('onlicode.runStart', fileName(session.language)));
    runner.begin('main', t('status.compiling'));
    try {
      const result = await call<Execution>('run_solution', { session: json() });
      if (result.status === 'STOPPED') {
        console_.closingLine('warning', t('status.stopped'));
        runner.end('warning', t('status.stopped'));
        return;
      }
      const state = result.status === 'OK' ? 'ok' : result.status === 'TIMEOUT' ? 'warning' : 'error';
      runner.end(state, t(statusKey[result.status]));
      const broken = result.status === 'COMPILE_ERROR';
      const text = broken
        ? t('status.compileError')
        : t('editor.compiledIn', (result.compileNanos / 1e6).toFixed(0));
      runner.compiledWith(source, !broken, text, result.diagnostics);
      metrics = result;
      section('console.compile', 'err', result.compileOutput);
      section('console.stdout', 'out', result.stdout);
      section('console.stderr', 'err', result.stderr);
      if (!result.compileOutput && !result.stdout && !result.stderr) console_.line('info', t('console.noOutput'));
      console_.closingLine(state, t(statusKey[result.status]));
    } catch (error) {
      fail(error);
    }
  }

  /** La ficha tiene que valer para poder usar la firma. */
  async function validated(): Promise<boolean> {
    try {
      await problem!.validate();
      return true;
    } catch (error) {
      toast('error', failure(error));
      return false;
    }
  }

  /** Prueba los casos propios, o solo uno. Los del juez, nunca. */
  async function runCases(only?: string) {
    if (running || !session || !cases || !(await validated())) return;
    const ids = only ? [only] : session.cases.map((c) => c.id);
    if (!ids.length) {
      dock = 'cases';
      toast('warning', t('cases.empty'));
      return;
    }
    let typedError: string | null;
    try {
      typedError = await cases.typedError(ids);
    } catch (error) {
      toast('error', failure(error));
      return;
    }
    if (typedError) {
      dock = 'cases';
      toast('warning', t('leet.typedError', typedError));
      return;
    }
    dock = 'result';
    try {
      await runner.run(ids);
    } catch (error) {
      fail(error);
    }
  }

  async function submit() {
    if (running || !session || !(await validated())) return;
    const before = dock;
    dock = 'result';
    try {
      await runner.submit();
      sent++;
    } catch (error) {
      if (isProblem(error) && error.key.startsWith('judge.')) {
        dock = before;
        openJudge(t(error.key));
      } else {
        fail(error);
      }
    }
  }

  /** El botón que empezó algo es el que lo detiene; lo que sale del menú lo detiene «Ejecutar». */
  const stopsRun = $derived(running && runner.mode !== 'submit');
  function press(action: () => void, stops: boolean) {
    if (!stops) action();
    else if (!runner.justStarted) runner.stop();
  }

  function addFailed(failed: FailedCase) {
    session!.cases.push({
      ...newCase(t('cases.fromJudge', String(failed.index + 1)), failed.input, failed.expected ?? ''),
      data: true,
      hasExpected: failed.expected !== null,
      language: session!.language,
    });
    cases!.select(session!.cases.at(-1)!.id);
    scheduleSave();
    toast('ok', t('cases.addedFromJudge'));
  }

  // ── Generador y comparador ──────────────────────────────────────

  /** Por qué no se pueden generar casos con esta firma; `null` si se puede. */
  const noGenerator = () =>
    call<string | null>('check_generator', { session: json() }).then((why) => why && t(why), failure);

  function openGenerator() {
    if (running || !session) return;
    generating = { references: candidates(), session: json() };
  }

  async function generate(settings: GeneratorSettings, reference: Candidate) {
    generating = null;
    const owner = session!.id;
    runner.begin('generate', t('gen.running'));
    try {
      const result = await call<{ cases: string; compiled: boolean; compileOutput: string; missing: number; stopped: boolean }>(
        'generate_cases',
        { session: json(), settings, referenceName: reference.name, referenceCode: reference.code },
      );
      if (result.stopped || session?.id !== owner) {
        runner.end('warning', t('status.stopped'));
      } else if (!result.compiled) {
        console_.clear();
        section('console.compile', 'err', result.compileOutput);
        openExtra('console');
        runner.end('error', t('gen.refNoCompile'));
      } else {
        const added: Session['cases'] = JSON.parse(result.cases);
        session.cases.push(...added);
        dock = 'cases';
        scheduleSave();
        if (result.missing) runner.end('warning', t('gen.partial', String(result.missing)));
        else runner.end('ok', t('gen.done', String(added.length)));
      }
    } catch (error) {
      fail(error);
    }
  }

  function openJudge(why = '') {
    if (running || !session) return;
    judging = { references: candidates(), session: json(), why };
  }

  function openComparison() {
    if (running || !session) return;
    versionsOpen = false;
    comparing = { candidates: candidates(), session: json() };
  }

  // ── Ficha ───────────────────────────────────────────────────────

  async function askExport() {
    if (!(await validated())) return;
    await save();
    const examples = session!.cases.filter((c) => c.example).map((c) => c.name);
    try {
      exporting = { examples, judge: await call<JudgeInfo | null>('judge_info', { session: json() }) };
    } catch (error) {
      toast('error', failure(error));
    }
  }

  async function exportProblem(includeJudge: boolean) {
    exporting = null;
    try {
      const safe = session!.name.trim().replace(/[\\/:*?"<>|]+/g, '-') || 'problema';
      const name = `${safe}.codebench.json`;
      if (await call<boolean>('export_problem', { session: json(), fileName: name, includeJudge })) {
        toast('ok', t('leet.exported'));
      }
    } catch (error) {
      toast('error', failure(error));
    }
  }

  const openOriginal = () =>
    call('open_url', { url: session!.origin }).catch((error) => toast('error', failure(error)));

  // ── Interfaz ────────────────────────────────────────────────────

  function openExtra(wanted: Extra) {
    extra = wanted;
    dock = wanted;
  }

  function closeExtra() {
    if (dock === extra) dock = 'result';
    extra = null;
  }

  function clearDock() {
    if (dock === 'console') console_.clear();
    else if (dock === 'result' && !running) runner.outcome = null;
  }

  async function saveRequested() {
    if (await save()) status = { icon: 'ok', text: t('status.saved') };
  }

  async function moreMenu(button: Element) {
    const reason = await noGenerator();
    if (!session) return;
    showMenuUnder(button, [
      { label: t('judge.menu'), disabled: running, action: () => openJudge() },
      { label: t('leet.generate'), disabled: running || !!reason, reason, action: openGenerator },
      null,
      { label: t('leet.versions'), action: () => (versionsOpen = true) },
      { label: t('leet.compare'), shortcut: 'Ctrl+Shift+C', disabled: running, action: openComparison },
      null,
      { label: t('leet.main'), disabled: running, action: runMain },
      { label: t('panel.console'), action: () => openExtra('console') },
      { label: t('panel.performance'), action: () => openExtra('performance') },
      null,
      { label: t('leet.copy'), action: () => void navigator.clipboard.writeText(editor!.getText()) },
      { label: t('leet.export'), action: askExport },
      { label: t('leet.openOriginal'), disabled: !session?.origin, action: openOriginal },
      { label: t('action.help'), shortcut: 'F1', action: () => (overlays.help = true) },
    ]);
  }

  function openSource(file: string, line: number) {
    if (session && file === fileName(session.language)) editor!.goToLine(line);
    else toast('info', t('console.notInProject', file));
  }

  const shortcuts: Record<string, (event: KeyboardEvent) => void> = {
    'ctrl+enter': () => runCases(),
    'ctrl+shift+enter': submit,
    'ctrl+shift+c': openComparison,
    'ctrl+f2': () => runner.stop(),
    'ctrl+s': saveRequested,
    'ctrl+l': clearDock,
    // Dentro del editor la búsqueda la abre él.
    'ctrl+f': (event) => {
      if (!(event.target as Element).closest?.('.cm-editor')) editor?.toggleSearch();
    },
    'ctrl+shift+f': () => editor?.toggleSearch(),
  };

  function onkeydown(event: KeyboardEvent) {
    const action = session && !choosing && shortcuts[chord(event)];
    if (!action) return;
    event.preventDefault();
    action(event);
  }

  onMount(() => {
    const unguard = onBeforeClose(async () => {
      await leave();
      return false;
    });
    void (async () => {
      await loadToolchains();
      const last = await call<string | null>('leet_start');
      if (last) await load(JSON.parse(last));
      else choosing = true;
    })();
    return unguard;
  });

  onDestroy(() => clearTimeout(saveTimer));
</script>

<svelte:window {onkeydown} />

<div class="workspace">
  <TitleBar title="CodeBench / Leet" detail={session ? t('problem.format', session.name) : ''}>
    <button class="btn small" title={t('tooltip.sessions')} disabled={running || !session} onclick={switchSession}>
      {t('action.sessions')}
    </button>
  </TitleBar>
  <div class="body">
    <Rail
      top={[
        { icon: 'folder', label: t('leet.problem'), active: sideOpen, action: () => (sideOpen = !sideOpen) },
        { icon: 'search', label: t('tooltip.find'), action: () => editor?.toggleSearch() },
      ]}
      bottom={[{ icon: 'gear', label: t('action.settings'), action: () => (overlays.settings = true) }]}
    />
    {#if session}
      <div class="main">
        <div class="toolbar">
          <button
            class={['btn', 'run', { stop: stopsRun }]}
            disabled={stopsRun ? runner.stopping : running}
            title={t(stopsRun ? 'tooltip.stop' : 'tooltip.runCases')}
            onclick={() => press(runCases, stopsRun)}
          >
            {t(!stopsRun ? 'action.run' : runner.stopping ? 'status.stopping' : 'action.stop')}
          </button>
          <button
            class={['btn', 'run', 'submit', runner.mode === 'submit' ? 'stop' : 'primary']}
            disabled={runner.mode === 'submit' ? runner.stopping : running}
            title={t(runner.mode === 'submit' ? 'tooltip.stop' : 'tooltip.submit')}
            onclick={() => press(submit, runner.mode === 'submit')}
          >
            {t(runner.mode !== 'submit' ? 'action.submit' : runner.stopping ? 'status.stopping' : 'action.stop')}
          </button>
          <span class="spacer"></span>
          <button
            class="btn"
            title={t('leet.moreActions')}
            aria-label={t('leet.moreActions')}
            onclick={(event) => moreMenu(event.currentTarget)}><Icon name="dots" /></button
          >
        </div>
        <div class="split">
          <aside class={{ hidden: !sideOpen }} style:width="{sideWidth}px">
            <div class="sidetabs" role="tablist" aria-label={t('leet.problem')}>
              {#each ['statement', 'submissions'] as const as name (name)}
                <button class="chip" role="tab" aria-selected={side === name} onclick={() => (side = name)}>
                  {t(`leet.${name}`)}
                </button>
              {/each}
            </div>
            <div class={['pane', { hidden: side !== 'statement' }]}>
              <Statement bind:this={problem} {session} onchange={scheduleSave} />
            </div>
            {#if side === 'submissions'}
              <div class="pane"><Submissions id={session.id} {sent} busy={running} onload={loadSubmission} /></div>
            {/if}
          </aside>
          {#if sideOpen}
            <Splitter
              direction="vertical"
              label={t('leet.problem')}
              onmove={(delta) => (sideWidth = Math.max(200, Math.min(sideWidth + delta, 520)))}
            />
          {/if}
          <div class="column">
            <section class="editor-card">
              <div class="tabbar small">
                <span class="mono muted" aria-hidden="true">&lt;&gt;</span>
                <span>{fileName(session.language)}</span>
                {#if dirty}<span class="dot" title={t('onlicode.unsaved')}>●</span>{/if}
              </div>
              <div class="editor-body">
                <CodeEditor
                  bind:this={editor}
                  {language}
                  label={fileName(session.language)}
                  onchange={oncode}
                  oncursor={(line, column) => (cursor = { line, column })}
                />
              </div>
            </section>
            {#if dock}
              <Splitter
                direction="horizontal"
                label={t('panel.result')}
                onmove={(delta) => (dockHeight = Math.max(100, Math.min(dockHeight - delta, 520)))}
              />
            {/if}
            <section class="dock" style:height={dock ? `${dockHeight}px` : undefined}>
              <header>
                <div class="row docktabs" role="tablist" aria-label={t('panel.result')}>
                  {#each ['cases', 'result', extra] as const as name (name)}
                    {#if name}
                      <button
                        class="chip"
                        role="tab"
                        aria-selected={dock === name}
                        onclick={() => (dock = dock === name ? null : name)}
                      >
                        {t(name === 'cases' ? 'panel.tests' : `panel.${name}`)}
                      </button>
                    {/if}
                  {/each}
                  {#if extra}
                    <button
                      class="btn small close"
                      title={t('leet.closeTab', t(`panel.${extra}`))}
                      aria-label={t('leet.closeTab', t(`panel.${extra}`))}
                      onclick={closeExtra}><Icon name="close" size={10} /></button
                    >
                  {/if}
                </div>
                <span class="spacer"></span>
                <RunIndicator state={runner.state} text={runner.text} />
              </header>
              <div class={['dock-body', { hidden: dock !== 'cases' }]}>
                <Cases
                  bind:this={cases}
                  {session}
                  marks={runner.marks}
                  busy={running}
                  onchange={scheduleSave}
                  onedit={(id) => runner.caseChanged(id)}
                  onrun={runCases}
                />
              </div>
              {#if dock === 'result'}
                <div class="dock-body">
                  <Result
                    outcome={runner.outcome}
                    {running}
                    {session}
                    errors={runner.compiled.errors}
                    onadd={addFailed}
                    online={(line) => editor!.goToLine(line)}
                  />
                </div>
              {:else if dock === 'console'}
                <div class="dock-body">
                  <Console buffer={console_} emptyText={t('leet.consoleEmpty')} onsource={openSource} />
                </div>
              {:else if dock === 'performance'}
                <div class="dock-body"><Metrics execution={metrics} /></div>
              {/if}
            </section>
          </div>
        </div>
        <div class="footer small muted">
          <span class={runner.compiled.state}>{runner.compiled.text}</span>
          {#if runner.compiled.errors.length}
            <button class="btn small" title={t('tooltip.firstError')} onclick={() => editor!.goToLine(runner.compiled.errors[0].line)}>
              {t(runner.compiled.errors.length === 1 ? 'editor.errorOne' : 'editor.errorMany', String(runner.compiled.errors.length))}
            </button>
          {/if}
          <span class="spacer"></span>
          <span>Ln {cursor.line}, Col {cursor.column}</span>
        </div>
      </div>
    {/if}
  </div>
  <footer class="status small">
    <span class={['message', status.icon]} title={status.text} role="status">{status.text}</span>
    {#if session}
      <select
        aria-label={t('label.language')}
        title={t('tooltip.language')}
        value={session.language}
        disabled={running}
        onchange={(event) => changeLanguage(event.currentTarget.value)}
      >
        <option value="JAVA">Java</option>
        {#if kotlinReady || session.language === 'KOTLIN'}
          <option value="KOTLIN">Kotlin</option>
        {/if}
      </select>
      <select
        class="jdk"
        aria-label={t('label.jdk')}
        title={t('tooltip.jdk')}
        value={jdk?.home ?? ''}
        disabled={running}
        onchange={(event) => {
          session!.jdkHome = event.currentTarget.value;
          scheduleSave();
        }}
      >
        {#each toolchains as tool (tool.home)}
          <option value={tool.home}>{tool.label}</option>
        {/each}
      </select>
      <button class="btn small" title={t('tooltip.addJdk')} onclick={addJdk}>{t('action.addJdk')}</button>
    {/if}
  </footer>
</div>

{#if choosing}
  <Sessions
    onchoose={(chosen) => {
      if (chosen.id === session?.id && !deleted) choosing = false;
      else void load(chosen);
    }}
    oncancel={chooserCancelled}
    ondelete={(id) => {
      if (id === session?.id) {
        deleted = true;
        clearTimeout(saveTimer);
      }
    }}
  />
{/if}
{#if exporting}
  <ExportDialog
    examples={exporting.examples}
    judge={exporting.judge}
    onexport={exportProblem}
    onclose={() => (exporting = null)}
  />
{/if}
{#if versionsOpen && session}
  <Versions
    versions={session.versions}
    busy={running}
    onsave={saveVersion}
    onload={loadVersion}
    oncompare={openComparison}
    onclose={() => (versionsOpen = false)}
  />
{/if}
{#if comparing}
  <Compare candidates={comparing.candidates} session={comparing.session} onclose={() => (comparing = null)} />
{/if}
{#if judging && session}
  <JudgeDialog
    session={judging.session}
    id={session.id}
    language={session.language}
    references={judging.references}
    why={judging.why}
    onchange={() => {}}
    onsignature={() => {
      judging = null;
      side = 'statement';
      sideOpen = true;
      problem!.show('signature');
    }}
    onclose={() => (judging = null)}
  />
{/if}
{#if generating}
  <Generator
    references={generating.references}
    session={generating.session}
    ongenerate={generate}
    onclose={() => (generating = null)}
  />
{/if}

<style>
  .workspace {
    display: flex;
    flex-direction: column;
    height: 100%;
    border: 1px solid var(--outline);
  }

  .body,
  .split {
    display: flex;
    flex: 1;
    min-height: 0;
  }

  .main,
  .column {
    display: flex;
    flex: 1;
    flex-direction: column;
    min-width: 0;
    min-height: 0;
  }

  .toolbar {
    display: flex;
    align-items: center;
    gap: 4px;
    padding: 3px 8px;
    border-bottom: 1px solid var(--outline);
    background: var(--surface);
  }

  .run {
    min-width: 96px;
  }

  aside {
    display: flex;
    flex: none;
    flex-direction: column;
    min-width: 200px;
    min-height: 0;
    background: var(--surface);
  }

  .sidetabs {
    display: flex;
    flex: none;
    gap: 2px;
    padding: 2px 4px;
    border-bottom: 1px solid var(--outline);
  }

  .pane {
    display: flex;
    flex: 1;
    flex-direction: column;
    gap: 8px;
    min-height: 0;
    padding: 10px 12px;
    overflow: auto;
  }

  .editor-card {
    display: flex;
    flex: 1;
    flex-direction: column;
    min-height: 80px;
    background: var(--surface);
  }

  .editor-body {
    flex: 1;
    min-height: 0;
  }

  .tabbar {
    display: flex;
    align-items: center;
    gap: 6px;
    padding: 4px 10px;
    border-bottom: 1px solid var(--outline);
  }

  .dot {
    color: var(--accent);
  }

  .dock {
    display: flex;
    flex: 0 1 auto;
    flex-direction: column;
    min-height: 30px;
    background: var(--surface);
  }

  .dock header {
    display: flex;
    flex: none;
    align-items: center;
    gap: 2px;
    padding: 2px 8px 2px 4px;
    border-bottom: 1px solid var(--outline);
  }

  .chip {
    height: 26px;
    padding: 0 12px;
    border: 0;
    border-radius: 3px;
    background: transparent;
    color: var(--text-muted);
    cursor: pointer;
  }

  .chip:hover {
    background: var(--surface-hover);
  }

  .chip[aria-selected='true'] {
    background: var(--surface-high);
    color: var(--text);
  }

  .dock-body {
    display: flex;
    flex: 1;
    flex-direction: column;
    min-height: 0;
  }

  .dock-body > :global(*) {
    flex: 1;
    min-height: 0;
  }

  .docktabs {
    gap: 2px;
  }

  .close {
    padding: 0 6px;
  }

  .footer,
  .status {
    display: flex;
    flex: none;
    align-items: center;
    gap: 8px;
    min-height: 26px;
    padding: 0 8px;
    border-top: 1px solid var(--outline);
    background: var(--background);
  }

  .ok {
    color: var(--success);
  }

  .warning {
    color: var(--warning);
  }

  .error {
    color: var(--error);
  }

  .message {
    flex: 1;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .message.idle {
    color: var(--text-muted);
  }

  .jdk {
    max-width: 220px;
  }

  .hidden {
    display: none !important;
  }
</style>
