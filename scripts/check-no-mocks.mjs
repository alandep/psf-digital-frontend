#!/usr/bin/env node
// Verificação automática de mocks (Requisito 1.8).
// Falha (exit 1) se Math.random, console.log, "Mock" ou importação de *MockService
// forem encontrados nos arquivos de Tela_Embarques, Tela_Portos e Tela_Transportadoras.
import { readdirSync, readFileSync, statSync, existsSync } from 'node:fs';
import { join, relative, resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const base = join(root, 'src', 'app', 'components', 'logistica');

// Diretórios das telas (embarque*, portos*, transportadoras* incl. transportadora-detail-dialog).
const targets = ['embarque', 'portos', 'transportadoras'].map((d) => join(base, d));

const EXTENSIONS = /\.(ts|html)$/;
const SKIP_FILE = /\.(spec|test)\.ts$/;

const rules = [
  { name: 'Math.random', re: /Math\.random/ },
  { name: 'console.log', re: /console\.log/ },
  { name: 'Mock', re: /\bMock\w*/ },
  { name: '*MockService', re: /\w*MockService\b/ },
];

function* walk(dir) {
  for (const entry of readdirSync(dir)) {
    const full = join(dir, entry);
    if (statSync(full).isDirectory()) yield* walk(full);
    else if (EXTENSIONS.test(entry) && !SKIP_FILE.test(entry)) yield full;
  }
}

const findings = [];
for (const dir of targets) {
  if (!existsSync(dir)) {
    console.warn(`[check-no-mocks] diretório não encontrado: ${relative(root, dir)}`);
    continue;
  }
  for (const file of walk(dir)) {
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
console.log('[check-no-mocks] OK: nenhum mock nas telas de Embarques, Portos e Transportadoras.');
