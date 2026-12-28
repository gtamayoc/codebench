let texts: Record<string, string> = {};

export function setTexts(next: Record<string, string>): void {
  texts = next;
}

/** Texto traducido. Los huecos `{0}`, `{1}`… se rellenan como en la app Java. */
export function t(key: string, ...args: (string | number)[]): string {
  const template = texts[key] ?? key;
  return template.replace(/\{(\d+)\}/g, (hole, index: string) => {
    const value = args[Number(index)];
    if (value === undefined) return hole;
    return typeof value === 'number' ? value.toLocaleString('en-US') : value;
  });
}
