/** `ctrl+shift+n`, `f2`, `delete`… a partir de un evento de teclado. */
export function chord(event: KeyboardEvent): string {
  const key = event.key === ' ' ? 'space' : event.key.toLowerCase();
  const parts: string[] = [];
  if (event.ctrlKey || event.metaKey) parts.push('ctrl');
  if (event.altKey) parts.push('alt');
  if (event.shiftKey) parts.push('shift');
  parts.push(key);
  return parts.join('+');
}

/** Atajos del navegador embebido que no tienen sentido en la app (recargar, imprimir, descargas…). */
const BROWSER = new Set([
  'f3',
  'f5',
  'f7',
  'ctrl+r',
  'ctrl+shift+r',
  'ctrl+p',
  'ctrl+g',
  'ctrl+shift+g',
  'ctrl+f',
  'ctrl+j',
  'ctrl+o',
  'ctrl+u',
  'ctrl+s',
]);

export function suppressBrowserDefaults(target: Window = window): void {
  target.addEventListener('keydown', (event) => {
    if (BROWSER.has(chord(event))) event.preventDefault();
  });
  target.addEventListener('contextmenu', (event) => {
    // En los campos de texto el menú de copiar y pegar sí es útil.
    const element = event.target as HTMLElement;
    if (!element.closest?.('input, textarea, [contenteditable="true"]')) event.preventDefault();
  });
}
