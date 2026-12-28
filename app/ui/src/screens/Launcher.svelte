<script lang="ts">
  import { onMount } from 'svelte';
  import Icon from '../components/Icon.svelte';
  import TitleBar from '../components/TitleBar.svelte';
  import { app, go } from '../lib/app.svelte';
  import { t } from '../lib/i18n';
  import { call } from '../lib/ipc';
  import { close } from '../lib/window';

  const MODES = [
    { id: 'leet', glyph: '<>', title: 'launcher.leet', description: 'launcher.leetDesc' },
    { id: 'onlicode', glyph: '{}', title: 'launcher.onlicode', description: 'launcher.onlicodeDesc' },
  ] as const;

  const last = app.lastMode === 'onlicode' ? 'onlicode' : 'leet';
  let opening = $state<string | null>(null);
  const cards: HTMLButtonElement[] = [];

  onMount(() => cards[last === 'onlicode' ? 1 : 0].focus());

  async function choose(mode: 'leet' | 'onlicode') {
    if (opening) return;
    opening = mode;
    app.lastMode = mode;
    await call('set_last_mode', { mode });
    await go(mode);
  }

  function onkeydown(event: KeyboardEvent) {
    if (event.key === 'ArrowRight') cards[1].focus();
    else if (event.key === 'ArrowLeft') cards[0].focus();
    else if (event.key === 'Escape') close();
  }
</script>

<svelte:window {onkeydown} />

<main>
  <TitleBar title={t('launcher.title')} maximizable={false} />
  <p class="subtitle">{t('launcher.subtitle')}</p>
  <div class="cards">
    {#each MODES as mode, index (mode.id)}
      <button
        bind:this={cards[index]}
        class={{ opening: opening === mode.id }}
        disabled={opening !== null}
        onclick={() => choose(mode.id)}
      >
        <span class="glyph mono" aria-hidden="true">{mode.glyph}</span>
        <span class="title">{t(mode.title)}</span>
        <span class="description">{t(mode.description)}</span>
        <span class="footer">
          {#if opening === mode.id}
            <Icon name="working" size={12} /> {t('launcher.opening')}
          {:else if mode.id === last}
            {t('launcher.lastMode')}
          {/if}
        </span>
      </button>
    {/each}
  </div>
</main>

<style>
  main {
    display: flex;
    flex-direction: column;
    height: 100%;
    border: 1px solid var(--outline);
  }

  .subtitle {
    padding: 24px 0 16px;
    color: var(--text-muted);
    text-align: center;
  }

  .cards {
    display: flex;
    justify-content: center;
    gap: 24px;
  }

  button {
    display: flex;
    flex-direction: column;
    align-items: center;
    width: 248px;
    height: 212px;
    padding: 20px 20px 14px;
    border: 1px solid var(--outline);
    border-radius: 5px;
    background: var(--surface);
    cursor: pointer;
    transition:
      background 0.12s,
      border-color 0.12s;
  }

  button:hover:enabled {
    border-color: var(--accent);
    background: var(--surface-high);
  }

  button:active:enabled {
    background: var(--background);
  }

  button:disabled {
    background: var(--disabled-fill);
    cursor: default;
  }

  button.opening {
    border-color: var(--accent);
    background: var(--surface-high);
  }

  .glyph {
    height: 64px;
    color: var(--accent);
    font-size: 32px;
    line-height: 56px;
  }

  .title {
    margin-bottom: 8px;
    font-size: 14px;
    font-weight: 700;
  }

  .description {
    flex: 1;
    color: var(--text-muted);
    font-size: 12px;
    line-height: 1.4;
  }

  .footer {
    display: flex;
    align-items: center;
    gap: 6px;
    min-height: 16px;
    color: var(--accent-text);
    font-weight: 700;
  }
</style>
