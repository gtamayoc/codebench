<script lang="ts">
  import { MAX_LINES, withSources, type ConsoleBuffer } from '../lib/console.svelte';
  import { t } from '../lib/i18n';
  import { showMenu } from '../lib/menu.svelte';

  let {
    buffer,
    emptyText,
    onsource,
  }: {
    buffer: ConsoleBuffer;
    emptyText: string;
    onsource?: (file: string, line: number) => void;
  } = $props();

  let view: HTMLDivElement;
  let follow = true;

  // Sigue la salida solo si el usuario está al final y no tiene nada seleccionado.
  $effect.pre(() => {
    void buffer.lines;
    if (!view) return;
    const atEnd = view.scrollTop + view.clientHeight >= view.scrollHeight - 24;
    follow = atEnd && (window.getSelection()?.isCollapsed ?? true);
  });
  $effect(() => {
    void buffer.lines;
    if (follow) view.scrollTop = view.scrollHeight;
  });

  function oncontextmenu(event: MouseEvent) {
    event.preventDefault();
    const selected = window.getSelection()?.toString() ?? '';
    showMenu(event.clientX, event.clientY, [
      { label: t('action.copy'), disabled: !selected, action: () => navigator.clipboard.writeText(selected) },
      {
        label: t('action.copyAll'),
        disabled: buffer.isEmpty,
        action: () => navigator.clipboard.writeText(buffer.text()),
      },
      null,
      { label: t('onlicode.clear'), disabled: buffer.isEmpty, action: () => buffer.clear() },
    ]);
  }
</script>

<div class="console">
  {#if buffer.trimmed}
    <p class="trimmed">{t('console.trimmed', String(MAX_LINES))}</p>
  {/if}
  <!-- svelte-ignore a11y_no_noninteractive_tabindex, a11y_no_noninteractive_element_interactions -->
  <div class="output mono" role="log" tabindex="0" bind:this={view} {oncontextmenu}>
    {#if buffer.isEmpty}
      <p class="empty">{emptyText}</p>
    {/if}
    {#each buffer.lines as line (line.id)}
      <div class="line">
        {#each line.segments as segment, index (index)}
          {#if onsource && (segment.kind === 'err' || segment.kind === 'error')}
            {#each withSources(segment.text) as piece, at (at)}
              {#if piece.source}
                <button class="source" onclick={() => onsource(piece.source!.file, piece.source!.line)}
                  >{piece.text}</button
                >
              {:else}<span class={segment.kind}>{piece.text}</span>{/if}
            {/each}
          {:else}<span class={segment.kind}>{segment.text}</span>{/if}
        {/each}<br />
      </div>
    {/each}
  </div>
</div>

<style>
  .console {
    display: flex;
    flex-direction: column;
    height: 100%;
    min-height: 0;
    background: var(--surface);
  }

  .trimmed {
    padding: 4px 12px;
    color: var(--text-muted);
    font-size: 12px;
    font-weight: 700;
  }

  .output {
    flex: 1;
    overflow: auto;
    padding: 8px 12px;
    user-select: text;
    overflow-wrap: anywhere;
  }

  /* Solo dentro de cada línea: fuera, los saltos de la plantilla se verían. */
  .line {
    white-space: pre-wrap;
  }

  .empty {
    color: var(--text-muted);
    font: 12px/1.6 var(--ui-font);
    white-space: pre-line;
  }

  .source {
    padding: 0;
    border: 0;
    background: none;
    color: var(--accent-text);
    font: inherit;
    text-decoration: underline;
    cursor: pointer;
    user-select: text;
  }

  .err,
  .error {
    color: var(--error);
  }

  .info {
    color: var(--text-muted);
  }

  .ok {
    color: var(--success);
  }

  .warning {
    color: var(--warning);
  }
</style>
