<script lang="ts">
  import type { Snippet } from 'svelte';
  import WindowControls from './WindowControls.svelte';

  let {
    title,
    detail = '',
    maximizable = true,
    children,
  }: { title: string; detail?: string; maximizable?: boolean; children?: Snippet } = $props();
</script>

<header data-tauri-drag-region>
  <span class="mark mono" data-tauri-drag-region aria-hidden="true">{'{}'}</span>
  <h1 data-tauri-drag-region>{title}</h1>
  {#if detail}
    <span class="slash" data-tauri-drag-region aria-hidden="true">/</span>
    <span class="detail" data-tauri-drag-region>{detail}</span>
  {/if}
  <div class="extra">{@render children?.()}</div>
  <div class="grip" data-tauri-drag-region></div>
  <WindowControls {maximizable} />
</header>

<style>
  header {
    display: flex;
    flex: none;
    align-items: center;
    gap: 6px;
    min-height: 37px;
    padding: 3px 0 3px 10px;
    border-bottom: 1px solid var(--outline);
    background: var(--background);
  }

  h1 {
    font-size: 14px;
    font-weight: 700;
    white-space: nowrap;
  }

  .mark {
    width: 22px;
    color: var(--text-muted);
    text-align: center;
  }

  .slash {
    color: var(--disabled-text);
    font-size: 12px;
  }

  .detail {
    overflow: hidden;
    color: var(--text-muted);
    font-size: 12px;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .extra {
    display: flex;
    align-items: center;
    gap: 6px;
    margin-left: 8px;
  }

  .grip {
    flex: 1;
    align-self: stretch;
  }
</style>
