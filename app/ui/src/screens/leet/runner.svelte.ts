import { Channel } from '@tauri-apps/api/core';
import type { RunState } from '../../components/RunIndicator.svelte';
import { t } from '../../lib/i18n';
import { call } from '../../lib/ipc';
import type {
  CaseResult,
  CaseStatus,
  CasesReport,
  Diagnostic,
  Session,
  Submission,
  TestCase,
  TestEvent,
  Verdict,
} from '../../lib/leet';

/** Lo que puede estar en marcha: solo una cosa a la vez. */
export type Mode = 'run' | 'submit' | 'main' | 'generate';

/** Un caso propio tal como se ejecutó: editarlo después no cambia lo que se enseña. */
export interface RanCase {
  test: TestCase;
  result?: CaseResult;
  /** La respuesta de la referencia, si el caso no tenía esperado. */
  reference?: string;
}

export interface RunOutcome {
  kind: 'run';
  cases: RanCase[];
  /** El caso que se está probando. */
  current: number;
  compileOutput: string | null;
  stopped: boolean;
  stale: boolean;
}

export interface SubmitOutcome {
  kind: 'submit';
  result: Submission | null;
  progress: { done: number; total: number } | null;
  stopped: boolean;
  stale: boolean;
}

export type Outcome = RunOutcome | SubmitOutcome;

/** Lo que el ejecutor necesita de la pantalla. */
export interface Host {
  session: () => Session;
  /** La sesión, con el código del editor, como la recibe el núcleo. */
  json: () => string;
  code: () => string;
  showErrors: (errors: Diagnostic[]) => void;
}

export type Mark = CaseStatus | 'NONE' | 'RUNNING';

/** Sin esperado no hay con qué comparar: no es un acierto ni un fallo. */
export function markOf(ran: RanCase): Mark {
  const status = ran.result?.status;
  if (!status) return 'NONE';
  const judged = ran.test.hasExpected || ran.reference !== undefined;
  return status === 'FAILED' && !judged ? 'NONE' : status;
}

export function tally(cases: RanCase[]): { passed: number; total: number; failed: boolean } {
  const judged = cases.filter((c) => c.test.hasExpected || c.reference !== undefined);
  const marks = cases.map(markOf);
  return {
    passed: marks.filter((mark) => mark === 'PASSED').length,
    total: judged.length,
    failed: marks.some((mark) => mark !== 'PASSED' && mark !== 'NONE'),
  };
}

/** Un límite superado es un aviso; el resto de fallos, un error. */
export const toneOf = (verdict: Verdict): 'ok' | 'warning' | 'error' =>
  verdict === 'ACCEPTED' ? 'ok' : verdict === 'TIME_LIMIT' || verdict === 'MEMORY_LIMIT' ? 'warning' : 'error';

/** Ejecuta los casos propios y envía la solución. */
export class Runner {
  mode = $state<Mode | null>(null);
  stopping = $state(false);
  state = $state<RunState>('idle');
  text = $state('');
  outcome = $state<Outcome | null>(null);
  compiled = $state<{ state: 'idle' | 'ok' | 'error'; text: string; errors: Diagnostic[] }>({
    state: 'idle',
    text: '',
    errors: [],
  });
  /** Casos editados desde la última ejecución: su marca ya no vale. */
  private edited = $state<string[]>([]);
  private startedAt = 0;

  constructor(private host: Host) {
    this.reset();
  }

  get running(): boolean {
    return this.mode !== null;
  }

  /** El segundo clic de un doble clic no detiene lo que acaba de empezar. */
  get justStarted(): boolean {
    return performance.now() - this.startedAt < 400;
  }

  readonly marks = $derived.by(() => {
    const marks: Record<string, Mark> = {};
    const outcome = this.outcome;
    if (outcome?.kind !== 'run' || outcome.stale) return marks;
    outcome.cases.forEach((ran, index) => {
      if (this.edited.includes(ran.test.id)) return;
      const running = this.mode === 'run' && index === outcome.current && !ran.result;
      marks[ran.test.id] = running ? 'RUNNING' : markOf(ran);
    });
    return marks;
  });

  begin(mode: Mode, text: string) {
    this.mode = mode;
    this.stopping = false;
    this.startedAt = performance.now();
    this.state = 'working';
    this.text = text;
  }

  end(state: RunState, text: string) {
    this.mode = null;
    this.stopping = false;
    this.state = state;
    this.text = text;
  }

  stop() {
    if (!this.mode || this.stopping) return;
    this.stopping = true;
    this.text = t('status.stopping');
    call('stop_run');
  }

