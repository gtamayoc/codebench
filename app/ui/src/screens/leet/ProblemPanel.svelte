<script lang="ts">
  import { t } from '../../lib/i18n';
  import { call, failure } from '../../lib/ipc';
  import { signatureText, type Session } from '../../lib/leet';
  import { toast } from '../../lib/toast.svelte';

  /** La ficha de un problema. Escribe sobre `session` y avisa de cada cambio. */
  let { session, onchange = () => {} }: { session: Session; onchange?: () => void } = $props();

  const TABS = [
    { id: 'statement', label: 'leet.statement' },
    { id: 'constraints', label: 'leet.constraints' },
    { id: 'notes', label: 'leet.notes' },
    { id: 'signature', label: 'leet.signature' },
  ] as const;

  let tab = $state<(typeof TABS)[number]['id']>('statement');
  let preview = $state(false);
  let html = $state('');
  let signature = $state('');
  let signatureProblem = $state('');
  let parsing: Promise<void> = Promise.resolve();
  let latest = 0;

  // Al cambiar de problema se vuelve a escribir su firma; lo que se teclea no la reescribe.
  let shown: string | undefined;
  $effect.pre(() => {
    if (session.id === shown) return;
    shown = session.id;
    signature = signatureText(session.signature);
    signatureProblem = '';
    preview = false;
  });

  function parse(): Promise<void> {
    const mine = ++latest;
    const owner = session;
    parsing = call<string | null>('parse_signature', { text: signature }).then(
      (json) => {
        if (mine !== latest || owner !== session) return;
        signatureProblem = '';
        const before = JSON.stringify(owner.signature);
        if (json) owner.signature = JSON.parse(json);
        else delete owner.signature;
        // Validar antes de ejecutar no cuenta como un cambio.
        if (JSON.stringify(owner.signature) !== before) onchange();
      },
      (error) => {
        // La firma no válida no borra la anterior.
        if (mine === latest) signatureProblem = failure(error);
      },
    );
    return parsing;
  }

  /** Lanza el primer problema que impide usar la ficha. */
  export async function validate(): Promise<void> {
    await parse();
    if (signatureProblem) throw new Error(signatureProblem);
    if (!session.name.trim()) throw new Error(t('leet.titleMissing'));
  }

  export function show(wanted: typeof tab) {
    tab = wanted;
    preview = false;
  }

  async function togglePreview() {
    preview = !preview;
    if (preview && tab !== 'signature') html = (await call<string | null>('render_markdown', { source: session[tab] })) ?? '';
  }

  function onlink(event: MouseEvent) {
    const link = (event.target as Element).closest('a');
    if (!link) return;
    event.preventDefault();
    const url = link.getAttribute('href') ?? '';
    if (url.startsWith('http')) call('open_url', { url }).catch(() => toast('warning', t('onlicode.linkFailed')));
  }
</script>

<div class="problem">
  <label class="field">
    {t('leet.title')}
    <input type="text" bind:value={session.name} oninput={onchange} />
  </label>
  <label class="field">
    {t('leet.origin')}
    <input type="text" bind:value={session.origin} oninput={onchange} />
  </label>
  <div class="tabs" role="tablist">
    {#each TABS as item (item.id)}
      <button
        role="tab"
        aria-selected={tab === item.id}
        onclick={() => show(item.id)}>{t(item.label)}</button
      >
    {/each}
  </div>
  {#if tab === 'signature'}
    <label class="row small">
      {t('label.method')}
      <input type="text" class="mono spacer" bind:value={session.method} oninput={onchange} />
    </label>
    <p class="small muted help">{'nums: int[]\ntarget: int\n-> int[]\n\n' + t('leet.signatureHelp')}</p>
    <textarea class="mono" aria-label={t('leet.signature')} spellcheck="false" bind:value={signature} oninput={parse}></textarea>
    <span class="small error-text" role="status">{signatureProblem}</span>
  {:else}
    <button class={['btn', 'small', 'toggle', { on: preview }]} aria-pressed={preview} onclick={togglePreview}>
      {t('leet.preview')}
    </button>
    {#if preview}
      <!-- El HTML lo genera el núcleo escapando todo el texto del usuario. -->
      <!-- svelte-ignore a11y_no_static_element_interactions, a11y_click_events_have_key_events -->
      <div class="view markdown" onclick={onlink} onauxclick={(event) => event.preventDefault()}>{@html html}</div>
    {:else}
      {#key tab}
        <textarea
          aria-label={t(TABS.find((item) => item.id === tab)!.label)}
          bind:value={session[tab]}
          oninput={onchange}
        ></textarea>
      {/key}
    {/if}
  {/if}
</div>

<style>
  .problem {
    display: flex;
    flex: 1;
    flex-direction: column;
    gap: 6px;
    min-height: 0;
  }

  .tabs {
    display: flex;
    flex-wrap: wrap;
    border-bottom: 1px solid var(--outline);
  }

  .tabs button {
    padding: 4px 6px;
    border: 0;
    border-bottom: 2px solid transparent;
    background: transparent;
    color: var(--text-muted);
    font-size: 12px;
    cursor: pointer;
  }

  .tabs button[aria-selected='true'] {
    border-bottom-color: var(--accent);
    color: var(--text);
  }

  .help {
    white-space: pre-wrap;
  }

  .toggle {
    align-self: flex-start;
  }

  .toggle.on {
    background: var(--surface-high);
    color: var(--text);
  }

  textarea,
  .view {
    flex: 1;
    min-height: 60px;
    resize: none;
  }

  .view {
    overflow: auto;
    padding: 4px 8px;
    border: 1px solid var(--outline);
  }
</style>
