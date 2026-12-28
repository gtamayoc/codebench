<script lang="ts">
  import CodeEditor from '../../components/CodeEditor.svelte';
  import Modal from '../../components/Modal.svelte';
  import { t } from '../../lib/i18n';
  import { call } from '../../lib/ipc';
  import { fileName, formatDate, type Entry } from '../../lib/leet';
  import { toneOf } from './runner.svelte';

  let {
    id,
    sent,
    busy,
    onload,
  }: {
    id: string;
    /** Cambia con cada envío terminado, para volver a leer la lista. */
    sent: number;
    busy: boolean;
    onload: (entry: Entry) => void;
  } = $props();

  let entries = $state.raw<Entry[]>([]);
  let loaded = $state(false);
  let opened = $state.raw<Entry | null>(null);
  let viewer = $state<CodeEditor>();

  let latest = 0;
  $effect(() => {
    void sent;
    const mine = ++latest;
    call<Entry[] | null>('list_submissions', { id }).then((found) => {
      if (mine !== latest) return;
      entries = found ?? [];
      loaded = true;
    });
  });

  $effect(() => {
    if (viewer && opened) viewer.setText(opened.code);
  });

  const language = (entry: Entry) => (entry.language === 'KOTLIN' ? 'Kotlin' : 'Java');
  const counts = (entry: Entry) => t('submit.passed', String(entry.passed), String(entry.total));
  const ms = (entry: Entry) => `${(entry.slowestNanos / 1e6).toFixed(entry.slowestNanos < 1e7 ? 2 : 0)} ms`;
</script>

<div class="list">
  {#each entries as entry (entry.at)}
    <button onclick={() => (opened = entry)}>
      <strong class={toneOf(entry.verdict)}>{t(`verdict.${entry.verdict}`)}</strong>
      {#if entry.verdict !== 'COMPILE_ERROR'}<span class="small">{counts(entry)}</span>{/if}
      <span class="small muted">{formatDate(entry.at)} · {language(entry)}</span>
    </button>
  {:else}
    {#if loaded}<p class="small muted">{t('submissions.empty')}</p>{/if}
  {/each}
</div>

{#if opened}
  {const entry = $derived(opened)}
  <Modal title={t('submissions.one', formatDate(entry.at))} width={760} height={500} onclose={() => (opened = null)}>
    <p class="row">
      <strong class={toneOf(entry.verdict)}>{t(`verdict.${entry.verdict}`)}</strong>
      {#if entry.verdict !== 'COMPILE_ERROR'}
        <span class="small muted">{counts(entry)} · {t('submissions.slowest', ms(entry))}</span>
      {/if}
    </p>
    <div class="code">
      <CodeEditor
        bind:this={viewer}
        readonly
        language={entry.language === 'KOTLIN' ? 'kotlin' : 'java'}
        label={fileName(entry.language)}
      />
    </div>
    {#snippet footer()}
      <button class="btn" onclick={() => (opened = null)}>{t('window.close')}</button>
      <button
        class="btn primary"
        disabled={busy}
        data-autofocus
        onclick={() => {
          const wanted = entry;
          opened = null;
          onload(wanted);
        }}>{t('submissions.load')}</button
      >
    {/snippet}
  </Modal>
{/if}

<style>
  .list {
    display: flex;
    flex: 1;
    flex-direction: column;
    min-height: 0;
    overflow: auto;
  }

  .list button {
    display: flex;
    flex: none;
    flex-direction: column;
    gap: 2px;
    padding: 7px 8px;
    border: 0;
    border-bottom: 1px solid var(--outline);
    background: transparent;
    text-align: left;
    cursor: pointer;
  }

  .list button:hover {
    background: var(--surface-hover);
  }

  .code {
    flex: 1;
    min-height: 0;
    border: 1px solid var(--outline);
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
</style>
