import type { Channel } from '@tauri-apps/api/core';
import type { RunEvent } from '../lib/onli';
import type { handlers } from './handlers';

const ROOT = 'C:\\demo\\workspace\\onlicode-projects\\algoritmos';
const file = (name: string) => ({ name, path: `${ROOT}\\${name}`, dir: false, children: [] });

export const MAIN = `import java.util.*;

public class Main {
    // Suma de los pares de una lista
    public static void main(String[] args) {
        List<Integer> numbers = new ArrayList<>(List.of(1, 2, 3, 4));
        int total = 0;
        for (int n : numbers) {
            if (n % 2 == 0) total += n;
        }
        System.out.println("Total: " + total);
    }
}
`;

export const onliHandlers: typeof handlers = {
  recent_projects: (_, query) =>
    query.has('empty')
      ? []
      : [
          { name: 'algoritmos', path: ROOT },
          { name: 'pruebas', path: 'C:\\demo\\pruebas' },
        ],
  open_project: (_, query) => ({
    name: 'algoritmos',
    path: ROOT,
    prefs: {
      explorer: true,
      notes: query.has('notes'),
      console: !query.has('noconsole'),
      formatBar: true,
      showGenerated: false,
    },
    lastFile: null,
    mainFile: `${ROOT}\\Main.java`,
  }),
  project_tree: () => ({
    name: 'algoritmos',
    path: ROOT,
    dir: true,
    children: [
      { name: 'util', path: `${ROOT}\\util`, dir: true, children: [] },
      file('Main.java'),
      file('notes.md'),
      file('script.py'),
    ],
  }),
  open_file: (_, query) => ({
    isNote: false,
    // `big`: archivo de 5.000 líneas para medir la respuesta del editor.
    content: query.has('big') ? `class Big {\n${'    int value = 1; // línea\n'.repeat(4998)}}\n` : MAIN,
  }),
  run_file: (args) => {
    const events = args.onEvent as Channel<RunEvent>;
    events.onmessage({ kind: 'running' });
    events.onmessage({ kind: 'stdout', text: 'Total: 6\n' });
    events.onmessage({
      kind: 'stderr',
      text: 'Exception in thread "main" java.lang.ArithmeticException\n\tat Main.main(Main.java:9)\n',
    });
    return { status: 'RUNTIME_ERROR', exitCode: 1, millis: 412, message: '', diagnostics: [] };
  },
};
