import { readConfig, launchErrors } from "../src/config.mjs";
const errors = launchErrors(readConfig(process.env));
if (errors.length) {
  console.error(
    `Falta configurar antes del lanzamiento:\n${errors.map((key) => `- ${key}`).join("\n")}`,
  );
  process.exitCode = 1;
} else {
  console.log(
    "Configuración completa. Verifica en vivo los enlaces, instalación, compras y textos legales.",
  );
}
