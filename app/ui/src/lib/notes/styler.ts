import { RangeSetBuilder } from '@codemirror/state';
import { Decoration, EditorView, ViewPlugin, type DecorationSet, type ViewUpdate } from '@codemirror/view';
import { findSpans } from './spans';

function decorate(view: EditorView): DecorationSet {
  const spans = findSpans(view.state.doc.toString())
    .filter((span) => span.end > span.start)
    // El constructor exige orden por inicio; los que contienen a otros, primero.
    .sort((a, b) => a.start - b.start || b.end - a.end);
  const builder = new RangeSetBuilder<Decoration>();
  for (const span of spans) builder.add(span.start, span.end, Decoration.mark({ class: `md-${span.kind}` }));
  return builder.finish();
}

/** Colorea el Markdown mientras se escribe. */
export const markdownStyler = ViewPlugin.fromClass(
  class {
    decorations: DecorationSet;

    constructor(view: EditorView) {
      this.decorations = decorate(view);
    }

    update(update: ViewUpdate) {
      if (update.docChanged) this.decorations = decorate(update.view);
    }
  },
  { decorations: (plugin) => plugin.decorations },
);
