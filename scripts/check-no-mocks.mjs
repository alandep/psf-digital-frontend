#!/usr/bin/env node
// Verificação automática de mocks (Requisito 1.8 da spec de Embarques/Portos/Transportadoras e
// Requisito 20.7 da spec de Navios/Containers/Licenças).
// Falha (exit 1) se Math.random, console.log, "Mock" ou importação de *MockService
// forem encontrados nos arquivos das telas Embarques, Portos, Transportadoras, Navios, Containers
// e Compliance & Licenças (incluindo seus diálogos).
import { readdirSync, readFileSync, statSync, existsSync } from 'node:fs';
import { join, relative, resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const components = join(root, 'src', 'app', 'components');
const logistica = join(components, 'logistica');

// Diretórios das telas (embarque*, portos*, transportadoras* incl. transportadora-detail-dialog,
// navios* e containers* incl. os diálogos de detalhe) e Compliance & Licenças (licencas*).
const targets = [
  ...['embarque', 'portos', 'transportadoras', 'navios', 'containers'].map((d) => join(logistica, d)),
  join(components, 'compliance', 'licencas'),
  // Diálogos de cadastro de Navios e Containers (Novo Navio / Novo Container).
  join(logistica, 'dialogs', 'novo-navio-dialog.component.ts'),
  join(logistica, 'dialogs', 'novo-container-dialog.component.ts'),
];

const EXTENSIONS = /\.(ts|html)$/;
const SKIP_FILE = /\.(spec|test)\.ts$/;

const rules = [
  { name: 'Math.random', re: /Math\.random/ },
  { name: 'console.log', re: /console\.log/ },
  { name: 'Mock', re: /\bMock\w*/ },
  { name: '*MockService', re: /\w*MockService\b/ },
];

function* walk(path) {
  if (statSync(path).isFile()) {
    if (EXTENSIONS.test(path) && !SKIP_FILE.test(path)) yield path;
    return;
  }
  for (const entry of readdirSync(path)) {
    yield* walk(join(path, entry));
  }
}

const findings = [];
for (const target of targets) {
  if (!existsSync(target)) {
    console.warn(`[check-no-mocks] caminho não encontrado: ${relative(root, target)}`);
    continue;
  }
  for (const file of walk(target)) {
    const lines = readFileSync(file, 'utf8').split(/\r?\n/);
    lines.forEach((line, i) => {
      for (const { name, re } of rules) {
        if (re.test(line)) {
          findings.push(`${relative(root, file)}:${i + 1}  [${name}]  ${line.trim()}`);
          break;
        }
      }
    });
  }
}

if (findings.length > 0) {
  console.error(`[check-no-mocks] ${findings.length} ocorrência(s) de mock encontrada(s):`);
  for (const f of findings) console.error('  ' + f);
  process.exit(1);
}
console.log(
  '[check-no-mocks] OK: nenhum mock nas telas de Embarques, Portos, Transportadoras, Navios, Containers e Licenças.',
);
