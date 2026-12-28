<script lang="ts">
  import Modal from '../../components/Modal.svelte';
  import { t } from '../../lib/i18n';
  import type { JudgeInfo } from '../../lib/leet';

  let {
    examples,
    judge,
    onexport,
    onclose,
  }: {
    /** Nombres de los casos que se comparten. */
    examples: string[];
    judge: JudgeInfo | null;
    onexport: (includeJudge: boolean) => void;
    onclose: () => void;
  } = $props();

  const usable = $derived(!!judge && !judge.outdated);
  let include = $state(false);
</script>

<Modal title={t('leet.export')} width={460} {onclose}>
  <p class="message">
    {t('leet.exportPreview', String(examples.length), examples.length ? examples.join(', ') : t('leet.noExamples'))}
  </p>
  <label class="row">
    <input type="checkbox" disabled={!usable} bind:checked={include} />
    {judge ? t('export.judge', String(judge.cases)) : t('export.judgeNone')}
  </label>
  {#if judge?.outdated}
    <p class="small muted">{t('export.judgeOutdated')}</p>
  {:else if judge}
    <p class="small muted">{t('export.judgeHint')}</p>
  {/if}
  {#snippet footer()}
    <button class="btn" data-autofocus onclick={onclose}>{t('action.cancel')}</button>
    <button class="btn primary" onclick={() => onexport(include)}>{t('leet.export')}</button>
  {/snippet}
</Modal>

<style>
  .message {
    white-space: pre-line;
  }
</style>
