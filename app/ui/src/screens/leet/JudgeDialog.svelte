<script lang="ts">
  import { Channel } from '@tauri-apps/api/core';
  import { onDestroy } from 'svelte';
  import Modal from '../../components/Modal.svelte';
  import { confirm } from '../../lib/dialogs.svelte';
  import { t } from '../../lib/i18n';
  import { call, isProblem } from '../../lib/ipc';
  import type { BuildReply, JudgeInfo, Limits, Range } from '../../lib/leet';
  import { randomSeed } from './Generator.svelte';

  type Candidate = { name: string; code: string };

  let {
    session,
    id,
    language,
    references,
    why = '',
    onchange,
    onsignature,
    onclose,
  }: {
    /** La sesión en JSON, tal como está al abrir el diálogo. */
    session: string;
    id: string;
    language: string;
    /** El editor y las versiones guardadas. */
    references: Candidate[];
    /** Por qué se abre, si no lo pidió el usuario. */
    why?: string;
    /** Los casos juez o su límite de tiempo han cambiado. */
    onchange: () => void;
    onsignature: () => void;
    onclose: () => void;
  } = $props();

  const [MIN_TIME, MAX_TIME] = [500, 15_000];
  const [MIN_COUNT, MAX_COUNT] = [20, 500];
  const FIELDS = ['size', 'value', 'length'] as const;

  let limits = $state<Limits[] | null>(null);
  let info = $state<JudgeInfo | null>(null);
  let ready = $state(false);
  /** Posición en `references`, o una de las dos que no son del usuario. */
  let source = $state<number | 'saved' | 'pasted'>(0);
  let pasted = $state('');
  // Parte del lenguaje de la sesión; el código pegado puede estar en el otro.
  // svelte-ignore state_referenced_locally
  let pastedLanguage = $state(language);
  /** Igual que en Leet: Kotlin solo se ofrece si hay un JDK 17 o posterior para su compilador. */
  let kotlinReady = $state(false);
  void call<boolean | null>('kotlin_ready').then((ready) => (kotlinReady = ready ?? false));
  let time = $state(2_000);
  let count = $state(145);
  let seed = $state(String(randomSeed()));
  let building = $state(false);
  let stopping = $state(false);
  let status = $state<{ kind: string; text: string }>({ kind: 'muted', text: '' });
  let detail = $state('');

  const failure = (error: unknown) => (isProblem(error) ? t(error.key, error.arg) : String(error));

  async function refresh() {
    info = await call<JudgeInfo | null>('judge_info', { session });
  }

  void (async () => {
    try {
      const found = await call<Limits[]>('judge_limits', { session });
      await refresh();
      if (info) time = info.timeLimitMs;
      if (info?.reference) source = 'saved';
      limits = found;
    } catch (error) {
      // Sin firma no hay límites que proponer; la plantilla lo explica.
      if (!(isProblem(error) && error.key === 'judge.noSignature')) status = { kind: 'error-text', text: failure(error) };
    }
    ready = true;
  })();

  const summary = $derived.by(() => {
    if (!info) return t('judge.none');
    const parts = [t('judge.summary', String(info.cases), String(info.timeLimitMs))];
    if (info.timingOnly) parts.push(t('judge.timingOnly', String(info.timingOnly)));
    if (!info.reference) parts.push(t('judge.imported'));
    return parts.join(' · ');
  });

  /** Se confirma al tocarlo: deja de ser un valor supuesto. */
  function touched(limit: Limits, field: string) {
    limit.unconfirmed = limit.unconfirmed.filter((name) => name !== field);
  }

  const whole = (value: number) => Number.isSafeInteger(value);
  const validTime = $derived(whole(time) && time >= MIN_TIME && time <= MAX_TIME);

  function problemWith(): string | null {
    const ranges = limits!.flatMap((limit) => FIELDS.map((field) => limit[field]).filter((r): r is Range => !!r));
    if (!ranges.every((range) => whole(range.min) && whole(range.max))) return t('judge.error.int');
    if (!validTime) return t('judge.error.time');
    if (!whole(count) || count < MIN_COUNT || count > MAX_COUNT) return t('judge.error.count');
    if (!/^-?\d+$/.test(seed.trim()) || !whole(Number(seed))) return t('gen.error.seed');
    if (source === 'pasted' && !pasted.trim()) return t('judge.pasteFirst');
    return null;
  }

  function reference() {
    if (source === 'saved') return info!.reference!;
    if (source === 'pasted') return { language: pastedLanguage, code: pasted };
    return { language, code: references[source].code };
  }

  async function build() {
    if (building || !limits) return;
    detail = '';
    const problem = problemWith();
    if (problem) {
      status = { kind: 'error-text', text: problem };
      return;
    }
    building = true;
    stopping = false;
    status = { kind: 'muted', text: t('judge.checking') };
    const onEvent = new Channel<{ done: number; total: number }>();
    onEvent.onmessage = ({ done, total }) => {
      if (building && !stopping && done) status = { kind: 'muted', text: t('judge.progress', String(done), String(total)) };
    };
    try {
      const reply = await call<BuildReply>('build_judge', {
        session,
        limits,
        count,
        seed: Number(seed),
        timeLimitMs: time,
        reference: reference(),
        onEvent,
      });
      await finished(reply);
    } catch (error) {
      status = { kind: 'error-text', text: failure(error) };
    }
    building = false;
  }

  async function finished(reply: BuildReply) {
    if (reply.kind === 'stopped') {
      status = { kind: 'warning', text: t(info ? 'judge.stoppedKept' : 'status.stopped') };
      return;
    }
    if (reply.kind === 'failed') {
      status = { kind: 'error-text', text: reply.message };
      detail = reply.detail;
      return;
    }
    if (reply.lowCoverage) {
      const keep = await confirm({
        title: t('judge.title'),
        message: t('judge.lowCoverage', String(reply.timingOnly), String(reply.cases)),
        okText: t('judge.keep'),
      });
      await call('keep_judge', { id, keep });
      if (!keep) {
        status = { kind: 'warning', text: t(info ? 'judge.discardedKept' : 'judge.notKept') };
        return;
      }
    }
    const parts = [t('judge.created', String(reply.cases))];
    if (reply.timingOnly) parts.push(t('judge.timingOnly', String(reply.timingOnly)));
    if (reply.discarded) parts.push(t('judge.discarded', String(reply.discarded)));
    if (reply.cases < reply.requested) parts.push(t('judge.fewer', String(reply.requested)));
    if (reply.reduced) parts.push(t('judge.reduced'));
    status = { kind: 'ok', text: parts.join(' · ') };
    await refresh();
    source = 'saved';
    onchange();
  }

  async function saveTime() {
    try {
      await call('set_time_limit', { id, timeLimitMs: time });
      await refresh();
      status = { kind: 'ok', text: t('judge.timeSaved') };
      onchange();
    } catch (error) {
      status = { kind: 'error-text', text: failure(error) };
    }
  }

  function stop() {
    stopping = true;
    status = { kind: 'muted', text: t('status.stopping') };
    call('stop_run');
  }

  onDestroy(() => {
    if (building) call('stop_run');
  });
