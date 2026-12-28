import { describe, expect, it } from 'vitest';
import fixture from '../../../../crates/core/tests/fixtures/note-editing.json';
import markdown from '../../../../crates/core/tests/fixtures/markdown.json';
import { apply, type Action } from './format';
import { findSpans } from './spans';
import { chars, words } from './stats';

describe('editor de notas, igual que en Java', () => {
  it('colorea los mismos tramos', () => {
    for (const { source, spans } of fixture.spans) expect(findSpans(source), JSON.stringify(source)).toEqual(spans);
  });

  it('cada acción de formato deja el mismo texto y la misma selección', () => {
    for (const { action, text, from, to, result, selStart, selEnd } of fixture.edits) {
      expect(apply(action as Action, text, from, to, 'texto'), `${action} ${JSON.stringify(text)} ${from}-${to}`).toEqual({
        text: result,
        selStart,
        selEnd,
      });
    }
  });

  it('cuenta las mismas palabras y caracteres', () => {
    for (const note of markdown) {
      expect([words(note.source), chars(note.source)], JSON.stringify(note.source)).toEqual([note.words, note.chars]);
    }
  });
});
