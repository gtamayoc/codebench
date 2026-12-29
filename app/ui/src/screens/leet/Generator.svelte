<script lang="ts" module>
  export interface GeneratorSettings {
    seed: number;
    count: number;
    minSize: number;
    maxSize: number;
    minValue: number;
    maxValue: number;
    kinds: string[];
  }

  export const randomSeed = () => 1 + Math.floor(Math.random() * 999_999);
</script>

<script lang="ts">
  import Modal from '../../components/Modal.svelte';
  import { t } from '../../lib/i18n';
  import { call, failure } from '../../lib/ipc';

  let {
    references,
    session,
    ongenerate,
    onclose,
  }: {
    references: { name: string; code: string }[];
    session: string;
    ongenerate: (settings: GeneratorSettings, reference: { name: string; code: string }) => void;
    onclose: () => void;
  } = $props();

  const KINDS = ['random', 'sorted', 'reversed', 'repeated', 'signs', 'extreme'];

  let seed = $state(String(randomSeed()));
  let count = $state(6);
  let minSize = $state(2);
  let maxSize = $state(20);
  let minValue = $state(-1_000_000);
  let maxValue = $state(1_000_000);
  let kinds = $state(KINDS.map(() => true));
  let reference = $state(0);
  let error = $state('');

  async function generate() {
    const value = Number(seed.trim());
    if (!/^-?\d+$/.test(seed.trim()) || !Number.isSafeInteger(value)) {
      error = t('gen.error.seed');
      return;
    }
    const settings: GeneratorSettings = {
      seed: value,
      count,
      minSize,
      maxSize,
      minValue,
      maxValue,
      kinds: KINDS.filter((_, index) => kinds[index]).map((kind) => kind.toUpperCase()),
    };
    // Los campos vacíos o fuera de los límites de un `int` no llegan al núcleo.
    const whole = (n: number) => Number.isInteger(n) && Math.abs(n) <= 2_147_483_647;
    try {
      const bad = !whole(count)
        ? 'gen.error.count'
        : !whole(minSize) || !whole(maxSize)
          ? 'gen.error.size'
          : !whole(minValue) || !whole(maxValue)
            ? 'gen.error.value'
            : await call<string | null>('check_generator', { session, settings });
      if (bad) error = t(bad);
      else ongenerate(settings, references[reference]);
    } catch (problem) {
      error = failure(problem);
    }
  }
</script>

<Modal title={t('gen.title')} width={500} {onclose}>
  <form
    id="generator"
    onsubmit={(event) => {
      event.preventDefault();
      generate();
    }}
  >
    <label for="seed">{t('gen.seed')}</label>
    <span class="row">
      <input id="seed" type="text" class="mono spacer" data-autofocus bind:value={seed} />
      <button class="btn small" type="button" onclick={() => (seed = String(randomSeed()))}>{t('gen.newSeed')}</button>
    </span>
    <label for="count">{t('gen.count')}</label>
    <span><input id="count" type="number" min="1" max="50" bind:value={count} /></span>
    <span>{t('gen.size')}</span>
    <span class="row">
      <label>{t('gen.min')} <input type="number" min="1" max="1000" bind:value={minSize} /></label>
      <label>{t('gen.max')} <input type="number" min="1" max="1000" bind:value={maxSize} /></label>
    </span>
    <span>{t('gen.value')}</span>
    <span class="row">
      <label>{t('gen.min')} <input type="number" bind:value={minValue} /></label>
      <label>{t('gen.max')} <input type="number" bind:value={maxValue} /></label>
    </span>
    <span>{t('gen.kinds')}</span>
    <span class="kinds">
      {#each KINDS as kind, index (kind)}
        <label><input type="checkbox" bind:checked={kinds[index]} /> {t(`gen.kind.${kind}`)}</label>
      {/each}
    </span>
    <label for="reference">{t('gen.reference')}</label>
    <span>
      <select id="reference" bind:value={reference}>
        {#each references as candidate, index (index)}
          <option value={index}>{candidate.name}</option>
        {/each}
      </select>
      <span class="small muted hint">{t('gen.referenceHint')}</span>
    </span>
  </form>
  <p class="small error-text" role="alert">{error}</p>
  {#snippet footer()}
    <button class="btn" onclick={onclose}>{t('action.cancel')}</button>
    <span class="spacer"></span>
    <button class="btn primary" type="submit" form="generator">{t('action.generate')}</button>
  {/snippet}
</Modal>

<style>
  form {
    display: grid;
    grid-template-columns: max-content 1fr;
    align-items: center;
    gap: 10px 14px;
    font-size: 12px;
  }

  input[type='number'] {
    width: 110px;
  }

  .kinds {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 6px 14px;
  }

  .hint {
    display: block;
    margin-top: 4px;
  }

  select {
    min-width: 200px;
  }
</style>
