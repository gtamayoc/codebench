import { getCurrentWindow } from '@tauri-apps/api/window';

export const minimize = () => getCurrentWindow().minimize();
export const toggleMaximize = () => getCurrentWindow().toggleMaximize();
export const close = () => getCurrentWindow().close();

/** Lo que hay que hacer antes de cerrar (guardar, preguntar). Devolver `false` cancela el cierre. */
type Guard = () => Promise<boolean>;

const guards = new Set<Guard>();

export function onBeforeClose(guard: Guard): () => void {
  guards.add(guard);
  return () => guards.delete(guard);
}

export async function runCloseGuards(): Promise<boolean> {
  for (const guard of guards) {
    if (!(await guard())) return false;
  }
  return true;
}

export async function watchClose(): Promise<void> {
  await getCurrentWindow().onCloseRequested(async (event) => {
    if (!(await runCloseGuards())) event.preventDefault();
  });
}
