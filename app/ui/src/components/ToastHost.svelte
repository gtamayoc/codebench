<script lang="ts">
  import { toasts } from '../lib/toast.svelte';
  import Icon from './Icon.svelte';

  let timer: ReturnType<typeof setTimeout> | undefined;
  let hovered = false;
  const current = $derived(toasts.current);

  function schedule(milliseconds: number) {
    clearTimeout(timer);
    timer = setTimeout(() => {
      // Con el cursor encima no desaparece.
      if (hovered) schedule(800);
      else toasts.current = null;
    }, milliseconds);
  }

  $effect(() => {
    const current = toasts.current;
    if (!current) return;
    hovered = false;
    schedule(current.action ? 7000 : 3500);
    return () => clearTimeout(timer);
  });
</script>

<div class="host" aria-live="polite">
  {#if current}
    <div
      class="toast {current.icon}"
      role="status"
      onmouseenter={() => (hovered = true)}
      onmouseleave={() => (hovered = false)}
    >
      <Icon name={current.icon} size={16} />
      <span>{current.text}</span>
      {#if current.action}
        <button
          class="btn small"
          onclick={() => {
            toasts.current = null;
            current.action?.();
          }}>{current.actionText}</button
        >
      {/if}
    </div>
  {/if}
</div>

<style>
  .host {
    position: fixed;
    right: 16px;
    bottom: 40px;
    z-index: 30;
    max-width: min(440px, calc(100vw - 32px));
  }

  .toast {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 8px 12px;
    border: 1px solid var(--surface-pressed);
    border-radius: 3px;
    background: var(--surface-high);
    font-size: 12px;
    animation: appear 0.12s ease-out;
  }

  .ok :global(svg) {
    color: var(--success);
  }

  .warning :global(svg) {
    color: var(--warning);
  }

  .error :global(svg) {
    color: var(--error);
  }

  @keyframes appear {
    from {
      opacity: 0;
    }
  }
</style>
