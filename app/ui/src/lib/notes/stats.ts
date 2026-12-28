/** Secuencias no vacías separadas por espacios o saltos de línea, como `notes/NoteStats.java`. */
export const words = (text: string): number => text.split(/[\s\x1c-\x1f]+/u).filter(Boolean).length;

export const chars = (text: string): number => text.length;
