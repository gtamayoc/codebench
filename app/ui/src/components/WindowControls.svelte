<script lang="ts">
  import { t } from '../lib/i18n';
  import { close, minimize, toggleMaximize } from '../lib/window';
  import Icon from './Icon.svelte';

  let { maximizable = true }: { maximizable?: boolean } = $props();
</script>

<div class="controls">
  <button tabindex="-1" title={t('window.minimize')} aria-label={t('window.minimize')} onclick={minimize}>
    <Icon name="minimize" />
  </button>
  {#if maximizable}
    <button tabindex="-1" title={t('window.maximize')} aria-label={t('window.maximize')} onclick={toggleMaximize}>
      <Icon name="maximize" />
    </button>
  {/if}
  <button class="close" tabindex="-1" title={t('window.close')} aria-label={t('window.close')} onclick={close}>
    <Icon name="close" />
  </button>
</div>

<style>
  .controls {
    display: flex;
    align-self: stretch;
  }

  button {
    display: grid;
    place-items: center;
    width: 46px;
    min-height: 30px;
    border: 0;
    background: transparent;
    cursor: pointer;
  }

  button:hover {
    background: var(--surface-hover);
  }

  button:active {
    background: var(--surface-pressed);
  }

  .close:hover {
    background: var(--error-fill);
    color: var(--error);
  }
</style>
