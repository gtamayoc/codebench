<script lang="ts">
  import { onMount, type Snippet } from 'svelte';
  import { t } from '../lib/i18n';
  import Icon from './Icon.svelte';

  let {
    title,
    width = 400,
    height,
    onclose,
    children,
    footer,
  }: {
    title: string;
    width?: number;
    height?: number;
    onclose: () => void;
    children: Snippet;
    footer?: Snippet;
  } = $props();

  let dialog: HTMLDialogElement;

  onMount(() => {
    // `showModal` deja inerte el resto y mantiene el foco dentro.
    dialog.showModal?.();
    dialog.querySelector<HTMLElement>('[data-autofocus]')?.focus();
    return () => dialog.close?.();
  });
</script>

<dialog
  bind:this={dialog}
  aria-label={title}
  style:width="{width}px"
  style:height={height ? `${height}px` : undefined}
  oncancel={(event) => {
    event.preventDefault();
    onclose();
  }}
  onkeydown={(event) => event.stopPropagation()}
>
  <header data-tauri-drag-region>
    <h2 data-tauri-drag-region>{title}</h2>
    <button class="close" aria-label={t('window.close')} title={t('window.close')} onclick={onclose}>
      <Icon name="close" />
    </button>
  </header>
  <div class="body">{@render children()}</div>
  {#if footer}
    <footer>{@render footer()}</footer>
  {/if}
</dialog>

<style>
  dialog {
    max-width: calc(100vw - 24px);
    max-height: calc(100vh - 24px);
    padding: 0;
    border: 1px solid var(--outline);
    background: var(--background);
    color: var(--text);
  }

  dialog[open] {
    display: flex;
    flex-direction: column;
  }

  dialog::backdrop {
    background: rgb(0 0 0 / 45%);
  }

  header {
    display: flex;
    flex: none;
    align-items: center;
    justify-content: space-between;
    padding-left: 12px;
    border-bottom: 1px solid var(--outline);
    background: var(--surface);
  }

  h2 {
    flex: 1;
    font-size: 16px;
  }

  .close {
    display: grid;
    place-items: center;
    width: 46px;
    height: 32px;
    border: 0;
    background: transparent;
    cursor: pointer;
  }

  .close:hover {
    background: var(--error-fill);
    color: var(--error);
  }

  .body {
    display: flex;
    flex: 1;
    flex-direction: column;
    min-height: 0;
    overflow: auto;
    padding: 16px;
    gap: 10px;
  }

  footer {
    display: flex;
    flex: none;
    align-items: center;
    justify-content: flex-end;
    gap: 8px;
    padding: 0 16px 12px;
  }
</style>
