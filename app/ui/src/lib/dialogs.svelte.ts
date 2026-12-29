/** Preguntas cortas: pedir un nombre o confirmar una acción. */
export interface Question {
  kind: 'ask';
  title: string;
  label: string;
  initial: string;
  okText: string;
  /** El problema del valor, o `null` si es válido. */
  validate: (value: string) => string | null | Promise<string | null>;
  done: (answer: string | null) => void;
}

export interface Confirmation {
  kind: 'confirm';
  title: string;
  message: string;
  /** Código que hay que ver antes de aceptar. */
  code?: string;
  okText: string;
  done: (accepted: boolean) => void;
}

export const dialogs = $state<{ open: (Question | Confirmation)[] }>({ open: [] });

export function ask(options: Omit<Question, 'kind' | 'done' | 'initial'> & { initial?: string }) {
  return new Promise<string | null>((done) => {
    dialogs.open.push({ initial: '', ...options, kind: 'ask', done });
  });
}

export function confirm(options: Omit<Confirmation, 'kind' | 'done'>) {
  return new Promise<boolean>((done) => {
    dialogs.open.push({ ...options, kind: 'confirm', done });
  });
}
