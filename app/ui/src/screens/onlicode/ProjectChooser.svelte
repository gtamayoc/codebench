<script lang="ts">
  import { onMount } from 'svelte';
  import Modal from '../../components/Modal.svelte';
  import { ask } from '../../lib/dialogs.svelte';
  import { t } from '../../lib/i18n';
  import { call, isProblem } from '../../lib/ipc';
  import type { Project } from '../../lib/onli';

  let { onchoose, oncancel }: { onchoose: (project: Project) => void; oncancel: () => void } = $props();

  let recent = $state<{ name: string; path: string }[]>([]);
  let loaded = $state(false);
  let chosen = $state(0);
  let problem = $state('');
  let list = $state<HTMLDivElement>();

  onMount(async () => {
    recent = (await call<typeof recent | null>('recent_projects')) ?? [];
    loaded = true;
    // Con proyectos recientes lo habitual es abrir uno; sin ellos, crear el primero.
    queueMicrotask(() =>
      (recent.length ? list?.querySelector<HTMLElement>('[role="option"]') : document.querySelector<HTMLElement>('.create'))?.focus(),
    );
  });

  async function attempt(command: string, args: Record<string, unknown>) {
    try {
      onchoose(await call<Project>(command, args));
    } catch (error) {
      problem = isProblem(error) ? t(error.key, error.arg) : String(error);
    }
  }

  const open = (index: number) => recent[index] && attempt('open_project', { path: recent[index].path });

  async function create() {
    const name = await ask({
      title: t('onlicode.newProject'),
      label: t('onlicode.projectName'),
      okText: t('action.create'),
      validate: async (value) => {
        const found = await call<{ key: string; arg: string } | null>('check_project_name', { name: value });
        return found ? t(found.key, found.arg) : null;
      },
    });
    if (name) await attempt('new_project', { name });
  }

  async function openFolder() {
    const path = await call<string | null>('pick_folder', { title: t('onlicode.openFolder') });
    if (path) await attempt('open_project', { path });
  }

  function onkeydown(event: KeyboardEvent) {
    const step = event.key === 'ArrowDown' ? 1 : event.key === 'ArrowUp' ? -1 : 0;
    if (event.key === 'Enter') open(chosen);
    else if (step) {
      chosen = Math.max(0, Math.min(recent.length - 1, chosen + step));
      list?.querySelectorAll<HTMLElement>('[role="option"]')[chosen]?.focus();
    } else return;
    event.preventDefault();
  }
</script>

<Modal title={t('onlicode.recentProjects')} width={520} height={400} onclose={oncancel}>
  <div class="list" role="listbox" tabindex="-1" bind:this={list} {onkeydown}>
    {#each recent as project, index (project.path)}
      <div
        role="option"
        aria-selected={index === chosen}
        tabindex={index === chosen ? 0 : -1}
        onclick={() => (chosen = index)}
        ondblclick={() => open(index)}
        onfocus={() => (chosen = index)}
        onkeydown={() => {}}
      >
        <strong>{project.name}</strong>
        <span class="small muted">{project.path}</span>
      </div>
    {:else}
      {#if loaded}<p class="muted">{t('onlicode.noRecent')}</p>{/if}
    {/each}
  </div>
  {#snippet footer()}
    <span class="problem small error-text" role="alert" title={problem}>{problem}</span>
    <button class="btn" onclick={openFolder}>{t('onlicode.openFolder')}</button>
    <button class={['btn', 'create', { primary: loaded && !recent.length }]} onclick={create}>
      {t('onlicode.newProject')}
    </button>
    {#if recent.length}
      <button class="btn primary" onclick={() => open(chosen)}>{t('action.open')}</button>
    {/if}
  {/snippet}
</Modal>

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

  [role='option'] span {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .problem {
    flex: 1;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
</style>
