<script lang="ts" module>
  import type { IconName } from './Icon.svelte';

  export interface RailItem {
    icon: IconName;
    label: string;
    hint?: string;
    active?: boolean;
    action: () => void;
  }
</script>

<script lang="ts">
  import Icon from './Icon.svelte';

  let { top, bottom = [] }: { top: RailItem[]; bottom?: RailItem[] } = $props();
</script>

{#snippet button(item: RailItem)}
  <button
    class={{ active: item.active }}
    title={item.hint ?? item.label}
    aria-label={item.label}
    aria-pressed={item.active}
    onclick={item.action}
  >
    <Icon name={item.icon} />
  </button>
{/snippet}

<nav>
  <div>
    {#each top as item (item.label)}{@render button(item)}{/each}
  </div>
  <div>
    {#each bottom as item (item.label)}{@render button(item)}{/each}
  </div>
</nav>

<style>
  nav {
    display: flex;
    flex: none;
    flex-direction: column;
    justify-content: space-between;
    width: 48px;
    padding: 8px 6px;
    border-right: 1px solid var(--outline);
    background: var(--background);
  }

  div {
    display: flex;
    flex-direction: column;
    gap: 2px;
  }

  button {
    position: relative;
    display: grid;
    place-items: center;
    width: 34px;
    height: 34px;
    border: 0;
    border-radius: 3px;
    background: transparent;
    color: var(--text-muted);
    cursor: pointer;
  }

  button:hover {
    background: var(--surface-hover);
    color: var(--text);
  }

  .active {
    background: var(--surface-high);
    color: var(--text);
  }

  .active::before {
    position: absolute;
    top: 10px;
    bottom: 10px;
    left: 0;
    width: 2px;
    background: var(--accent);
    content: '';
  }
</style>
