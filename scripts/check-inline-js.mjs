import fs from 'node:fs';
import vm from 'node:vm';

const target = 'app/GestionPro_Fase4_Devoluciones_Control_Valoracion.html';
if (!fs.existsSync(target)) {
  console.error(`No se encontró el archivo base: ${target}`);
  process.exit(1);
}

const html = fs.readFileSync(target, 'utf8');
const scripts = [...html.matchAll(/<script\b([^>]*)>([\s\S]*?)<\/script\s*>/gi)]
  .filter(([, attrs]) => !/\bsrc\s*=/.test(attrs))
  .map(([, , body]) => body.trim())
  .filter(Boolean);

if (scripts.length === 0) {
  console.error('No se encontraron bloques JavaScript inline para validar.');
  process.exit(1);
}

let failed = false;
scripts.forEach((source, index) => {
  try {
    new vm.Script(source, { filename: `${target}#inline-script-${index + 1}` });
    console.log(`OK: bloque JavaScript inline ${index + 1}`);
  } catch (error) {
    failed = true;
    console.error(`ERROR: bloque JavaScript inline ${index + 1}: ${error.message}`);
  }
});

if (failed) process.exit(1);
console.log(`Validación de sintaxis completada: ${scripts.length} bloque(s).`);
