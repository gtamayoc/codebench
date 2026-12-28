<script lang="ts">
  import { onMount } from 'svelte';
  import Modal from '../../components/Modal.svelte';
  import { confirm } from '../../lib/dialogs.svelte';
  import { t } from '../../lib/i18n';
  import { call } from '../../lib/ipc';
  import { formatDate, type Session, type Summary } from '../../lib/leet';
  import NewProblem from './NewProblem.svelte';

  let {
    onchoose,
    oncancel,
    ondelete = () => {},
  }: { onchoose: (session: Session) => void; oncancel: () => void; ondelete?: (id: string) => void } = $props();

  let sessions = $state<Summary[]>([]);
  let loaded = $state(false);
  let chosen = $state(0);
  let creating = $state(false);
  let list = $state<HTMLDivElement>();

  const focusRow = () => queueMicrotask(() => list?.querySelectorAll<HTMLElement>('[role="option"]')[chosen]?.focus());

  onMount(async () => {
    sessions = (await call<Summary[] | null>('list_sessions')) ?? [];
    loaded = true;
    if (sessions.length) focusRow();
    else queueMicrotask(() => document.querySelector<HTMLElement>('.new-session')?.focus());
  });

  async function open() {
    const summary = sessions[chosen];
    if (summary) onchoose(JSON.parse(await call<string>('open_session', { id: summary.id })));
  }

  async function remove() {
    const summary = sessions[chosen];
    if (!summary) return;
    const accepted = await confirm({
      title: t('sessions.deleteTitle'),
      message: t('sessions.deleteQuestion', summary.name),
      okText: t('action.delete'),
    });
    if (!accepted) return;
    await call('delete_session', { id: summary.id });
    ondelete(summary.id);
    sessions.splice(chosen, 1);
    chosen = Math.max(0, Math.min(chosen, sessions.length - 1));
    focusRow();
  }

  const describe = (s: Summary) =>
    t(
      'sessions.meta',
      formatDate(s.updatedAt),
      String(s.cases),
      t(s.versions === 1 ? 'version.one' : 'version.many', String(s.versions)),
    );

  function onkeydown(event: KeyboardEvent) {
    const step = event.key === 'ArrowDown' ? 1 : event.key === 'ArrowUp' ? -1 : 0;
    if (event.key === 'Enter') open();
    else if (event.key === 'Delete') remove();
    else if (step) {
      chosen = Math.max(0, Math.min(sessions.length - 1, chosen + step));
      focusRow();
    } else return;
    event.preventDefault();
  }
</script>

<Modal title={t('sessions.header')} width={560} height={420} onclose={oncancel}>
  <div class="list" role="listbox" tabindex="-1" bind:this={list} {onkeydown}>
    {#each sessions as session, index (session.id)}
      <div
        role="option"
        aria-selected={index === chosen}
        tabindex={index === chosen ? 0 : -1}
        onclick={() => (chosen = index)}
        ondblclick={open}
        onfocus={() => (chosen = index)}
        onkeydown={() => {}}
      >
        <strong>{session.name}</strong>
        <span class="small muted">{describe(session)}</span>
      </div>
    {:else}
      {#if loaded}<p class="muted">{t('sessions.empty')}</p>{/if}
    {/each}
  </div>
  {#snippet footer()}
    <button class="btn" disabled={!sessions.length} onclick={remove}>{t('action.delete')}</button>
    <button class="btn new-session" onclick={() => (creating = true)}>{t('action.newSession')}</button>
    <button class="btn primary" disabled={!sessions.length} onclick={open}>{t('action.open')}</button>
  {/snippet}
</Modal>

{#if creating}
  <NewProblem oncreate={onchoose} oncancel={() => (creating = false)} />
{/if}

<style>
  .list {
    flex: 1;
    overflow: auto;
    background: var(--surface);
    padding: 8px;
  }

  [role='option'] {
    display: flex;
    flex-direction: column;
    padding: 6px 8px;
    border-radius: 3px;
    cursor: pointer;
  }

  [role='option']:hover {
    background: var(--ghost-hover);
  }

  [role='option'][aria-selected='true'] {
    background: var(--selection);
  }
</style>
