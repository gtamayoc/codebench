<script lang="ts" module>
  const PATHS = {
    home: 'M-7 0 0-7 7 0M-5 0h10v7h-10z',
    folder: 'M-7-5h4l2 2M-7-3h14v10h-14z',
    search: 'M-6-1a5 5 0 1 0 10 0a5 5 0 1 0-10 0M3 3l4 4',
    branch: 'M0-6v12M0 0h5M-1.5-6h3M-1.5 6h3M6-1.5v3',
    grid: 'M-7-7h5v5h-5zM2-7h5v5h-5zM-7 2h5v5h-5zM2 2h5v5h-5z',
    gear: 'M-3 0a3 3 0 1 0 6 0a3 3 0 1 0-6 0M5 0h2M-7 0h2M0 5v2M0-7v2M3.5 3.5l1.5 1.5M-5-5l1.5 1.5M-3.5 3.5-5 5M5-5 3.5-3.5',
    note: 'M-6-7h12v14h-12zM-3-3h6M-3 0h6M-3 3h4',
    console: 'M-7-5h14v10h-14zM-4-2l3 2-3 2M1 2h3',
    file: 'M-5-7h6l4 4v10h-10zM1-7v4h4',
    chevronRight: 'M-2-4 2 0-2 4',
    chevronDown: 'M-4-2 0 2 4-2',
    close: 'M-5-5 5 5M-5 5 5-5',
    minimize: 'M-5 0h10',
    maximize: 'M-5-5h10v10h-10z',
    ok: 'M-5 0-2 3 5-4',
    warning: 'M0-6 7 6h-14zM0-2v3M0 3.5v.5',
    error: 'M-7 0a7 7 0 1 0 14 0a7 7 0 1 0-14 0M-3-3 3 3M-3 3 3-3',
    info: 'M-7 0a7 7 0 1 0 14 0a7 7 0 1 0-14 0M0-1v5M0-4v.5',
    working: 'M0-6a6 6 0 1 1-6 6',
    help: 'M-7 0a7 7 0 1 0 14 0a7 7 0 1 0-14 0M-2-2a2 2 0 1 1 2 2v1M0 3.5v.5',
    dots: 'M-5 0h.1M0 0h.1M5 0h.1',
  } as const;

  export type IconName = keyof typeof PATHS;
</script>

<script lang="ts">
  let { name, size = 18 }: { name: IconName; size?: number } = $props();
</script>

<svg class={{ spin: name === 'working' }} width={size} height={size} viewBox="-9 -9 18 18" aria-hidden="true">
  <path d={PATHS[name]} />
</svg>

<style>
  svg {
    flex: none;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.25;
    stroke-linecap: round;
    stroke-linejoin: round;
  }

  .spin {
    animation: spin 0.9s linear infinite;
  }

  @keyframes spin {
    to {
      transform: rotate(360deg);
    }
  }
</style>
