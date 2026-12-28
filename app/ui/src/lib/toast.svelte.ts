export type ToastIcon = 'info' | 'ok' | 'warning' | 'error';

export interface Toast {
  id: number;
  icon: ToastIcon;
  text: string;
  actionText?: string;
  action?: () => void;
}

/** Solo hay un aviso a la vez. */
export const toasts = $state<{ current: Toast | null }>({ current: null });

let next = 0;

export function toast(icon: ToastIcon, text: string, actionText?: string, action?: () => void): void {
  toasts.current = { id: ++next, icon, text, actionText, action };
}
