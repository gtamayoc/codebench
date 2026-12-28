import texts from '../../../i18n/es.json';
import extra from '../../../i18n/extra.es.json';

import { leetHandlers } from './leet';
import { notesHandlers } from './notes';
import { onliHandlers } from './onli';

type Handler = (args: Record<string, unknown>, query: URLSearchParams) => unknown;

export const handlers: Record<string, Handler> = {
  boot: (_, query) => ({
    version: '0.1.0',
    language: 'es',
    texts: { ...texts, ...extra },
    settings: { language: 'es', editorFontSize: 13, tabSize: 4, wordWrap: false, extraJdkFolders: [] },
    lastMode: query.get('screen') === 'onlicode' ? 'onlicode' : 'leet',
    dataFallback: null,
  }),
  ...onliHandlers,
  ...leetHandlers,
  ...notesHandlers,
};
