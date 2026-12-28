<script lang="ts">
  import ContextMenu from './components/ContextMenu.svelte';
  import DialogHost from './components/DialogHost.svelte';
  import HelpDialog from './components/HelpDialog.svelte';
  import SettingsDialog from './components/SettingsDialog.svelte';
  import ToastHost from './components/ToastHost.svelte';
  import { app } from './lib/app.svelte';
  import { overlays } from './lib/overlays.svelte';
  import { chord } from './lib/keys';
  import Launcher from './screens/Launcher.svelte';
  import Leet from './screens/leet/Leet.svelte';
  import OnliCode from './screens/OnliCode.svelte';

  function onkeydown(event: KeyboardEvent) {
    // Como en la app Java, el lanzador no tiene ayuda.
    if (chord(event) !== 'f1' || app.screen === 'launcher') return;
    event.preventDefault();
    overlays.help = true;
  }
</script>

<svelte:window {onkeydown} />

{#if app.screen === 'launcher'}
  <Launcher />
{:else if app.screen === 'onlicode'}
  <OnliCode />
{:else}
  <Leet />
{/if}
{#if overlays.settings}
  <SettingsDialog onclose={() => (overlays.settings = false)} />
{/if}
{#if overlays.help}
  <HelpDialog onclose={() => (overlays.help = false)} />
{/if}
<DialogHost />
<ContextMenu />
<ToastHost />
