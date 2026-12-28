<script lang="ts">
  import { t } from '../../lib/i18n';
  import { call } from '../../lib/ipc';
  import type { Session } from '../../lib/leet';
  import { toast } from '../../lib/toast.svelte';
  import ProblemPanel from './ProblemPanel.svelte';

  /** El enunciado con formato y, con «Editar», la ficha completa: textos, notas y firma. */
  let { session, onchange }: { session: Session; onchange: () => void } = $props();

  let editing = $state(false);
  let statement = $state('');
  let constraints = $state('');
  let panel = $state<ProblemPanel>();

  export const validate = () => panel!.validate();

  export function show(tab: 'statement' | 'constraints' | 'notes' | 'signature') {
    editing = true;
    panel!.show(tab);
  }

  // Al cambiar de problema se empieza leyendo.
  let shown: string | undefined;
  $effect.pre(() => {
    if (session.id !== shown) editing = false;
    shown = session.id;
  });

  /** Cada restricción es una línea; sin viñetas, el formato las juntaría en un párrafo. */
  const listed = (text: string) =>
    text
      .split(/\r?\n/)
      .filter((line) => line.trim())
      .map((line) => (/^\s*([-*•]\s|\d+\.\s|#|>|\|)/.test(line) ? line : `- ${line.trim()}`))
      .join('\n');

  let latest = 0;
  $effect(() => {
    if (editing) return;
    const mine = ++latest;
    const render = (source: string) => (source.trim() ? call<string | null>('render_markdown', { source }) : '');
    Promise.all([render(session.statement), render(listed(session.constraints))]).then(([first, second]) => {
      if (mine === latest) [statement, constraints] = [first ?? '', second ?? ''];
    });
  });

  function onlink(event: MouseEvent) {
    const link = (event.target as Element).closest('a');
    if (!link) return;
    event.preventDefault();
    const url = link.getAttribute('href') ?? '';
    if (url.startsWith('http')) call('open_url', { url }).catch(() => toast('warning', t('onlicode.linkFailed')));
  }
</script>

<div class="top">
  <h2 title={session.name}>{session.name}</h2>
  <button class="btn small" aria-pressed={editing} onclick={() => (editing = !editing)}>
    {t(editing ? 'leet.editDone' : 'leet.edit')}
  </button>
</div>
<!-- La ficha sigue montada: ejecutar, enviar y exportar la validan aunque no se vea. -->
<div class={['edit', { hidden: !editing }]}>
  <ProblemPanel bind:this={panel} {session} {onchange} />
</div>
{#if !editing}
  <!-- El HTML lo genera el núcleo escapando todo el texto del usuario. -->
  <!-- svelte-ignore a11y_no_static_element_interactions, a11y_click_events_have_key_events -->
  <div class="view markdown" onclick={onlink} onauxclick={(event) => event.preventDefault()}>
    {#if statement}
      {@html statement}
    {:else}
      <p class="muted">{t('leet.noStatement')}</p>
    {/if}
    {#if constraints}
      <h4>{t('leet.constraints')}</h4>
      {@html constraints}
    {/if}
  </div>
{/if}

<style>
  .top {
    display: flex;
    flex: none;
    align-items: center;
    gap: 8px;
  }

  h2 {
    flex: 1;
    overflow: hidden;
    font-size: 16px;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .edit {
    display: flex;
    flex: 1;
    flex-direction: column;
    min-height: 0;
  }

  .view {
    flex: 1;
    min-height: 0;
    overflow: auto;
  }

  .hidden {
    display: none;
  }
</style>
