<script lang="ts">
  import Modal from '../../components/Modal.svelte';
  import { t } from '../../lib/i18n';
  import { formatDate, type Version } from '../../lib/leet';

  let {
    versions,
    busy,
    onsave,
    onload,
    oncompare,
    onclose,
  }: {
    versions: Version[];
    busy: boolean;
    onsave: () => void;
    onload: (version: Version) => void;
    oncompare: () => void;
    onclose: () => void;
  } = $props();

  // Al abrir y al guardar, la elegida es la más reciente.
  let chosen = $derived(versions.length - 1);

  function load(version: Version) {
    onclose();
    onload(version);
  }
</script>

<Modal title={t('panel.versions')} width={420} height={400} {onclose}>
  <div class="versions" role="listbox" aria-label={t('panel.versions')}>
    {#each versions as version, index (index)}
      <button
        role="option"
        aria-selected={index === chosen}
        onclick={() => (chosen = index)}
        ondblclick={() => load(version)}
      >
        <strong>{version.name}</strong>
        <span class="small muted">{formatDate(version.savedAt)}</span>
      </button>
    {:else}
      <p class="small muted empty">{t('versions.empty')}</p>
    {/each}
  </div>
  {#snippet footer()}
    <button class="btn" title={t('tooltip.compare')} disabled={busy} onclick={oncompare}>{t('action.compare')}</button>
    <span class="spacer"></span>
    <button
      class="btn"
      title={t('tooltip.loadVersion')}
      disabled={busy || !versions[chosen]}
      onclick={() => load(versions[chosen])}>{t('action.loadVersion')}</button
    >
    <button class="btn primary" data-autofocus onclick={onsave}>{t('action.saveVersion')}</button>
  {/snippet}
</Modal>

<style>
  .versions {
    display: flex;
    flex: 1;
    flex-direction: column;
    overflow: auto;
  }

  button[role='option'] {
    display: flex;
    flex: none;
    flex-direction: column;
    padding: 6px 8px;
    border: 0;
    border-radius: 3px;
    background: transparent;
    text-align: left;
    cursor: pointer;
  }

  button[aria-selected='true'] {
    background: var(--selection);
  }

  .empty {
    white-space: pre-line;
  }
</style>
