/** Tipos del modo Leet, con los mismos nombres que `sessions/<id>.json` y los resultados del núcleo. */
export interface Version {
  name: string;
  savedAt: number;
  code: string;
}

export interface Signature {
  names: string[];
  types: string[];
  returns: string;
  observedArgument: number;
}

export interface TestCase {
  id: string;
  name: string;
  input: string;
  expected: string;
  example: boolean;
  data: boolean;
  hasExpected: boolean;
  language: string;
  provenance: string;
}

export interface Session {
  id: string;
  name: string;
  method: string;
  code: string;
  createdAt: number;
  updatedAt: number;
  language: string;
  jdkHome: string | null;
  statement: string;
  constraints: string;
  origin: string;
  signature?: Signature;
  notes: string;
  cases: TestCase[];
  versions: Version[];
}

export interface Summary {
  id: string;
  name: string;
  updatedAt: number;
  cases: number;
  versions: number;
  origin: string;
}

export interface Metrics {
  elapsedNanos: number;
  threadCpuNanos: number;
  processCpuNanos: number;
  heapUsedBytes: number;
  heapMaxBytes: number;
  jvmUsedBytes: number;
}

export type Status = 'OK' | 'COMPILE_ERROR' | 'RUNTIME_ERROR' | 'TIMEOUT' | 'STOPPED' | 'INTERNAL_ERROR';

export interface Diagnostic {
  line: number;
  message: string;
}

export interface Execution {
  status: Status;
  compileOutput: string;
  diagnostics: Diagnostic[];
  stdout: string;
  stderr: string;
  exitCode: number;
  compileNanos: number;
  runNanos: number;
  jvmNanos: number;
  message: string;
  metrics: Metrics;
}

export type CaseStatus = 'PASSED' | 'FAILED' | 'ERROR' | 'TIMEOUT';

export interface CaseResult {
  index: number;
  status: CaseStatus;
  actual: string;
  runNanos: number;
  heapUsedBytes: number;
  message: string;
  /** Lo que imprimió la solución. */
  stdout: string;
}

export interface TestReport {
  compiled: boolean;
  compileOutput: string;
  diagnostics: Diagnostic[];
  results: CaseResult[];
}

/** Con lo que respondió la referencia en los casos sin esperado, por posición. */
export interface CasesReport extends TestReport {
  references: Record<string, string>;
}

export type TestEvent = { kind: 'started'; index: number } | { kind: 'finished'; result: CaseResult };

export interface Range {
  min: number;
  max: number;
}

/** Límites de un parámetro; solo tiene los campos que aplican a su tipo. */
export interface Limits {
  name: string;
  kind: string;
  size?: Range;
  value?: Range;
  length?: Range;
  alphabet?: string;
  sorted: boolean;
  unique: boolean;
  /** Campos que no salieron de las restricciones. */
  unconfirmed: string[];
}

export interface Reference {
  language: string;
  code: string;
}

/** Lo que se sabe de los casos juez sin cargarlos: pueden pesar decenas de MB. */
export interface JudgeInfo {
  cases: number;
  timingOnly: number;
  timeLimitMs: number;
  seed: number;
  reference: Reference | null;
  outdated: boolean;
}

export type BuildReply =
  | {
      kind: 'built';
      cases: number;
      timingOnly: number;
      requested: number;
      discarded: number;
      reduced: boolean;
      lowCoverage: boolean;
    }
  | { kind: 'failed'; message: string; detail: string }
  | { kind: 'stopped' };

export type Verdict =
  | 'ACCEPTED'
  | 'WRONG_ANSWER'
  | 'TIME_LIMIT'
  | 'MEMORY_LIMIT'
  | 'RUNTIME_ERROR'
  | 'COMPILE_ERROR'
  | 'STOPPED'
  | 'INTERNAL_ERROR';

export interface FailedCase {
  index: number;
  input: string;
  expected: string | null;
  actual: string | null;
}

export interface Submission {
  verdict: Verdict;
  passed: number;
  total: number;
  timingOnly: number;
  timeLimitMs: number;
  slowestNanos: number;
  totalNanos: number;
  compileNanos: number;
  heapUsedBytes: number;
  failed: FailedCase | null;
  message: string;
  diagnostics: Diagnostic[];
  launches: number;
}

/** Un envío guardado. */
export interface Entry {
  at: number;
  language: string;
  verdict: Verdict;
  passed: number;
  total: number;
  slowestNanos: number;
  heapUsedBytes: number;
  code: string;
}

export const fileName = (language: string): string => (language === 'KOTLIN' ? 'Solution.kt' : 'Solution.java');

/** La entrada a partir del campo de cada parámetro; los vacíos se omiten. */
export const inputOf = (fields: [string, string][]): string =>
  fields
    .filter(([, value]) => value.trim())
    .map(([name, value]) => `${name} = ${value.trim()}`)
    .join(', ');

/** La firma como se escribe en la ficha. */
export function signatureText(signature: Signature | undefined): string {
  if (!signature) return '';
  const lines = signature.names.map((name, i) => `${name}: ${signature.types[i]}`);
  lines.push(`-> ${signature.returns}`);
  if (signature.observedArgument >= 0) lines.push(`observe ${signature.names[signature.observedArgument]}`);
  return lines.join('\n');
}

/** `dd/MM/yyyy HH:mm` */
export function formatDate(millis: number): string {
  const date = new Date(millis);
  const two = (value: number) => String(value).padStart(2, '0');
  return `${two(date.getDate())}/${two(date.getMonth() + 1)}/${date.getFullYear()} ${two(date.getHours())}:${two(date.getMinutes())}`;
}

export function newCase(name: string, input = '', expected = ''): TestCase {
  return {
    id: crypto.randomUUID(),
    name,
    input,
    expected,
    example: false,
    data: false,
    hasExpected: true,
    language: 'JAVA',
    provenance: '',
  };
}
