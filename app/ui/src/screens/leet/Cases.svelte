<script lang="ts">
  import { tick } from 'svelte';
  import Icon, { type IconName } from '../../components/Icon.svelte';
  import { ask } from '../../lib/dialogs.svelte';
  import { t } from '../../lib/i18n';
  import { call, failure } from '../../lib/ipc';
  import { inputOf, newCase, type Session, type TestCase } from '../../lib/leet';
  import { showMenuUnder } from '../../lib/menu.svelte';
  import { toast } from '../../lib/toast.svelte';
  import type { Mark } from './runner.svelte';

  let {
    session,
    marks,
    busy,
    onchange,
    onedit,
    onrun,
  }: {
    session: Session;
    marks: Record<string, Mark>;
    busy: boolean;
    onchange: () => void;
    /** Los datos del caso cambiaron: su último resultado ya no vale. */
    onedit: (id: string) => void;
    onrun: (id: string) => void;
  } = $props();

  let selected = $state('');
  let strip = $state<HTMLDivElement>();
  let form = $state<HTMLDivElement>();
  let fields = $state<[string, string][]>([]);
  /** La entrada no se entiende como `nombre = valor`: se escribe entera. */
  let raw = $state(false);
  /** Casos tipados cuyos datos no encajan con la firma. */
  let review = $state<Record<string, string>>({});

  const current = $derived(session.cases.find((c) => c.id === selected) ?? session.cases[0]);
  const typed = $derived(!!current?.data && !!session.signature);

  const ICONS: Record<Mark, IconName | null> = {
    PASSED: 'ok',
    FAILED: 'error',
    ERROR: 'error',
    TIMEOUT: 'warning',
    RUNNING: 'working',
    NONE: null,
  };

  let checking: ReturnType<typeof setTimeout> | undefined;
  $effect(() => {
    // La firma y los datos deciden qué casos tipados hay que revisar.
    const data = session.cases.filter((c) => c.data);
    void JSON.stringify([session.signature, data.map((c) => [c.input, c.expected, c.hasExpected])]);
    clearTimeout(checking);
    if (!data.length) {
      review = {};
      return;
    }
    checking = setTimeout(() => check().catch((error) => toast('error', failure(error))), 150);
    return () => clearTimeout(checking);
  });

  /** Falla si el núcleo no puede leer la sesión: no es lo mismo que no tener nada que revisar. */
  async function check(): Promise<void> {
    const found = (await call<[string, string][] | null>('check_cases', { session: JSON.stringify(session) })) ?? [];
    review = Object.fromEntries(found);
  }

  // Los campos por parámetro salen de la entrada al elegir el caso; después mandan ellos.
  let shown = '';
  $effect(() => {
    const signature = session.signature;
    const test = current;
    const key = test && typed ? `${session.id}/${test.id}/${signature!.names.join()}` : '';
    if (key === shown) return;
    shown = key;
    raw = false;
    fields = key ? signature!.names.map((name) => [name, '']) : [];
    if (key) void loadFields(key, test!.input);
  });

  /** Solo vale la última lectura: una respuesta atrasada no pisa lo escrito después. */
  let loads = 0;
  async function loadFields(key: string, input: string) {
    const mine = ++loads;
    const found = new Map((await call<[string, string][] | null>('input_fields', { input })) ?? []);
    if (mine !== loads || key !== shown) return;
    raw = !!input.trim() && !fields.some(([name]) => found.has(name));
    fields = fields.map(([name]) => [name, found.get(name) ?? '']);
  }

  function edited() {
    onedit(current!.id);
    onchange();
  }

  function setInput(value: string) {
    current!.input = value;
    edited();
  }

  function setField(index: number, value: string) {
    loads++;
    fields[index][1] = value;
    setInput(inputOf(fields));
  }

  function setExpected(value: string) {
    current!.expected = value;
    current!.hasExpected = value !== '';
    edited();
  }

  export function select(id: string) {
    selected = id;
  }

  /** Para ejecutar `ids`: el primer caso tipado no válido, ya seleccionado. */
  export async function typedError(ids: string[]): Promise<string | null> {
    await check();
    const bad = session.cases.find((c) => ids.includes(c.id) && c.id in review);
    if (!bad) return null;
    select(bad.id);
    return `${bad.name}: ${review[bad.id]}`;
  }

  async function insert(test: TestCase, at = session.cases.length) {
    session.cases.splice(at, 0, test);
    select(test.id);
    onchange();
    await tick();
    form?.querySelector<HTMLElement>('input, textarea')?.focus();
  }

  function add() {
    const data = !!session.signature;
    const test = newCase(t('tests.newCase', String(session.cases.length + 1)));
    void insert({ ...test, data, hasExpected: !data, language: session.language });
  }

  function duplicate() {
    const copy = $state.snapshot(current!) as TestCase;
    const name = t('cases.copyName', copy.name);
    void insert({ ...copy, id: crypto.randomUUID(), name, example: false }, session.cases.indexOf(current!) + 1);
  }

  async function rename() {
    const test = current!;
    const name = await ask({
      title: t('cases.rename'),
      label: t('col.name'),
      initial: test.name,
      okText: t('cases.rename'),
      validate: (value) => (value.trim() ? null : t('cases.nameMissing')),
    });
    if (name === null || name.trim() === test.name) return;
    test.name = name.trim();
    onchange();
  }

  function remove() {
    const test = current!;
    const owner = session;
    const at = owner.cases.indexOf(test);
    const removed = $state.snapshot(test) as TestCase;
    owner.cases.splice(at, 1);
    selected = owner.cases[Math.min(at, owner.cases.length - 1)]?.id ?? '';
    onchange();
    toast('info', t('cases.removed', removed.name), t('action.undo'), () => {
      if (session !== owner) return;
      owner.cases.splice(at, 0, removed);
      selected = removed.id;
      onchange();
    });
  }

  function toggle(key: 'data' | 'example') {
    current![key] = !current![key];
    edited();
  }

  function menu(button: Element) {
    const test = current;
    if (!test) return;
    showMenuUnder(button, [
      { label: t('cases.runOne'), disabled: busy, action: () => onrun(test.id) },
      null,
      { label: t('cases.duplicate'), action: duplicate },
      { label: t('cases.rename'), shortcut: 'F2', action: rename },
      {
        label: t('leet.data'),
        checked: test.data,
        disabled: !session.signature && !test.data,
        action: () => toggle('data'),
      },
      { label: t('leet.example'), checked: test.example, action: () => toggle('example') },
      null,
      { label: t('action.delete'), shortcut: t('shortcut.deleteKey'), action: remove },
    ]);
  }

  async function onkeydown(event: KeyboardEvent) {
    const index = session.cases.indexOf(current!);
    const step = event.key === 'ArrowRight' ? 1 : event.key === 'ArrowLeft' ? -1 : 0;
    if (event.key === 'Delete') remove();
    else if (event.key === 'F2' && !event.ctrlKey) void rename();
    else if (step) select(session.cases[(index + step + session.cases.length) % session.cases.length].id);
    else return;
    event.preventDefault();
    await tick();
    strip?.querySelector<HTMLElement>('[aria-selected="true"]')?.focus();
  }
