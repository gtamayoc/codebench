<script lang="ts" module>
  export type RunState = 'idle' | 'working' | 'ok' | 'warning' | 'error';
</script>

<script lang="ts">
  import Icon from './Icon.svelte';

  let { state: status, text }: { state: RunState; text: string } = $props();

  let elapsed = $state(0);
  // El tiempo cuenta desde que empieza, aunque cambie el texto (compilando → ejecutando).
  const working = $derived(status === 'working');

  $effect(() => {
    if (!working) return;
    const start = performance.now();
    elapsed = 0;
    const timer = setInterval(() => (elapsed = performance.now() - start), 100);
    return () => clearInterval(timer);
  });
</script>

<span class="indicator {status}" role="status" title={text}>
  {#if status !== 'idle'}
    <Icon name={status} size={12} />
  {/if}
  <span class="text">{text}{working ? ` · ${(elapsed / 1000).toFixed(1)} s` : ''}</span>
</span>

<style>
  .indicator {
    display: flex;
    align-items: center;
    justify-content: flex-end;
    gap: 6px;
    min-width: 0;
    color: var(--text-muted);
    font-size: 12px;
  }

  .text {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .working {
    color: var(--text);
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
