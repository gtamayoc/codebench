<script lang="ts">
  import Modal from '../../components/Modal.svelte';
  import { confirm } from '../../lib/dialogs.svelte';
  import { t } from '../../lib/i18n';
  import { call, failure } from '../../lib/ipc';
  import { formatDate, type JudgeInfo, type Session, type Summary } from '../../lib/leet';
  import ProblemPanel from './ProblemPanel.svelte';

  let { oncreate, oncancel }: { oncreate: (session: Session) => void; oncancel: () => void } = $props();

  let draft = $state<Session>();
  let link = $state('');
  let status = $state(' ');
  let loading = $state(false);
  let failed = $state(false);
  let creating = $state(false);
  /** Prácticas ya guardadas del mismo enlace de LeetCode, a la espera de qué hacer. */
  let existing = $state<{ origin: string; title: string; saved: Summary[] } | null>(null);
  /** Los casos juez que trae la ficha. */
  let judge = $state<JudgeInfo | null>(null);
  let picked = $state('');
  let panel = $state<ProblemPanel>();
  /** Cada cambio de ficha o cancelación deja sin efecto la descarga anterior. */
  let revision = 0;

  const missing = $derived.by(() => {
    if (!draft) return '';
    const gaps = [
      !draft.statement.trim() && t('leet.missingStatement'),
      !draft.signature && t('leet.missingSignature'),
      !draft.cases.length && t('leet.missingExamples'),
    ].filter(Boolean);
    return gaps.length ? t('leet.missing', gaps.join(', ')) : '';
  });

  async function lookForJudge(json: string) {
    const owner = draft;
    judge = null;
    try {
      const found = await call<JudgeInfo | null>('judge_info', { session: json });
      if (owner === draft) judge = found;
    } catch (error) {
      if (owner === draft) status = failure(error);
    }
  }

  function replace(json: string) {
    const origin = draft?.origin ?? '';
    const next: Session = JSON.parse(json);
    next.origin ||= origin;
    revision++;
    draft = next;
    status = t('leet.review');
    void lookForJudge(json);
  }

  async function start(sample: boolean) {
    const json = await call<string>('new_session', { sample });
    draft = JSON.parse(json);
    void lookForJudge(json);
    revision++;
    status = sample ? t('leet.review') : ' ';
  }

  start(false);

  /** Un ejemplo que no es un dato se compila al ejecutar los casos: de una ficha ajena, solo si se acepta. */
  async function trusted(json: string) {
    const code = (JSON.parse(json) as Session).cases.filter((example) => !example.data);
    if (!code.length) return true;
    return confirm({
      title: t('leet.codeTitle'),
      message: t('leet.codeMessage'),
      code: code.map(({ name, input }) => `${name}:\n${input}`).join('\n\n'),
      okText: t('leet.codeAccept'),
    });
  }

  async function openFile() {
    try {
      const json = await call<string | null>('import_problem');
      if (!json) return;
      if (await trusted(json)) replace(json);
      else status = t('leet.fetchCancelled');
    } catch (error) {
      status = failure(error);
    }
  }

  async function paste() {
    const text = await call<string | null>('read_clipboard');
    if (!draft) return;
    if (!text?.trim()) {
      status = t('leet.pasteEmpty');
      return;
    }
    cancelDownload();
    draft.statement = draft.statement.trim() ? `${draft.statement}\n\n${text}` : text;
    status = t('leet.review');
  }

  function cancelDownload() {
    revision++;
    if (loading) status = t('leet.fetchCancelled');
    loading = false;
  }

  async function load() {
    const url = link.trim();
    if (!/^https:\/\/[^/@\s]+(\/\S*)?$/i.test(url)) {
      status = t('leet.fetchInvalidUrl');
      return;
    }
    cancelDownload();
    failed = false;
    try {
      // Un enlace de leetcode.com no hace ninguna petición.
      const known = await call<typeof existing>('leetcode_link', { url });
      if (known) {
        if (known.saved.length) {
          existing = known;
          picked = known.saved[0].id;
        } else {
          practice(known);
        }
        return;
      }
    } catch (error) {
      status = failure(error);
      return;
    }
    const mine = revision;
    loading = true;
    status = t('leet.loading');
    try {
      const json = await call<string>('fetch_problem', { url });
      if (mine !== revision) return;
      replace(json);
    } catch (error) {
      if (mine !== revision) return;
      failed = true;
      status = `${failure(error)} ${t('leet.retry')}`;
    }
    loading = false;
  }

  function practice(known: { origin: string; title: string }) {
    if (!draft) return;
    existing = null;
    draft.origin = known.origin;
    const guessed = !draft.name.trim();
    if (guessed) draft.name = known.title;
    revision++;
    status = `${guessed ? `${t('leet.titleGuessed')} ` : ''}${draft.statement.trim() ? '' : t('leet.pasteStatement')}`;
  }

  async function resume() {
    oncreate(JSON.parse(await call<string>('open_session', { id: picked })));
  }

  async function create() {
    if (!draft || creating) return;
    creating = true;
    try {
      await panel!.validate();
      draft.updatedAt = await call<number>('save_session', { session: JSON.stringify(draft) });
      oncreate($state.snapshot(draft) as Session);
    } catch (error) {
      status = failure(error);
    }
    creating = false;
  }

  function openOriginal() {
    call('open_url', { url: draft!.origin }).catch((error) => (status = failure(error)));
  }

  function close() {
    cancelDownload();
    oncancel();
  }
