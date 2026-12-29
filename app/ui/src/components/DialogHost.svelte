<script lang="ts">
  import { dialogs, type Confirmation, type Question } from '../lib/dialogs.svelte';
  import { t } from '../lib/i18n';
  import AskDialog from './AskDialog.svelte';
  import Modal from './Modal.svelte';

  function answerAsk(dialog: Question, answer: string | null) {
    dialogs.open.splice(dialogs.open.indexOf(dialog), 1);
    dialog.done(answer);
  }

  function answerConfirm(dialog: Confirmation, accepted: boolean) {
    dialogs.open.splice(dialogs.open.indexOf(dialog), 1);
    dialog.done(accepted);
  }
</script>

{#each dialogs.open as dialog (dialog)}
  {#if dialog.kind === 'ask'}
    <AskDialog question={dialog} finish={(answer) => answerAsk(dialog, answer)} />
  {:else}
    <Modal title={dialog.title} width={dialog.code ? 560 : 400} onclose={() => answerConfirm(dialog, false)}>
      <p class="message">{dialog.message}</p>
      {#if dialog.code}<pre class="code mono">{dialog.code}</pre>{/if}
      {#snippet footer()}
        <!-- El foco inicial está en Cancelar: estas acciones no se pueden deshacer. -->
        <button class="btn" data-autofocus onclick={() => answerConfirm(dialog, false)}>
          {t('action.cancel')}
        </button>
        <button class="btn stop" onclick={() => answerConfirm(dialog, true)}>{dialog.okText}</button>
      {/snippet}
    </Modal>
  {/if}
{/each}

<style>
  .message {
    white-space: pre-line;
  }

  .code {
    margin: 0;
    padding: 8px;
    border: 1px solid var(--outline);
    background: var(--surface);
    white-space: pre-wrap;
    overflow-wrap: anywhere;
  }
</style>
