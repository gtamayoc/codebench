<script lang="ts">
  import { t } from '../../lib/i18n';
  import type { Execution } from '../../lib/leet';

  let { execution }: { execution: Execution | null } = $props();

  const ms = (nanos: number) => (nanos < 0 ? '—' : `${(nanos / 1e6).toFixed(3)} ms`);
  const mb = (bytes: number) => (bytes < 0 ? '—' : `${(bytes / (1024 * 1024)).toFixed(1)} MB`);

  const tiles = $derived.by(() => {
    const e = execution;
    const m = e?.metrics;
    return [
      ['metric.compile', e ? ms(e.compileNanos) : '—'],
      ['metric.run', e ? ms(e.runNanos) : '—'],
      ['metric.jvm', e ? ms(e.jvmNanos) : '—'],
      ['metric.threadCpu', m ? ms(m.threadCpuNanos) : '—'],
      ['metric.processCpu', m ? ms(m.processCpuNanos) : '—'],
      ['metric.heapUsed', m ? mb(m.heapUsedBytes) : '—'],
      ['metric.heapMax', m ? mb(m.heapMaxBytes) : '—'],
      ['metric.jvmMemory', m ? mb(m.jvmUsedBytes) : '—'],
    ];
  });
</script>

<dl>
  {#each tiles as [label, value] (label)}
    <div>
      <dt class="small muted">{t(label)}</dt>
      <dd class="mono">{value}</dd>
    </div>
  {/each}
  <div>
    <dt class="small muted">{t('metric.status')}</dt>
    <dd class={['mono', execution && (execution.status === 'OK' ? 'ok' : 'bad')]}>
      {!execution ? '—' : execution.status === 'OK' ? t('status.ok') : execution.message}
    </dd>
  </div>
</dl>

<style>
  dl {
    display: grid;
    grid-template-columns: repeat(3, 1fr);
    gap: 1px;
    height: 100%;
    margin: 0;
    overflow: auto;
    background: var(--outline);
  }

  div {
    padding: 6px 10px;
    background: var(--surface);
  }

  dt {
    font-weight: 700;
  }

  dd {
    margin: 2px 0 0;
    overflow-wrap: anywhere;
    user-select: text;
  }

  .ok {
    color: var(--success);
  }

  .bad {
    color: var(--error);
  }
</style>
