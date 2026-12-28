<script lang="ts" module>
  export interface TreeNode {
    name: string;
    path: string;
    dir: boolean;
    children: TreeNode[];
  }
</script>

<script lang="ts">
  import { tick } from 'svelte';
  import Icon from './Icon.svelte';

  let {
    root,
    selected = $bindable(null),
    label,
    onopen,
    onmenu,
    onrename,
    ondelete,
    onrefresh,
  }: {
    root: TreeNode;
    selected: string | null;
    label: string;
    onopen: (node: TreeNode) => void;
    onmenu: (node: TreeNode | null, x: number, y: number) => void;
    onrename: (node: TreeNode) => void;
    ondelete: (node: TreeNode) => void;
    onrefresh: () => void;
  } = $props();

  /** Carpetas cerradas y abiertas por el usuario. La raíz empieza abierta y el resto cerradas. */
  let toggled = $state<Record<string, boolean>>({});
  let list: HTMLDivElement;

  const isOpen = (node: TreeNode) => toggled[node.path] ?? node.path === root.path;

  const rows = $derived.by(() => {
    const found: { node: TreeNode; depth: number; parent: TreeNode | null }[] = [];
    const walk = (node: TreeNode, depth: number, parent: TreeNode | null) => {
      found.push({ node, depth, parent });
      if (node.dir && isOpen(node)) node.children.forEach((child) => walk(child, depth + 1, node));
    };
    walk(root, 0, null);
    return found;
  });

  /** Abre las carpetas hasta una ruta, para poder seleccionarla. */
  export function reveal(path: string) {
    const walk = (node: TreeNode): boolean => {
      if (node.path === path) return true;
      const found = node.children.some(walk);
      if (found) toggled[node.path] = true;
      return found;
    };
    walk(root);
    selected = path;
  }

  async function select(path: string) {
    selected = path;
    await tick();
    const row = list.querySelector<HTMLElement>(`[aria-selected="true"]`);
    row?.focus();
  }

  function activate(node: TreeNode) {
    selected = node.path;
    if (node.dir) toggled[node.path] = !isOpen(node);
    else onopen(node);
  }

  function onkeydown(event: KeyboardEvent) {
    if (event.ctrlKey || event.altKey) return;
    const at = rows.findIndex((row) => row.node.path === selected);
    const row = rows[at];
    if (event.key === 'ArrowDown') select(rows[Math.min(at + 1, rows.length - 1)].node.path);
    else if (event.key === 'ArrowUp') select(rows[Math.max(at - 1, 0)].node.path);
    else if (event.key === 'F5') onrefresh();
    else if (!row) return;
    else if (event.key === 'ArrowRight' && row.node.dir) toggled[row.node.path] = true;
    else if (event.key === 'ArrowLeft') {
      if (row.node.dir && isOpen(row.node)) toggled[row.node.path] = false;
      else if (row.parent) select(row.parent.path);
    } else if (event.key === 'Enter') activate(row.node);
    else if (event.key === 'F2' && row.parent) onrename(row.node);
    else if (event.key === 'Delete' && row.parent) ondelete(row.node);
    else return;
    event.preventDefault();
  }

  function oncontextmenu(event: MouseEvent, node: TreeNode | null) {
    event.preventDefault();
    event.stopPropagation();
    selected = node?.path ?? null;
    onmenu(node, event.clientX, event.clientY);
  }
</script>

<div
  class="tree"
  role="tree"
  aria-label={label}
  tabindex="-1"
  bind:this={list}
  {onkeydown}
  oncontextmenu={(event) => oncontextmenu(event, null)}
>
  {#each rows as { node, depth } (node.path)}
    <div
      class="node"
      role="treeitem"
      aria-level={depth + 1}
      aria-selected={node.path === selected}
      aria-expanded={node.dir ? isOpen(node) : undefined}
      tabindex={node.path === selected || (!selected && depth === 0) ? 0 : -1}
      style:padding-left="{6 + depth * 14}px"
      title={node.name}
      onclick={() => activate(node)}
      onkeydown={(event) => {
        if (event.key === ' ') activate(node);
      }}
      onfocus={() => (selected = node.path)}
      oncontextmenu={(event) => oncontextmenu(event, node)}
    >
      <span class="chevron">
        {#if node.dir}<Icon name={isOpen(node) ? 'chevronDown' : 'chevronRight'} size={12} />{/if}
      </span>
      <Icon name={node.dir ? 'folder' : 'file'} size={14} />
      <span class="name">{node.name}</span>
    </div>
  {/each}
</div>

<style>
  .tree {
    height: 100%;
    overflow: auto;
    padding: 4px 0;
    background: var(--surface);
    font-size: 12px;
  }

  .node {
    display: flex;
    align-items: center;
    gap: 5px;
    height: 24px;
    padding-right: 8px;
    color: var(--text-muted);
    cursor: pointer;
    white-space: nowrap;
  }

  .node:hover {
    background: var(--ghost-hover);
  }

  .node[aria-selected='true'] {
    background: var(--selection);
    color: var(--text);
  }

  .node:focus-visible {
    outline: 1px solid var(--accent);
    outline-offset: -1px;
  }

  .chevron {
    display: inline-flex;
    width: 12px;
  }

  .name {
    overflow: hidden;
    color: var(--text);
    text-overflow: ellipsis;
  }
</style>
