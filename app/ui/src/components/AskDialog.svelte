<script lang="ts">
  import { onMount } from 'svelte';
  import type { Question } from '../lib/dialogs.svelte';
  import { t } from '../lib/i18n';
  import Modal from './Modal.svelte';

  let { question, finish }: { question: Question; finish: (answer: string | null) => void } =
    $props();

  // Cada pregunta monta su propio diálogo: el valor inicial no cambia después.
  // svelte-ignore state_referenced_locally
  let value = $state(question.initial);
  let problem = $state<string | null>(null);
  let checking = $state(true);
  let field: HTMLInputElement;
  let turn = 0;

  async function check() {
    const mine = ++turn;
    checking = true;
    const text = value.trim();
    const found = text ? await question.validate(text) : null;
    if (mine !== turn) return;
    problem = found;
    checking = false;
  }

  async function submit(event: Event) {
    event.preventDefault();
    await check();
    if (value.trim() && !problem) finish(value.trim());
  }

  onMount(() => {
    check();
    // Al renombrar se selecciona solo el nombre: lo habitual es conservar la extensión.
    const dot = question.initial.lastIndexOf('.');
    field.focus();
    field.setSelectionRange(0, dot > 0 ? dot : question.initial.length);
  });
</script>

<Modal title={question.title} onclose={() => finish(null)}>
  <form onsubmit={submit}>
    <label class="field">
      {question.label}
      <input type="text" bind:this={field} bind:value oninput={check} spellcheck="false" />
    </label>
    <p class="small error-text" role="alert">{problem ?? '\u00a0'}</p>
    <div class="buttons">
      <button type="button" class="btn" onclick={() => finish(null)}>{t('action.cancel')}</button>
      <button type="submit" class="btn primary" disabled={checking || !value.trim() || !!problem}>
        {question.okText}
      </button>
    </div>
  </form>
</Modal>

<style>
  form {
    display: flex;
    flex-direction: column;
    gap: 6px;
  }

  .buttons {
    display: flex;
    justify-content: flex-end;
    gap: 8px;
  }
</style>
