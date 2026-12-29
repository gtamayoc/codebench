// Reúne las licencias de lo que CodeBench.exe lleva dentro, para el paquete que se publica.
//
//   node tools/licenses.mjs <carpeta>
//
// Las listas salen de cargo y de Vite, así que siguen a Cargo.lock y a package-lock.json. Un crate que se publica sin su
// texto lo necesita en tools/licenses/<crate>.txt, sacado de su repositorio; sin él, el programa termina con error.
import { execFileSync } from 'node:child_process';
import { copyFileSync, existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { build } from 'vite';

const target = process.argv[2];
if (!target) throw new Error('Uso: node tools/licenses.mjs <carpeta>');
const app = join(dirname(fileURLToPath(import.meta.url)), '..');
const run = (program, ...args) =>
  execFileSync(program, args, { cwd: app, encoding: 'utf8', maxBuffer: 64 * 1024 * 1024, stdio: ['ignore', 'pipe', 'inherit'] });

/** Los crates que se enlazan en el .exe: ni los de compilación, ni los de pruebas, ni las macros. */
function linkedCrates() {
  const platform = 'x86_64-pc-windows-msvc';
  // `cargo tree` da la lista exacta; `cargo metadata`, dónde está cada uno. Los del proyecto llevan su ruta y se saltan.
  const edges = ['-e', 'normal,no-proc-macro', '--prefix', 'none', '--format', '{p}'];
  const tree = run('cargo', 'tree', '--locked', '-p', 'codebench', '--target', platform, ...edges);
  const linked = new Set([...tree.matchAll(/^(\S+) v(\S+)(?: \(\*\))?$/gm)].map((match) => `${match[1]} ${match[2]}`));
  const metadata = JSON.parse(run('cargo', 'metadata', '--locked', '--format-version', '1', '--filter-platform', platform));
  return metadata.packages.filter((item) => item.source && linked.has(`${item.name} ${item.version}`));
}

function crateTexts(item) {
  const folder = dirname(item.manifest_path);
  const files = readdirSync(folder, { withFileTypes: true })
    .filter((entry) => entry.isFile() && /^((un)?licen[cs]e|copying|copyright|notice)/i.test(entry.name))
    .map((entry) => join(folder, entry.name));
  const own = join(app, 'tools', 'licenses', `${item.name}.txt`);
  if (existsSync(own)) files.push(own);
  return files.map((file) => readFileSync(file, 'utf8'));
}

/** Los paquetes de npm que Vite mete en la interfaz. No escribe nada en dist/. */
async function bundledPackages() {
  const fileName = 'licenses.json';
  const { output } = await build({
    root: join(app, 'ui'),
    configFile: join(app, 'vite.config.ts'),
    logLevel: 'error',
    build: { write: false, license: { fileName } },
  });
  return JSON.parse(output.find((item) => item.fileName === fileName).source);
}

const entries = [
  ...linkedCrates().map((item) => ({
    name: `${item.name} ${item.version}`,
    license: item.license ?? 'ver el texto',
    url: `https://crates.io/crates/${item.name}/${item.version}`,
    texts: crateTexts(item),
  })),
  ...(await bundledPackages()).map((item) => ({
    name: `${item.name} ${item.version}`,
    license: item.identifier ?? 'ver el texto',
    url: `https://www.npmjs.com/package/${item.name}/v/${item.version}`,
    texts: item.text ? [item.text] : [],
  })),
].sort((a, b) => (a.name < b.name ? -1 : 1));

const missing = entries.filter((entry) => !entry.texts.length);
if (missing.length) {
  console.error(`Sin texto de licencia: ${missing.map((entry) => entry.name).join(', ')}. Añádelo en app/tools/licenses/.`);
  process.exit(1);
}

// Muchos comparten el mismo texto: se escribe una vez, con todos los que lo usan.
const texts = new Map();
for (const entry of entries) {
  for (const text of entry.texts) {
    const clean = text.replace(/^\uFEFF/, '').replace(/\r\n?/g, '\n').replace(/[ \t]+$/gm, '').trim();
    const key = clean.replace(/\s+/g, ' ');
    if (!texts.has(key)) texts.set(key, { clean, names: new Set() });
    texts.get(key).names.add(entry.name);
  }
}

const line = '='.repeat(80);
const document = [
  'Componentes de terceros incluidos en CodeBench.exe / Third-party components in CodeBench.exe',
  '',
  'Cada uno conserva su licencia. Su código fuente está en la dirección indicada.',
  'Each one keeps its own license. Its source code is available at the address shown.',
  'También incluye SQLite, que es de dominio público / It also includes SQLite, in the public domain.',
  '',
  ...entries.map((entry) => `- ${entry.name} · ${entry.license} · ${entry.url}`),
  ...[...texts.values()].flatMap(({ clean, names }) => ['', line, [...names].join(', '), line, '', clean]),
  '',
].join('\n');

mkdirSync(target, { recursive: true });
writeFileSync(join(target, 'dependencias.txt'), document);
copyFileSync(join(run('rustc', '--print', 'sysroot').trim(), 'share/doc/rust/COPYRIGHT-library.html'), join(target, 'biblioteca-de-rust.html'));
copyFileSync(join(app, '../assets/fonts/OFL.txt'), join(target, 'CodeBench-Sans.txt'));
console.log(`${entries.length} componentes y ${texts.size} textos en ${target}`);
