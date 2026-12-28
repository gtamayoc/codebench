<script lang="ts">
  import { search, topics, type Topic } from '../lib/help';
  import { t } from '../lib/i18n';
  import { call } from '../lib/ipc';
  import { toast } from '../lib/toast.svelte';
  import Modal from './Modal.svelte';

  let { onclose }: { onclose: () => void } = $props();

  let query = $state('');
  let chosen = $state(0);
  let opened = $state<Topic | null>(null);
  let article = $state<HTMLDivElement>();

  const trimmed = $derived(query.trim());
  const entries = $derived(
    trimmed
      ? search(topics, trimmed)
      : topics.map((topic) => ({ topic, snippet: '', score: 0 })),
  );
  const status = $derived(
    !trimmed ? '' : entries.length ? t('help.matches', String(entries.length)) : t('help.noResults', trimmed),
  );
  const page = $derived(opened ?? entries[chosen]?.topic);
  // Solo el cuerpo: la cabecera de la página no tiene sitio dentro del diálogo.
  const body = $derived(page ? (/<body[^>]*>([\s\S]*)<\/body>/i.exec(page.html)?.[1] ?? page.html) : '');

  $effect(() => {
    void body;
    if (article) article.scrollTop = 0;
  });

  function select(index: number) {
    chosen = index;
    opened = null;
  }

  function onkeydown(event: KeyboardEvent) {
    const step = event.key === 'ArrowDown' ? 1 : event.key === 'ArrowUp' ? -1 : 0;
    if (!step) return;
    event.preventDefault();
    select(Math.max(0, Math.min(entries.length - 1, chosen + step)));
  }

  function onlink(event: MouseEvent) {
    const link = (event.target as Element).closest('a');
    if (!link) return;
    event.preventDefault();
    const href = link.getAttribute('href') ?? '';
    const topic = topics.find((candidate) => candidate.file === href);
    if (topic) opened = topic;
    else if (href.startsWith('http')) call('open_url', { url: href }).catch(() => toast('warning', t('onlicode.linkFailed')));
  }
</script>

<Modal title={t('help.title')} width={1000} height={640} {onclose}>
  <div class="help">
    <nav>
      <label class="field">
        {t('help.search')}
        <input type="text" data-autofocus bind:value={query} oninput={() => select(0)} {onkeydown} />
      </label>
      <div class="list" role="listbox" tabindex="-1" aria-label={t('help.topics')} {onkeydown}>
        {#each entries as entry, index (entry.topic.file)}
          <button
            role="option"
            aria-selected={entry.topic === page}
            onclick={() => select(index)}
          >
            <span>{entry.topic.title}</span>
            {#if entry.snippet}<span class="small muted">{entry.snippet}</span>{/if}
          </button>
        {/each}
      </div>
      <p class="small muted" role="status">{status}</p>
    </nav>
    <!-- Las páginas son las de la propia app. -->
    <!-- svelte-ignore a11y_no_static_element_interactions, a11y_click_events_have_key_events -->
    <div class="page" bind:this={article} onclick={onlink} onauxclick={(event) => event.preventDefault()}>
      {#if body}{@html body}{:else}<p>{status}</p>{/if}
    </div>
  </div>
</Modal>

<style>
  .help {
    display: flex;
    flex: 1;
    gap: 16px;
    min-height: 0;
  }

  nav {
    display: flex;
    flex: none;
    flex-direction: column;
    gap: 10px;
    width: min(300px, 40%);
    min-height: 0;
  }

  .list {
    display: flex;
    flex: 1;
    flex-direction: column;
    overflow: auto;
    background: var(--surface);
  }

  .list button {
    display: flex;
    flex: none;
    flex-direction: column;
    gap: 3px;
    padding: 6px 8px;
    border: 0;
    background: transparent;
    text-align: left;
    cursor: pointer;
  }

  .list button[aria-selected='true'] {
    background: var(--selection);
  }

  .page {
    flex: 1;
    min-width: 0;
    overflow: auto;
    padding: 0 12px;
    background: var(--surface);
    line-height: 1.5;
    user-select: text;
  }

  .page :global(h1) {
    margin: 12px 0;
    font-size: 24px;
  }

  .page :global(h2) {
    margin: 16px 0 8px;
    color: var(--accent-text);
    font-size: 17px;
  }

  .page :global(p),
  .page :global(ul),
  .page :global(ol) {
    margin: 8px 0;
  }

  .page :global(a) {
    color: var(--accent-text);
    cursor: pointer;
  }

  .page :global(th) {
    color: var(--text-muted);
    text-align: left;
  }

  .page :global(th),
  .page :global(td) {
    padding: 3px 10px 3px 0;
    vertical-align: top;
  }

  .page :global(code),
  .page :global(pre) {
    font-family: var(--mono-font);
    font-size: 12px;
  }

  .page :global(pre) {
    overflow-x: auto;
    padding: 8px 12px;
    background: var(--background);
  }
</style>
