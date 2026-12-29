/** Menú contextual: solo hay uno abierto. `null` es un separador. */
export type MenuItem = {
  label: string;
  shortcut?: string;
  checked?: boolean;
  disabled?: boolean;
  /** Por qué no se puede elegir. */
  reason?: string | null;
  action: () => void;
} | { header: string } | null;

export const menu = $state<{ open: { x: number; y: number; items: MenuItem[] } | null }>({ open: null });

export function showMenu(x: number, y: number, items: MenuItem[]): void {
  menu.open = { x, y, items };
}

/** Bajo un botón, alineado a su derecha. */
export function showMenuUnder(button: Element, items: MenuItem[]): void {
  const box = button.getBoundingClientRect();
  showMenu(box.right, box.bottom, items);
}