</script>

{#snippet range(limit: Limits, field: 'size' | 'value' | 'length')}
  {const value = $derived(limit[field])}
  {#if value}
    <span class="row small">
      <span class="what">{t(`judge.${field}`)}</span>
      <input
        type="number"
        aria-label="{limit.name}: {t(`judge.${field}`)}, {t('gen.min')}"
        bind:value={value.min}
        oninput={() => touched(limit, field)}
      />
      <span>{t('judge.to')}</span>
      <input
        type="number"
        aria-label="{limit.name}: {t(`judge.${field}`)}, {t('gen.max')}"
        bind:value={value.max}
        oninput={() => touched(limit, field)}
      />
      {#if limit.unconfirmed.includes(field)}<span class="warning">{t('judge.unconfirmed')}</span>{/if}
    </span>
  {/if}
{/snippet}

<Modal title={t('judge.title')} width={640} height={520} {onclose}>
  {#if why}<p class="why" role="note">{why}</p>{/if}
  {#if ready && !limits && !status.text}
    <p>{t('judge.noSignature')}</p>
    <p class="muted small">{t('judge.noSignatureHint')}</p>
  {:else if limits}
    <p class="small muted">{t('judge.intro')}</p>
    <p class="small" data-judge-summary>{summary}</p>
    {#if info?.outdated}<p class="small warning">{t('judge.outdated')}</p>{/if}
    <fieldset disabled={building}>
      <legend>{t('judge.limits')}</legend>
      {#each limits as limit (limit.name)}
        <div class="limit">
          <span class="mono small name">{limit.name}: {limit.kind}</span>
          <div class="ranges">
            {#each FIELDS as field (field)}{@render range(limit, field)}{/each}
            {#if limit.alphabet !== undefined}
              <label class="row small">
                <span class="what">{t('judge.alphabet')}</span>
                <input
                  type="text"
                  class="mono"
                  bind:value={limit.alphabet}
                  oninput={() => touched(limit, 'alphabet')}
                />
                {#if limit.unconfirmed.includes('alphabet')}<span class="warning">{t('judge.unconfirmed')}</span>{/if}
              </label>
            {/if}
            {#if limit.kind === 'int[]' || limit.kind === 'ListNode'}
              <span class="row small">
                <label><input type="checkbox" bind:checked={limit.sorted} /> {t('judge.sorted')}</label>
                <label><input type="checkbox" bind:checked={limit.unique} /> {t('judge.unique')}</label>
              </span>
            {/if}
          </div>
        </div>
      {/each}
    </fieldset>
    <fieldset disabled={building}>
      <legend>{t('judge.reference')}</legend>
      <span class="row">
        <select aria-label={t('judge.reference')} bind:value={source}>
          {#if info?.reference}<option value="saved">{t('judge.savedReference')}</option>{/if}
          {#each references as candidate, index (index)}
            <option value={index}>{candidate.name}</option>
          {/each}
          <option value="pasted">{t('judge.pasted')}</option>
        </select>
        {#if source === 'pasted'}
          <select aria-label={t('label.language')} bind:value={pastedLanguage}>
            <option value="JAVA">Java</option>
            {#if kotlinReady || pastedLanguage === 'KOTLIN'}
              <option value="KOTLIN">Kotlin</option>
            {/if}
          </select>
        {/if}
      </span>
      {#if source === 'pasted'}
        <textarea class="mono" aria-label={t('judge.pasted')} spellcheck="false" bind:value={pasted}></textarea>
      {/if}
      <p class="small muted">{t('judge.referenceHint')}</p>
    </fieldset>
    <label class="row small">
      {t('judge.time')}
      <input type="number" min={MIN_TIME} max={MAX_TIME} step="100" disabled={building} bind:value={time} /> ms
      {#if info && time !== info.timeLimitMs}
        <button class="btn small" disabled={building || !validTime} onclick={saveTime}>{t('judge.saveTime')}</button>
      {/if}
    </label>
    <details>
      <summary class="small">{t('judge.advanced')}</summary>
      <span class="row small">
        <label class="row">
          {t('gen.count')}
          <input type="number" min={MIN_COUNT} max={MAX_COUNT} disabled={building} bind:value={count} />
        </label>
        <label class="row">
          {t('gen.seed')}
          <input type="text" class="mono seed" disabled={building} bind:value={seed} />
        </label>
        <button class="btn small" disabled={building} onclick={() => (seed = String(randomSeed()))}>{t('gen.newSeed')}</button>
      </span>
    </details>
  {/if}
  {#if detail}<pre class="mono small">{detail}</pre>{/if}
  {#snippet footer()}
    <span class="spacer small {status.kind}" role="status">{status.text}</span>
    {#if ready && !limits}
      <button class="btn primary" data-autofocus onclick={onsignature}>{t('judge.goSignature')}</button>
    {:else if building}
      <button class="btn stop" disabled={stopping} onclick={stop}>{t('action.stop')}</button>
    {:else}
      <button class="btn" onclick={onclose}>{t('window.close')}</button>
      <button class="btn primary build" disabled={!limits} onclick={build}>
        {t(info ? 'judge.rebuild' : 'judge.build')}
      </button>
    {/if}
  {/snippet}
</Modal>

<style>
  fieldset {
    display: flex;
    flex: none;
    flex-direction: column;
    gap: 8px;
    margin: 0;
    padding: 8px 10px 10px;
    border: 1px solid var(--outline);
    border-radius: 4px;
  }

  legend {
    padding: 0 4px;
    font-size: 12px;
    font-weight: 700;
  }

  .why {
    padding: 8px 10px;
    border-radius: 4px;
    background: var(--surface-high);
  }

  .limit {
    display: grid;
    grid-template-columns: 130px 1fr;
    gap: 8px;
  }

  .name {
    padding-top: 6px;
    overflow-wrap: anywhere;
  }

  .ranges {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }

  .what {
    width: 70px;
  }

  input[type='number'],
  .seed {
    width: 118px;
    padding: 3px 6px;
  }

  textarea {
    height: 120px;
    resize: vertical;
  }

  details .row {
    padding-top: 6px;
  }

  summary {
    cursor: pointer;
  }

  pre {
    flex: none;
    max-height: 120px;
    margin: 0;
    padding: 8px;
    overflow: auto;
    background: var(--surface);
    white-space: pre-wrap;
    overflow-wrap: anywhere;
    user-select: text;
  }

  .ok {
    color: var(--success);
  }

  .warning {
    color: var(--warning);
  }
</style>
