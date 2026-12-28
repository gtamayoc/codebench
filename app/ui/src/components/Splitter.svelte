<script lang="ts">
  /** `vertical`: barra entre columnas. Informa de cuánto se ha movido. */
  let {
    direction,
    label,
    onmove,
  }: { direction: 'vertical' | 'horizontal'; label: string; onmove: (delta: number) => void } = $props();

  let last = 0;
  let dragging = $state(false);
  const position = (event: PointerEvent) => (direction === 'vertical' ? event.clientX : event.clientY);

  function onpointerdown(event: PointerEvent) {
    if (event.button !== 0) return;
    (event.currentTarget as HTMLElement).setPointerCapture(event.pointerId);
    last = position(event);
    dragging = true;
  }

  function onpointermove(event: PointerEvent) {
    if (!dragging) return;
    onmove(position(event) - last);
    last = position(event);
  }

  function onkeydown(event: KeyboardEvent) {
    const [back, forward] = direction === 'vertical' ? ['ArrowLeft', 'ArrowRight'] : ['ArrowUp', 'ArrowDown'];
    if (event.key !== back && event.key !== forward) return;
    event.preventDefault();
    onmove(event.key === back ? -16 : 16);
  }
</script>

<!-- Un separador con foco es un control: se mueve con las flechas. -->
<!-- svelte-ignore a11y_no_noninteractive_tabindex, a11y_no_noninteractive_element_interactions -->
<div
  class={['splitter', direction, { dragging }]}
  role="separator"
  aria-orientation={direction}
  aria-label={label}
  tabindex="0"
  {onpointerdown}
  {onpointermove}
  onpointerup={() => (dragging = false)}
  onpointercancel={() => (dragging = false)}
  {onkeydown}
></div>

<style>
  .splitter {
    flex: none;
    background: var(--background);
    touch-action: none;
  }

  .vertical {
    width: 4px;
    cursor: col-resize;
  }

  .horizontal {
    height: 5px;
    cursor: row-resize;
  }

  .splitter:hover,
  .dragging {
    background: var(--outline);
  }

  .splitter:focus-visible {
    background: var(--accent);
    outline: none;
  }
</style>
