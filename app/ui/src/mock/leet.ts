import type { handlers } from './handlers';
import type { Session } from '../lib/leet';

const CODE = `import java.util.*;

public class Solution {
    public int[] twoSum(int[] nums, int target) {
        Map<Integer, Integer> seen = new HashMap<>();
        for (int i = 0; i < nums.length; i++) {
            Integer other = seen.get(target - nums[i]);
            if (other != null) return new int[]{other, i};
            seen.put(nums[i], i);
        }
        return new int[0];
    }

    public static void main(String[] args) {
        System.out.println(Arrays.toString(new Solution().twoSum(new int[]{2, 7}, 9)));
    }
}
`;

const testCase = (id: string, name: string, input: string, expected: string, example: boolean) => ({
  id,
  name,
  input,
  expected,
  example,
  data: true,
  hasExpected: true,
  language: 'JAVA',
  provenance: '',
});

export const SESSION: Session = {
  id: 'demo',
  name: 'two sum',
  method: 'twoSum',
  code: CODE,
  createdAt: new Date(2026, 10, 20, 9, 0).getTime(),
  updatedAt: new Date(2026, 10, 26, 16, 5).getTime(),
  language: 'JAVA',
  jdkHome: null,
  statement: 'Devuelve los **índices** de los dos números que suman `target`.\n',
  constraints: '2 <= nums.length',
  origin: 'https://leetcode.com/problems/two-sum/',
  signature: { names: ['nums', 'target'], types: ['int[]', 'int'], returns: 'int[]', observedArgument: -1 },
  notes: '',
  cases: [
    testCase('c1', 'Ejemplo 1', 'nums = [2,7,11,15], target = 9', '[0,1]', true),
    testCase('c2', 'Ejemplo 2', 'nums = [3,2,4], target = 6', '[1,2]', true),
    testCase('c3', 'Repetidos', 'nums = [3,3], target = 6', '[0,1]', false),
  ],
  versions: [{ name: 'v1', savedAt: new Date(2026, 10, 25, 11, 30).getTime(), code: CODE }],
};

const passed = (index: number, actual: string, ok: boolean) => ({
  index,
  status: ok ? 'PASSED' : 'FAILED',
  actual,
  runNanos: 1_250_000,
  heapUsedBytes: 4_194_304,
  message: '',
  stdout: index === 2 ? 'nums=[3, 3]\n' : '',
});

const send = (channel: unknown, message: unknown) => (channel as { onmessage: (m: unknown) => void }).onmessage(message);