  reset() {
    this.outcome = null;
    this.edited = [];
    this.state = 'idle';
    this.text = t('status.ready');
    this.notCompiled();
  }

  notCompiled() {
    this.compiled = { state: 'idle', text: t('editor.notCompiled'), errors: [] };
  }

  /** El código cambió: lo que se ve es de la versión anterior. */
  codeChanged() {
    if (this.outcome) this.outcome.stale = true;
    this.notCompiled();
  }

  caseChanged(id: string) {
    if (!this.edited.includes(id)) this.edited.push(id);
  }

  /** Lo que dice el compilador solo vale si el código no ha cambiado mientras tanto. */
  compiledWith(source: string, ok: boolean, text: string, errors: Diagnostic[]) {
    if (source !== this.host.code()) {
      if (this.outcome) this.outcome.stale = true;
      return;
    }
    this.host.showErrors(errors);
    this.compiled = { state: ok ? 'ok' : 'error', text, errors };
  }

  /** Ejecuta los casos propios de `ids`. */
  async run(ids: string[]): Promise<void> {
    if (this.mode) return;
    const chosen = this.host.session().cases.filter((test) => ids.includes(test.id));
    const source = this.host.code();
    this.host.showErrors([]);
    this.edited = [];
    this.outcome = {
      kind: 'run',
      cases: chosen.map((test) => ({ test: $state.snapshot(test) as TestCase })),
      current: -1,
      compileOutput: null,
      stopped: false,
      stale: false,
    };
    const outcome = this.outcome as RunOutcome;
    this.begin('run', t('status.compilingOnly'));
    const onEvent = new Channel<TestEvent>();
    onEvent.onmessage = (event) => {
      if (this.outcome !== outcome || this.mode !== 'run' || this.stopping) return;
      if (event.kind === 'started') {
        outcome.current = event.index;
        this.text = t('status.testingCase', String(event.index + 1), String(ids.length));
      } else {
        outcome.cases[event.result.index].result = event.result;
      }
    };
    try {
      const report = await call<CasesReport>('run_cases', { session: this.host.json(), ids, onEvent });
      if (this.stopping) {
        outcome.stopped = true;
        this.end('warning', t('status.stopped'));
        return;
      }
      if (!report.compiled) {
        outcome.compileOutput = report.compileOutput;
        this.compiledWith(source, false, t('status.compileError'), report.diagnostics);
        this.end('error', t('status.compileError'));
        return;
      }
      // Los resultados de la respuesta son los mismos que los avisos, por si alguno llegara tarde.
      for (const result of report.results) outcome.cases[result.index].result = result;
      for (const [index, answer] of Object.entries(report.references)) {
        outcome.cases[Number(index)].reference = answer;
      }
      this.compiledWith(source, true, t('editor.compiled'), []);
      const { failed, total } = tally(outcome.cases);
      if (failed) this.end('error', t('status.testsFailed'));
      else this.end(total ? 'ok' : 'idle', t(total ? 'result.passed' : 'status.finished'));
    } catch (error) {
      this.outcome = null;
      this.end('error', t('status.internalError'));
      throw error;
    }
  }

  /** Prueba la solución con los casos juez. Lanza el problema si no se puede enviar. */
  async submit(): Promise<void> {
    if (this.mode) return;
    const source = this.host.code();
    const before = this.outcome;
    this.host.showErrors([]);
    this.outcome = { kind: 'submit', result: null, progress: null, stopped: false, stale: false };
    const outcome = this.outcome as SubmitOutcome;
    this.begin('submit', t('status.compilingOnly'));
    const onEvent = new Channel<{ done: number; total: number }>();
    onEvent.onmessage = (progress) => {
      if (this.outcome !== outcome || this.mode !== 'submit' || this.stopping) return;
      outcome.progress = progress;
      this.text = t('judge.progress', String(progress.done), String(progress.total));
    };
    try {
      const result = await call<Submission>('submit_solution', { session: this.host.json(), onEvent });
      if (this.stopping || result.verdict === 'STOPPED') {
        outcome.stopped = true;
        this.end('warning', t('status.stopped'));
        return;
      }
      outcome.result = result;
      const failed = result.verdict === 'COMPILE_ERROR';
      this.compiledWith(source, !failed, t(failed ? 'status.compileError' : 'editor.compiled'), result.diagnostics);
      this.end(toneOf(result.verdict), t(`verdict.${result.verdict}`));
    } catch (error) {
      this.outcome = before;
      this.end('idle', t('status.ready'));
      throw error;
    }
  }
}
