<script lang="ts">
  import Icon, { type IconName } from '../../components/Icon.svelte';
  import { t } from '../../lib/i18n';
  import type { Diagnostic, FailedCase, Session } from '../../lib/leet';
  import { toast } from '../../lib/toast.svelte';
  import { markOf, tally, toneOf, type Mark, type Outcome, type RunOutcome } from './runner.svelte';

  let {
    outcome,
    running,
    session,
    errors,
    onadd,
    online,
  }: {
    outcome: Outcome | null;
    running: boolean;
    session: Session;
    errors: Diagnostic[];
    /** Copia a los casos propios el caso juez que falló. */
    onadd: (failed: FailedCase) => void;
    online: (line: number) => void;
  } = $props();

  /** Lo que se enseña de un valor; el resto se copia. */
  const SHOWN = 2_000;
  /** Un caso propio viaja en la sesión, que se guarda al escribir. */
  const MAX_ADDED = 100 * 1024;

  let chosen = $state<string | null>(null);
  let host = $state<HTMLDivElement>();

  const run = $derived(outcome?.kind === 'run' ? outcome : null);
  const sent = $derived(outcome?.kind === 'submit' ? outcome : null);
  // Sin elegir ninguno se enseña el primero que falla.
  const ran = $derived.by(() => {
    if (!run) return undefined;
    const picked = run.cases.find((c) => c.test.id === chosen);
    return picked ?? run.cases.find((c) => !['PASSED', 'NONE'].includes(markOf(c))) ?? run.cases[0];
  });

  const ICONS: Partial<Record<Mark, IconName>> = { PASSED: 'ok', FAILED: 'error', ERROR: 'error', TIMEOUT: 'warning' };

  const headline = $derived.by((): { tone: 'ok' | 'warning' | 'error' | 'muted'; text: string; note: string } => {
    if (run) {
      if (run.compileOutput !== null) return { tone: 'error', text: t('verdict.COMPILE_ERROR'), note: '' };
      if (running) return { tone: 'muted', text: t('status.running'), note: '' };
      if (run.stopped) return { tone: 'warning', text: t('status.stopped'), note: '' };
      const { passed, total, failed } = tally(run.cases);
      const missing = run.cases.length - total;
      const note = [
        total ? t('result.own', String(passed), String(total)) : '',
        missing ? t('result.withoutExpected', String(missing)) : '',
      ];
      const text = failed ? t('status.testsFailed') : t(total ? 'result.passed' : 'status.finished');
      return { tone: failed ? 'error' : total ? 'ok' : 'muted', text, note: note.filter(Boolean).join(' · ') };
    }
    const result = sent?.result;
    if (!result) {
      const stopped = sent?.stopped;
      return { tone: stopped ? 'warning' : 'muted', text: t(stopped ? 'status.stopped' : 'result.judging'), note: '' };
    }
    const counts = t('submit.passed', String(result.passed), String(result.total));
    const quiet = result.verdict === 'COMPILE_ERROR' || result.verdict === 'INTERNAL_ERROR';
    return { tone: toneOf(result.verdict), text: t(`verdict.${result.verdict}`), note: quiet ? '' : counts };
  });

  const ms = (nanos: number) => `${(nanos / 1e6).toFixed(nanos < 1e7 ? 2 : 0)} ms`;
  const mb = (bytes: number) => `${(bytes / 1024 / 1024).toFixed(1)} MB`;

  const failed = $derived(sent?.result?.failed ?? null);
  const added = $derived(!!failed && session.cases.some((c) => c.data && c.input === failed.input));
  const tooBig = $derived(
    !!failed && new Blob([failed.input, failed.expected ?? '']).size > MAX_ADDED,
  );

  async function copy(text: string) {
    try {
      await navigator.clipboard.writeText(text);
      toast('ok', t('result.copied'));
    } catch {
      toast('error', t('result.copyFailed'));
    }
  }

  function onkeydown(event: KeyboardEvent, shown: RunOutcome) {
    const step = event.key === 'ArrowRight' ? 1 : event.key === 'ArrowLeft' ? -1 : 0;
    if (!step) return;
    event.preventDefault();
    const at = (shown.cases.indexOf(ran!) + step + shown.cases.length) % shown.cases.length;
    chosen = shown.cases[at].test.id;
    host?.querySelectorAll<HTMLElement>('[role="tab"]')[at]?.focus();
  }

  // Cada ejecución vuelve a enseñar su primer fallo.
  let last: Outcome | null = null;
  $effect.pre(() => {
    if (outcome !== last) chosen = null;
    last = outcome;
  });

</script>

