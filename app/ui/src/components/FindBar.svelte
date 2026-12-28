<script lang="ts">
  import {
    SearchQuery,
    closeSearchPanel,
    findNext,
    findPrevious,
    getSearchQuery,
    replaceAll,
    replaceNext,
    setSearchQuery,
  } from '@codemirror/search';
  import type { EditorView } from '@codemirror/view';
  import { onMount } from 'svelte';
  import { t } from '../lib/i18n';

  let { view, replace = false }: { view: EditorView; replace?: boolean } = $props();

  // La barra vive lo que dura el panel: la consulta inicial solo se lee al abrirla.
  // svelte-ignore state_referenced_locally
  const initial = getSearchQuery(view.state);
  let query = $state(initial.search);
  let replacement = $state(initial.replace);
  let count = $state(0);
  let current = $state(0);
  let field: HTMLInputElement;

  /** Tope del contador: en un archivo enorme no merece la pena contar más. */
  const LIMIT = 10_000;

  export function refresh() {
    count = 0;
    current = 0;
    const active = getSearchQuery(view.state);
    if (!active.search || !active.valid) return;
    const selection = view.state.selection.main;
    const cursor = active.getCursor(view.state);
    for (let next = cursor.next(); !next.done && count < LIMIT; next = cursor.next()) {
      count++;
      if (next.value.from === selection.from && next.value.to === selection.to) current = count;
    }
  }

  export function focus() {
    field.focus();
    field.select();
  }

  function update() {
    view.dispatch({
      effects: setSearchQuery.of(new SearchQuery({ search: query, replace: replacement, literal: true })),
    });
    refresh();
  }

  function onkeydown(event: KeyboardEvent) {
    if (event.key === 'Escape') {
      closeSearchPanel(view);
      view.focus();
    } else if (event.key === 'Enter' && !event.ctrlKey) {
      (event.shiftKey ? findPrevious : findNext)(view);
      field.focus();
    } else if (event.key.toLowerCase() === 'f' && event.ctrlKey) {
      closeSearchPanel(view);
      view.focus();
    } else return;
    event.preventDefault();
    event.stopPropagation();
  }

  onMount(() => {
    // Con esto `openSearchPanel` devuelve el foco a la barra si ya está abierta.
    field.setAttribute('main-field', 'true');
    // Se monta durante una actualización del editor: aquí solo se puede leer.
    refresh();
  });
</script>

<div class="find" role="search">
  <div class="row">
    <input
      type="text"
      {onkeydown}
      bind:this={field}
      bind:value={query}
      oninput={update}
      aria-label={t('onlicode.findLabel')}
      placeholder={t('onlicode.findLabel')}
      spellcheck="false"
    />
    <span class="count small muted">
      {#if query}{count ? t('onlicode.findCount', current, count) : t('onlicode.findNone')}{/if}
    </span>
    <button class="btn small" title={t('find.previous')} onclick={() => findPrevious(view)}>
      {t('onlicode.findPrevious')}
    </button>
    <button class="btn small" title={t('find.next')} onclick={() => findNext(view)}>
      {t('onlicode.findNext')}
    </button>
    <button
      class="btn small"
      title={t('find.close')}
      onclick={() => {
        closeSearchPanel(view);
        view.focus();
      }}>{t('onlicode.findClose')}</button
    >
  </div>
  {#if replace}
    <div class="row">
      <input
        type="text"
        {onkeydown}
        bind:value={replacement}
        oninput={update}
        aria-label={t('onlicode.replaceLabel')}
        placeholder={t('onlicode.replaceLabel')}
        spellcheck="false"
      />
      <span class="count"></span>
      <button class="btn small" disabled={!count} onclick={() => replaceNext(view)}>{t('onlicode.replaceOne')}</button>
      <button class="btn small" disabled={!count} onclick={() => replaceAll(view)}>{t('onlicode.replaceAll')}</button>
    </div>
  {/if}
</div>

<style>
  .find {
    display: flex;
    flex-direction: column;
    gap: 4px;
    padding: 4px 8px;
    font-family: var(--ui-font);
    font-size: 12px;
  }

  input {
    width: 220px;
    padding: 2px 6px;
  }

  .count {
    min-width: 80px;
  }
</style>
