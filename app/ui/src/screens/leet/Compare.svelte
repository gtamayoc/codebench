<script lang="ts">
  import { Channel } from '@tauri-apps/api/core';
  import { onDestroy } from 'svelte';
  import Modal from '../../components/Modal.svelte';
  import { t } from '../../lib/i18n';
  import { call, isProblem } from '../../lib/ipc';

  interface Summary {
    median: number | null;
    min: number | null;
    max: number | null;
    stddev: number | null;
  }

  interface Row {
    name: string;
    compiled: boolean;
    message: string;
    runtimeMs: Summary;
    memoryMb: Summary;
    passed: number;
    total: number;
  }

  let {
    candidates,
    session,
    onclose,
  }: { candidates: { name: string; code: string }[]; session: string; onclose: () => void } = $props();

  const REPETITIONS = 5;
  // Las versiones no cambian mientras el diálogo está abierto.
  // svelte-ignore state_referenced_locally
  let chosen = $state(candidates.map(() => true));
  let rows = $state<Row[]>([]);
  let verdicts = $state<string[]>([]);
  let running = $state(false);
  let stopping = $state(false);
  let status = $state<{ kind: string; text: string } | null>(null);

  const count = $derived(chosen.filter(Boolean).length);
  const hint = $derived(
    count >= 2 ? { kind: 'muted', text: t('compare.hint') } : { kind: 'warning', text: t('compare.selectTwo') },
  );
  const shown = $derived(status ?? hint);

  const ms = (value: number | null) => (value === null ? '—' : value.toFixed(3));
  const mb = (value: number | null) => (value === null ? '—' : value.toFixed(2));

  function stop() {
    stopping = true;
    call('stop_run');
  }

  async function compare() {
    if (running) return stop();
    const picked = candidates.filter((_, index) => chosen[index]);
    if (picked.length < 2) return;
    rows = [];
    running = true;
    stopping = false;
    status = { kind: 'muted', text: '' };
    const onEvent = new Channel<{ name: string; index: number; total: number }>();
    onEvent.onmessage = (p) => {
      if (running) status = { kind: 'muted', text: t('compare.progress', p.name, String(p.index), String(p.total)) };
    };
    try {
      const result = await call<{ rows: Row[]; verdicts: string[]; stopped: boolean }>('compare_versions', {
        session,
        candidates: picked,
        onEvent,
      });
      if (result.stopped) {
        status = { kind: 'warning', text: t('status.stopped') };
      } else {
        rows = result.rows;
        verdicts = result.verdicts;
        status = { kind: 'ok', text: t('compare.done', String(REPETITIONS)) };
      }
    } catch (error) {
      status = { kind: 'error-text', text: isProblem(error) ? t(error.key, error.arg) : String(error) };
    }
    running = false;
  }

  onDestroy(() => {
    if (running) call('stop_run');
  });
</script>

<Modal title={t('compare.title')} width={880} height={470} {onclose}>
  <div class="layout">
    <fieldset disabled={running}>
      {#each candidates as candidate, index (index)}
        <label class="small">
          <input type="checkbox" bind:checked={chosen[index]} onchange={() => (status = null)} />
          {candidate.name}
        </label>
      {/each}
      <p class="small muted">{t('compare.reps', String(REPETITIONS))}</p>
    </fieldset>
    <div class="results">
      <p class="small {shown.kind}" role="status">{shown.text}</p>
      <div class="scroll">
        <table>
          <thead>
            <tr>
              {#each ['version', 'median', 'min', 'max', 'stddev', 'memory', 'tests', 'verdict'] as column (column)}
                <th>{t(`col.${column}`)}</th>
              {/each}
            </tr>
          </thead>
          <tbody>
            {#each rows as row, index (index)}
              <tr title={row.message}>
                <td>{row.name}</td>
                {#if row.compiled}
                  <td>{ms(row.runtimeMs.median)}</td>
                  <td>{ms(row.runtimeMs.min)}</td>
                  <td>{ms(row.runtimeMs.max)}</td>
                  <td>{ms(row.runtimeMs.stddev)}</td>
                  <td>{mb(row.memoryMb.median)}</td>
                  <td>{row.passed}/{row.total}</td>
                  <td class={verdicts[index] ? 'ok' : 'muted'}>{verdicts[index]}</td>
                {:else}
                  {#each { length: 6 } as _, blank (blank)}<td>—</td>{/each}
                  <td class="error-text">{verdicts[index]}</td>
                {/if}
              </tr>
            {/each}
          </tbody>
        </table>
      </div>
    </div>
  </div>
  {#snippet footer()}
    <button
      class={['btn', 'compare', running ? 'stop' : 'primary']}
      disabled={running ? stopping : count < 2}
      onclick={compare}
    >
      {t(stopping && running ? 'status.stopping' : running ? 'action.stop' : 'action.compare')}
    </button>
  {/snippet}
</Modal>

<style>
  .layout {
    display: flex;
    flex: 1;
    gap: 12px;
    min-height: 0;
  }

  fieldset {
    display: flex;
    flex: none;
    flex-direction: column;
    gap: 6px;
    width: 190px;
    margin: 0;
    padding: 0;
    border: 0;
    overflow: auto;
  }

  .results {
    display: flex;
    flex: 1;
    flex-direction: column;
    gap: 8px;
    min-width: 0;
  }

  .scroll {
    flex: 1;
    overflow: auto;
    background: var(--surface);
  }

  table {
    width: 100%;
    border-collapse: collapse;
    font-size: 12px;
  }

  th,
  td {
    padding: 4px 6px;
    text-align: left;
    white-space: nowrap;
  }

  th {
    background: var(--surface-high);
    color: var(--text-muted);
  }

  .ok {
    color: var(--success);
  }

  .warning {
    color: var(--warning);
  }

  .compare {
    min-width: 110px;
  }
</style>
