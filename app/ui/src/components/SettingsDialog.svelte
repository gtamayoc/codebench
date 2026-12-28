<script lang="ts">
  import { app } from '../lib/app.svelte';
  import { t } from '../lib/i18n';
  import { call, type Settings } from '../lib/ipc';
  import { overlays } from '../lib/overlays.svelte';
  import { toast } from '../lib/toast.svelte';
  import Modal from './Modal.svelte';

  let { onclose }: { onclose: () => void } = $props();

  // Copia de trabajo: se guarda al cerrar.
  const draft = $state<Settings>($state.snapshot(app.settings));
  let folder = $state('');
  let privacy = $state(false);

  const SHORTCUTS = [
    ['Ctrl+Enter', 'shortcut.run'],
    ['Ctrl+Shift+Enter', 'shortcut.submit'],
    ['Ctrl+F2', 'shortcut.stop'],
    ['Ctrl+S', 'shortcut.save'],
    ['Ctrl+F', 'shortcut.find'],
    ['Ctrl+L', 'shortcut.clear'],
    ['Ctrl+Shift+C', 'shortcut.compare'],
    ['Ctrl+V · Ctrl+Z · Ctrl+Y', 'shortcut.editor'],
    ['Tab · Enter', 'shortcut.indent'],
    ['Tab · Shift+Tab', 'shortcut.focus'],
    ['Enter · Espacio', 'shortcut.press'],
    ['F1', 'shortcut.help'],
    ['Ctrl+B', 'shortcut.explorer'],
    ['Ctrl+J', 'shortcut.console'],
    ['Ctrl+Shift+N', 'shortcut.notes'],
  ];

  async function addFolder() {
    const path = await call<string | null>('pick_folder', { title: t('chooser.jdkTitle') });
    if (path && !draft.extraJdkFolders.includes(path)) draft.extraJdkFolders.push(path);
  }

  function removeFolder() {
    draft.extraJdkFolders = draft.extraJdkFolders.filter((other) => other !== folder);
    folder = '';
  }

  async function close() {
    const clamp = (value: number, min: number, max: number, fallback: number) =>
      Number.isFinite(value) ? Math.min(max, Math.max(min, Math.round(value))) : fallback;
    draft.editorFontSize = clamp(draft.editorFontSize, 8, 32, app.settings.editorFontSize);
    draft.tabSize = clamp(draft.tabSize, 2, 8, app.settings.tabSize);
    const next = $state.snapshot(draft);
    if (JSON.stringify(next) !== JSON.stringify(app.settings)) {
      try {
        await call('save_settings', { settings: next });
        if (next.language !== app.settings.language) toast('ok', t('status.languageSaved'));
        app.settings = next;
      } catch {
        toast('error', t('status.saveFailed'));
      }
    }
    onclose();
  }
</script>

<Modal title={t('settings.header')} width={580} height={600} onclose={close}>
  <h3>{t('settings.general')}</h3>
  <label class="setting">
    {t('settings.language')}
    <select bind:value={draft.language}>
      <option value="es">Español</option>
      <option value="en">English</option>
    </select>
  </label>
  <p class="small muted">{t('settings.languageNote')}</p>

  <h3>{t('settings.editor')}</h3>
  <label class="setting">{t('settings.fontSize')} <input type="number" min="8" max="32" bind:value={draft.editorFontSize} /></label>
  <label class="setting">{t('settings.tabSize')} <input type="number" min="2" max="8" bind:value={draft.tabSize} /></label>
  <label class="setting">
    {t('settings.wordWrap')}
    <select bind:value={draft.wordWrap}>
      <option value={false}>{t('settings.wordWrapOff')}</option>
      <option value={true}>{t('settings.wordWrapOn')}</option>
    </select>
  </label>

  <h3>{t('settings.jdk')}</h3>
  <select size="3" aria-label={t('settings.jdkFolders')} bind:value={folder}>
    {#each draft.extraJdkFolders as path (path)}
      <option value={path}>{path}</option>
    {:else}
      <option disabled>{t('settings.noJdk')}</option>
    {/each}
  </select>
  <div class="row">
    <button class="btn small" onclick={addFolder}>{t('settings.addJdk')}</button>
    <button class="btn small" disabled={!folder} onclick={removeFolder}>{t('settings.removeJdk')}</button>
  </div>
  <p class="small muted">{t('settings.jdkNote')}</p>

  <h3>{t('settings.shortcuts')}</h3>
  <dl>
    {#each SHORTCUTS as [keys, description] (keys + description)}
      <dt class="mono small">{keys}</dt>
      <dd class="small">{t(description)}</dd>
    {/each}
  </dl>

  {#snippet footer()}
    <button class="btn" title={t('tooltip.help')} onclick={() => (overlays.help = true)}>{t('action.help')}</button>
    <button class="btn" onclick={() => (privacy = true)}>{t('settings.viewPrivacy')}</button>
    <span class="spacer"></span>
    <button class="btn primary" onclick={close}>{t('privacy.close')}</button>
  {/snippet}
</Modal>

{#if privacy}
  <Modal title={t('privacy.title')} width={510} height={560} onclose={() => (privacy = false)}>
    <!-- El texto viene de las traducciones de la propia app. -->
    <div class="privacy">{@html t('app.privacyBody').replace(/<\/?html>|<\/?div[^>]*>/g, '')}</div>
    {#snippet footer()}
      <button class="btn primary" data-autofocus onclick={() => (privacy = false)}>{t('privacy.close')}</button>
    {/snippet}
  </Modal>
{/if}

<style>
  h3 {
    margin-top: 8px;
    font-size: 13px;
    color: var(--accent-text);
  }

  .setting {
    display: grid;
    grid-template-columns: 180px max-content;
    align-items: center;
    gap: 12px;
  }

  input[type='number'] {
    width: 80px;
  }

  select[size] {
    flex: none;
  }

  dl {
    display: grid;
    grid-template-columns: max-content 1fr;
    gap: 4px 16px;
    margin: 0;
  }

  dd {
    margin: 0;
  }

  .privacy {
    line-height: 1.45;
    user-select: text;
  }
</style>