{#snippet value(label: string, text: string, tone = '')}
  <div class="value">
    <span class="row small muted">
      {label}
      {#if text.length > SHOWN}
        <span>{t('result.cut', SHOWN, text.length)}</span>
        <button class="btn small" onclick={() => copy(text)}>{t('result.copyAll')}</button>
      {/if}
    </span>
    <pre class={['mono', tone]}>{text.length > SHOWN ? `${text.slice(0, SHOWN)}…` : text || t('tests.emptyValue')}</pre>
  </div>
{/snippet}

<div class="result" bind:this={host}>
  {#if !outcome}
    <p class="muted small">{t('result.empty')}</p>
  {:else}
    <div class="headline" role="status">
      <strong class={headline.tone} data-headline>{headline.text}</strong>
      {#if headline.note}<span class="muted" data-note>{headline.note}</span>{/if}
      {#if outcome.stale}<span class="small warning">{t('leet.stale')}</span>{/if}
    </div>

    {#if run}
      {#if run.compileOutput !== null}
        {#if errors.length}
          <button class="btn small line" onclick={() => online(errors[0].line)}>
            {t('result.goToLine', String(errors[0].line))}
          </button>
        {/if}
        <pre class="mono bad">{run.compileOutput}</pre>
      {:else if ran}
        <div class="tabs" role="tablist" aria-label={t('panel.tests')}>
          {#each run.cases as item (item.test.id)}
            {const mark = $derived(markOf(item))}
            {const icon = $derived(ICONS[mark])}
            <button
              role="tab"
              aria-selected={item === ran}
              tabindex={item === ran ? 0 : -1}
              title={mark === 'NONE' ? item.test.name : `${item.test.name} · ${t(`mark.${mark}`)}`}
              onclick={() => (chosen = item.test.id)}
              onkeydown={(event) => onkeydown(event, run)}
            >
              {#if icon}<span class={icon}><Icon name={icon} size={12} /></span>{/if}
              <span class="name">{item.test.name}</span>
            </button>
          {/each}
        </div>
        {@render value(t('col.input'), ran.test.input)}
        {#if ran.test.hasExpected}
          {@render value(t('col.expected'), ran.test.expected)}
        {:else if ran.reference !== undefined}
          {@render value(t('result.byReference'), ran.reference)}
        {/if}
        {#if ran.result}
          {const mark = $derived(markOf(ran))}
          {#if ran.result.status === 'PASSED' || ran.result.status === 'FAILED'}
            {const observed = $derived(ran.test.data ? (session.signature?.observedArgument ?? -1) : -1)}
            {#if observed >= 0}
              <p class="small muted">{t('tests.observedArg', session.signature!.names[observed])}</p>
            {/if}
            {@render value(
              mark === 'NONE' ? `${t('col.actual')} · ${t('leet.noExpected')}` : t('col.actual'),
              ran.result.actual,
              mark === 'PASSED' ? 'good' : mark === 'NONE' ? '' : 'bad',
            )}
          {:else}
            {@render value(t(`mark.${ran.result.status}`), ran.result.message, 'bad')}
          {/if}
          {#if ran.result.stdout}{@render value(t('result.stdout'), ran.result.stdout)}{/if}
        {/if}
      {/if}
    {:else if sent}
      {#if running}
        <progress value={sent.progress?.done ?? 0} max={sent.progress?.total ?? 1} aria-label={t('result.judging')}></progress>
        {#if sent.progress}
          <p class="small muted">{t('judge.progress', String(sent.progress.done), String(sent.progress.total))}</p>
        {/if}
      {/if}
      {#if sent.result}
        {const result = $derived(sent.result)}
        {#if result.verdict === 'COMPILE_ERROR' || result.verdict === 'INTERNAL_ERROR'}
          {#if errors.length}
            <button class="btn small line" onclick={() => online(errors[0].line)}>
              {t('result.goToLine', String(errors[0].line))}
            </button>
          {/if}
          <pre class="mono bad">{result.message}</pre>
        {:else}
          <p class="small muted" data-stats>
            {t('result.slowest', ms(result.slowestNanos), String(result.timeLimitMs))}
            {#if result.heapUsedBytes >= 0}· {t('result.memory', mb(result.heapUsedBytes))}{/if}
          </p>
          {#if result.verdict === 'ACCEPTED'}
            <p class="small muted">
              {t('result.localOnly')}
              {#if result.timingOnly}{t('result.timingOnly', String(result.timingOnly))}{/if}
            </p>
          {/if}
        {/if}
        {#if failed}
          <div class="row">
            <span class="small">{t('result.failedCase', String(failed.index + 1))}</span>
            <button
              class="btn small"
              disabled={added || tooBig}
              title={tooBig ? t('result.tooBig') : ''}
              onclick={() => onadd(failed)}>{t(added ? 'result.added' : 'result.add')}</button
            >
            {#if tooBig && !added}<span class="small muted">{t('result.tooBig')}</span>{/if}
          </div>
          {@render value(t('col.input'), failed.input)}
          {#if failed.expected !== null}{@render value(t('col.expected'), failed.expected)}{/if}
          {#if failed.actual !== null}{@render value(t('col.actual'), failed.actual, 'bad')}{/if}
          {#if result.message}{@render value(t('result.message'), result.message, 'bad')}{/if}
        {/if}
      {/if}
    {/if}
  {/if}
</div>

<style>
  .result {
    display: flex;
    flex-direction: column;
    gap: 8px;
    height: 100%;
    padding: 10px 12px;
    overflow: auto;
  }

  .result > * {
    flex: none;
  }

  .headline {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    gap: 4px 12px;
  }

  strong {
    font-size: 17px;
  }

  .tabs {
    display: flex;
    gap: 4px;
    overflow-x: auto;
    scrollbar-width: thin;
  }

  .tabs button {
    display: flex;
    flex: none;
    align-items: center;
    gap: 5px;
    max-width: 200px;
    height: 26px;
    padding: 0 10px;
    border: 0;
    border-radius: 4px;
    background: transparent;
    color: var(--text-muted);
    font-size: 12px;
    cursor: pointer;
  }

  .tabs button:hover {
    background: var(--surface-hover);
  }

  .tabs button[aria-selected='true'] {
    background: var(--surface-high);
    color: var(--text);
  }

  .name {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .value {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }

  pre {
    margin: 0;
    padding: 6px 8px;
    border-radius: 3px;
    background: var(--surface-high);
    font-size: 12px;
    white-space: pre-wrap;
    overflow-wrap: anywhere;
    user-select: text;
  }

  .line {
    align-self: flex-start;
  }

  progress {
    width: min(320px, 100%);
    height: 6px;
    accent-color: var(--accent);
  }

  .ok,
  .good {
    color: var(--success);
  }

  .warning {
    color: var(--warning);
  }

  .error,
  .bad {
    color: var(--error);
  }
</style>
