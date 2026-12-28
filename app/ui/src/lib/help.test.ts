import { describe, expect, it } from 'vitest';
import fixture from '../../../crates/core/tests/fixtures/help.json';
import { fold, parsePage, search, topics } from './help';

describe('ayuda, igual que en Java', () => {
  it('incluye las mismas páginas, con su título y su orden', () => {
    expect(topics.map((t) => [t.file, t.title])).toEqual(fixture.topics.map((t) => [t.file, t.title]));
  });

  it('busca y puntúa igual', () => {
    for (const { query, hits } of fixture.searches) {
      const found = search(topics, query).map((h) => ({ file: h.topic.file, score: h.score, snippet: h.snippet }));
      expect(found, JSON.stringify(query)).toEqual(hits);
    }
  });

  it('pliega acentos y mayúsculas igual', () => {
    for (const { text, folded } of fixture.folds) expect(fold(text), text).toBe(folded);
  });

  it('saca el título y el texto de una página igual', () => {
    for (const { html, title, text } of fixture.pages) {
      const page = parsePage('x.html', html);
      expect([page.title, page.text], html).toEqual([title, text]);
    }
  });
});