export const leetHandlers: typeof handlers = {
  // `?sessions` enseña el diálogo de sesiones en vez de reabrir la última.
  leet_start: (_, query) => (query.has('sessions') || query.has('empty') ? null : JSON.stringify(SESSION)),
  list_sessions: (_, query) =>
    query.has('empty')
      ? []
      : [{ id: SESSION.id, name: SESSION.name, updatedAt: SESSION.updatedAt, cases: 3, versions: 1, origin: SESSION.origin }],
  open_session: () => JSON.stringify(SESSION),
  new_session: (args) =>
    JSON.stringify(
      args.sample
        ? { ...SESSION, id: 'nueva', name: 'Ejemplo', versions: [] }
        : { ...SESSION, id: 'nueva', name: '', statement: '', constraints: '', origin: '', signature: undefined, cases: [] },
    ),
  save_session: () => Date.now(),
  toolchains: () => [{ home: 'C:\\Java\\jdk-21', label: 'Java 21.0.4  ·  jdk-21' }],
  kotlin_ready: () => true,
  parse_signature: () => JSON.stringify(SESSION.signature),
  render_markdown: () => '<p>Devuelve los <b>índices</b> de los dos números que suman <code>target</code>.</p>',
  export_problem: () => true,
  input_fields: (args) =>
    [...String(args.input).matchAll(/(\w+) = (\[[^\]]*\]|[^,]+)/g)].map((match) => [match[1], match[2]]),
  check_cases: () => [],
  check_generator: (_, query) => (query.has('nosignature') ? 'gen.unsupported' : null),
  run_cases: (args) => {
    send(args.onEvent, { kind: 'started', index: 0 });
    const known = [passed(0, '[0,1]', true), passed(1, '[1,2]', true), passed(2, '[0,0]', false)];
    // Los resultados se numeran según los casos pedidos.
    const results = (args.ids as string[]).map((id, index) => ({
      ...(known[SESSION.cases.findIndex((c) => c.id === id)] ?? known[0]),
      index,
    }));
    for (const result of results) send(args.onEvent, { kind: 'finished', result });
    return { compiled: true, compileOutput: '', diagnostics: [], results, references: {} };
  },
  // `?judge=none` y `?judge=outdated` cambian lo preparado; `?nosignature` quita la firma.
  judge_info: (args, query) =>
    query.get('judge') === 'none' || JSON.parse(String(args.session)).id === 'nueva'
      ? null
      : {
          cases: 145,
          timingOnly: 3,
          timeLimitMs: 2000,
          seed: 7,
          reference: { language: 'JAVA', code: CODE },
          outdated: query.get('judge') === 'outdated',
        },
  judge_limits: (_, query) => {
    if (query.has('nosignature')) throw { key: 'judge.noSignature', arg: '' };
    const flags = { sorted: false, unique: false };
    return [
      { name: 'nums', kind: 'int[]', size: { min: 2, max: 10_000 }, value: { min: -1000, max: 1000 }, ...flags, unconfirmed: ['value'] },
      { name: 'target', kind: 'int', value: { min: -1000, max: 1000 }, ...flags, unconfirmed: [] },
    ];
  },
  // `?verdict=WRONG_ANSWER` y los demás veredictos.
  submit_solution: (args, query) => {
    if (query.has('judge')) throw { key: query.get('judge') === 'none' ? 'judge.missing' : 'judge.outdated', arg: '' };
    send(args.onEvent, { done: 40, total: 145 });
    const verdict = query.get('verdict') ?? 'ACCEPTED';
    const accepted = verdict === 'ACCEPTED';
    return {
      verdict,
      passed: accepted ? 145 : 87,
      total: 145,
      timingOnly: 3,
      timeLimitMs: 2000,
      slowestNanos: 12_400_000,
      totalNanos: 96_000_000,
      compileNanos: 812_000_000,
      heapUsedBytes: 9_437_184,
      failed: accepted
        ? null
        : { index: 87, input: 'nums = [-3,4,3,90], target = 0', expected: '[0,2]', actual: verdict === 'WRONG_ANSWER' ? '[0,1]' : null },
      message: verdict === 'RUNTIME_ERROR' ? 'java.lang.ArrayIndexOutOfBoundsException: Index 4 out of bounds for length 4' : '',
      diagnostics: [],
      launches: 1,
    };
  },
  list_submissions: (_, query) =>
    query.has('nosubmissions')
      ? []
      : (['ACCEPTED', 'TIME_LIMIT', 'WRONG_ANSWER', 'COMPILE_ERROR'] as const).map((verdict, index) => ({
          at: new Date(2026, 10, 26 - index, 16, 5).getTime(),
          language: index === 2 ? 'KOTLIN' : 'JAVA',
          verdict,
          passed: index ? (index === 3 ? 0 : 87) : 145,
          total: 145,
          slowestNanos: 12_400_000,
          heapUsedBytes: 9_437_184,
          code: index === 2 ? 'class Solution { /* kotlin */ }\n' : `${CODE}// envío ${index}\n`,
        })),
  build_judge: (args) => {
    send(args.onEvent, { done: 40, total: 145 });
    return { kind: 'built', cases: 145, timingOnly: 3, requested: 145, discarded: 12, reduced: false, lowCoverage: false };
  },
  run_solution: () => ({
    status: 'OK',
    compileOutput: '',
    diagnostics: [],
    stdout: '[0, 1]\n',
    stderr: 'Aviso de prueba por stderr\n',
    exitCode: 0,
    compileNanos: 812_000_000,
    runNanos: 1_900_000,
    jvmNanos: 64_000_000,
    message: 'Ejecución correcta',
    metrics: {
      elapsedNanos: 1_900_000,
      threadCpuNanos: 1_500_000,
      processCpuNanos: 31_000_000,
      heapUsedBytes: 4_194_304,
      heapMaxBytes: 268_435_456,
      jvmUsedBytes: 12_582_912,
    },
  }),
  compare_versions: () => {
    const summary = (median: number) => ({ median, min: median - 0.2, max: median + 0.4, stddev: 0.18 });
    const row = (name: string, median: number, memory: number) => ({
      name,
      compiled: true,
      message: '',
      runtimeMs: summary(median),
      memoryMb: summary(memory),
      passed: 3,
      total: 3,
    });
    return { rows: [row('Editor actual', 1.21, 4.1), row('v1', 2.84, 4.12)], verdicts: ['Más rápida', ''], stopped: false };
  },
};