</script>

<div class="cases">
  <div class="strip">
    <div class="tabs" role="tablist" aria-label={t('panel.tests')} bind:this={strip}>
      {#each session.cases as test (test.id)}
        {const mark = $derived(marks[test.id] ?? 'NONE')}
        {const icon = $derived(ICONS[mark])}
        <button
          role="tab"
          class="tab"
          aria-selected={test === current}
          tabindex={test === current ? 0 : -1}
          title={[test.example ? t('leet.exampleTag') : '', test.name, mark === 'NONE' ? '' : t(`mark.${mark}`)]
            .filter(Boolean)
            .join(' · ')}
          onclick={() => select(test.id)}
          ondblclick={rename}
          {onkeydown}
        >
          {#if icon}<span class={icon}><Icon name={icon} size={12} /></span>{/if}
          {#if test.id in review}<span class="warning" aria-label={t('tests.review')}>!</span>{/if}
          <span class="name">{test.name}</span>
          {#if test.example}<span class="tag">{t('leet.exampleTag')}</span>{/if}
        </button>
      {/each}
    </div>
    <button class="btn small" title={t('cases.add')} aria-label={t('cases.add')} onclick={add}>+</button>
    <span class="spacer"></span>
    <button
      class="btn small"
      title={t('cases.menu')}
      aria-label={t('cases.menu')}
      disabled={!current}
      onclick={(event) => menu(event.currentTarget)}><Icon name="dots" size={14} /></button
    >
  </div>
  {#if current}
    <div class="form" role="tabpanel" aria-label={current.name} bind:this={form}>
      {#if current.id in review}<p class="small warning" role="status">{review[current.id]}</p>{/if}
      {#if typed && !raw}
        {#each fields as [name, value], index (name)}
          <label class="field">
            <span><span class="mono">{name}</span> <span class="muted">{session.signature!.types[index]}</span></span>
            <input
              id="param-{index}"
              type="text"
              class="mono"
              spellcheck="false"
              {value}
              oninput={(event) => setField(index, event.currentTarget.value)}
            />
          </label>
        {/each}
      {:else}
        <label class="field">
          {t('col.input')}
          <textarea
            class="mono case-input"
            spellcheck="false"
            rows={2}
            value={current.input}
            oninput={(event) => setInput(event.currentTarget.value)}
          ></textarea>
        </label>
      {/if}
      <label class="field">
        {t('col.expected')}
        <textarea
          class="mono case-expected"
          spellcheck="false"
          rows={typed && !raw ? 1 : 2}
          placeholder={typed ? t('cases.expectedHint') : ''}
          value={current.expected}
          oninput={(event) => setExpected(event.currentTarget.value)}
        ></textarea>
      </label>
    </div>
  {:else}
    <p class="muted small empty">{t('cases.empty')}</p>
  {/if}
</div>

<style>
  .cases {
    display: flex;
    flex-direction: column;
    height: 100%;
    min-height: 0;
  }

  .strip {
    display: flex;
    flex: none;
    align-items: center;
    gap: 4px;
    padding: 6px 8px;
  }

  .tabs {
    display: flex;
    gap: 4px;
    min-width: 0;
    overflow-x: auto;
    scrollbar-width: thin;
  }

  .tab {
    display: flex;
    flex: none;
    align-items: center;
    gap: 5px;
    max-width: 200px;
    height: 26px;
    padding: 0 10px;
    border: 0;
    border-radius: 4px;
    background: transparent;
    color: var(--text-muted);
    font-size: 12px;
    cursor: pointer;
  }

  .tab:hover {
    background: var(--surface-hover);
  }

  .tab[aria-selected='true'] {
    background: var(--surface-high);
    color: var(--text);
  }

  .name {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .tag {
    color: var(--text-muted);
    font-size: 11px;
  }

  .form {
    display: flex;
    flex: 1;
    flex-direction: column;
    gap: 10px;
    min-height: 0;
    padding: 4px 12px 12px;
    overflow: auto;
  }

  .form > * {
    flex: none;
  }

  textarea {
    min-height: 31px;
    resize: vertical;
  }

  .ok {
    color: var(--success);
  }

  .warning {
    color: var(--warning);
  }

  .error {
    color: var(--error);
  }

  .empty {
    padding: 8px 12px;
  }
</style>
