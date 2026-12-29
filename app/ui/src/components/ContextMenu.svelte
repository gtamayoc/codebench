<script lang="ts">
  import { menu, type MenuItem } from '../lib/menu.svelte';
  import Icon from './Icon.svelte';

  let element = $state<HTMLDivElement>();
  let left = $state(0);
  let top = $state(0);
  let previous: HTMLElement | null = null;

  const entries = () => [...(element?.querySelectorAll<HTMLButtonElement>('button:enabled') ?? [])];

  function close() {
    menu.open = null;
    previous?.focus();
  }

  function choose(item: Extract<MenuItem, { action: () => void }>) {
    close();
    item.action();
  }

  $effect(() => {
    const open = menu.open;
    if (!open || !element) return;
    previous = document.activeElement as HTMLElement | null;
    // Sin salirse de la ventana.
    left = Math.max(4, Math.min(open.x, window.innerWidth - element.offsetWidth - 4));
    top = Math.max(4, Math.min(open.y, window.innerHeight - element.offsetHeight - 4));
    entries()[0]?.focus();
  });

  function onkeydown(event: KeyboardEvent) {
    const list = entries();
    const at = list.indexOf(document.activeElement as HTMLButtonElement);
    if (event.key === 'Escape' || event.key === 'Tab') close();
    else if (event.key === 'ArrowDown') list[(at + 1) % list.length]?.focus();
    else if (event.key === 'ArrowUp') list[(at - 1 + list.length) % list.length]?.focus();
    else return;
    event.preventDefault();
    event.stopPropagation();
  }
</script>

<svelte:window
  onpointerdown={(event) => {
    if (menu.open && !element?.contains(event.target as Node)) menu.open = null;
  }}
  onblur={() => (menu.open = null)}
  onresize={() => (menu.open = null)}
/>

{#if menu.open}
  <div
    class="menu"
    role="menu"
    tabindex="-1"
    bind:this={element}
    style:left="{left}px"
    style:top="{top}px"
    {onkeydown}
  >
    {#each menu.open.items as item, index (index)}
      {#if item === null}
        <hr />
      {:else if 'header' in item}
        <p>{item.header}</p>
      {:else}
        <button
          role={item.checked === undefined ? 'menuitem' : 'menuitemcheckbox'}
          aria-checked={item.checked}
          disabled={item.disabled}
          onclick={() => choose(item)}
        >
          <span class="mark">{#if item.checked}<Icon name="ok" size={12} />{/if}</span>
          <span class="label">
            {item.label}
            {#if item.reason}<span class="reason">{item.reason}</span>{/if}
          </span>
          <span class="shortcut">{item.shortcut ?? ''}</span>
        </button>
      {/if}
    {/each}
  </div>
{/if}

<style>
  .menu {
    position: fixed;
    z-index: 40;
    min-width: 200px;
    max-height: calc(100vh - 8px);
    overflow: auto;
    padding: 4px 0;
    border: 1px solid var(--outline);
    background: var(--surface-high);
  }

  button {
    display: flex;
    align-items: center;
    gap: 8px;
    width: 100%;
    padding: 6px 12px 6px 8px;
    border: 0;
    background: transparent;
    text-align: left;
    cursor: pointer;
  }

  button:hover:enabled,
  button:focus-visible {
    background: var(--selection);
    outline: none;
  }

  button:disabled {
    color: var(--disabled-text);
    cursor: default;
  }

  .mark {
    display: inline-flex;
    width: 12px;
  }

  .label {
    flex: 1;
  }

  .reason {
    display: block;
    max-width: 260px;
    margin-top: 2px;
    color: var(--text-muted);
    font-size: 12px;
  }

  .shortcut {
    color: var(--text-muted);
    font-size: 12px;
  }

  p {
    padding: 4px 12px 2px 28px;
    color: var(--text-muted);
    font-size: 12px;
    font-weight: 700;
  }

  hr {
    margin: 4px 0;
    border: 0;
    border-top: 1px solid var(--outline);
  }
</style>