</script>

<Modal title={t('leet.new')} width={780} height={520} onclose={close}>
  <div class="row sources">
    <button class="btn small" data-autofocus onclick={() => start(false)}>{t('leet.blank')}</button>
    <button class="btn small" onclick={() => start(true)}>{t('leet.sample')}</button>
    <button class="btn small" onclick={openFile}>{t('leet.file')}</button>
    <button class="btn small" onclick={paste}>{t('leet.paste')}</button>
  </div>
  <form
    class="row"
    onsubmit={(event) => {
      event.preventDefault();
      load();
    }}
  >
    <input type="text" class="spacer" aria-label={t('leet.origin')} placeholder="https://" bind:value={link} />
    <button class="btn small" type="submit">{t('leet.url')}</button>
    <button class="btn small" type="button" disabled={!loading} onclick={cancelDownload}>{t('action.stop')}</button>
    <button class="btn small" type="button" disabled={!failed} onclick={load}>{t('leet.retryButton')}</button>
  </form>
  {#if draft}
    <!-- Lo escrito mientras se descarga manda: la ficha que llegue después se descarta. -->
    <ProblemPanel bind:this={panel} session={draft} onchange={cancelDownload} />
  {/if}
  <p class="small" role="status">{status}</p>
  <p class="small muted">{[judge && t('leet.includesJudge', String(judge.cases)), missing].filter(Boolean).join(' · ')}</p>
  {#snippet footer()}
    <button class="btn" disabled={!draft?.origin} onclick={openOriginal}>{t('leet.openOriginal')}</button>
    <span class="spacer"></span>
    <button class="btn" onclick={close}>{t('action.cancel')}</button>
    <button class="btn primary" disabled={!draft || creating} onclick={create}>{t('leet.create')}</button>
  {/snippet}
</Modal>

{#if existing}
  <Modal title={t('leet.existing')} width={440} onclose={() => (existing = null)}>
    <select size={Math.min(6, Math.max(2, existing.saved.length))} bind:value={picked} aria-label={t('leet.existing')}>
      {#each existing.saved as session (session.id)}
        <option value={session.id}>{session.name} · {formatDate(session.updatedAt)}</option>
      {/each}
    </select>
    {#snippet footer()}
      <button class="btn" onclick={() => (existing = null)}>{t('action.cancel')}</button>
      <button class="btn" onclick={() => practice(existing!)}>{t('leet.newPractice')}</button>
      <button class="btn primary" data-autofocus onclick={resume}>{t('leet.resume')}</button>
    {/snippet}
  </Modal>
{/if}

<style>
  .sources {
    flex-wrap: wrap;
  }

  form input {
    min-width: 0;
  }

  p {
    min-height: 1em;
  }
</style>
