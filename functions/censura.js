// Censura de datos sensibles en el chat (RUT, teléfono y correo).
// La app ya bloquea un mensaje que trae el dato completo. Este trigger cubre lo que la app no puede ver:
// el dato enviado por partes en varios mensajes seguidos ("21" "55" "78" "80" "1"), y también a un cliente
// modificado que se salte el bloqueo. Cuando lo detecta, borra todos los fragmentos de una vez.
const { onValueWritten } = require("firebase-functions/v2/database");
const admin = require("firebase-admin");

const TEXTO_CENSURADO = "Mensaje borrado por contenido sensible";
const VENTANA_MS = 10 * 60 * 1000; // fragmentos enviados dentro de 10 minutos
const MAX_FRAGMENTOS = 10;
const MAX_LARGO_FRAGMENTO = 40; // los fragmentos son mensajes cortos; evita unir conversación normal
const MENSAJES_A_REVISAR = 40;

function dvRut(cuerpo) {
  let n = Number(cuerpo);
  let s = 1;
  let m = 0;
  while (n) {
    s = (s + (n % 10) * (9 - (m++ % 6))) % 11;
    n = Math.floor(n / 10);
  }
  return s ? String(s - 1) : "K";
}

// Deshace los disfraces típicos: "juan arroba gmail punto com", "9 8765-4321", "12.345.678-5", "+56 9...".
function normalizar(texto) {
  return String(texto || "")
    .toLowerCase()
    .normalize("NFD").replace(/[̀-ͯ]/g, "")
    .replace(/\s*[([]?\s*\b(?:arroba|at)\b\s*[)\]]?\s*/g, "@")
    .replace(/\s*\b(?:punto|dot)\b\s*/g, ".")
    .replace(/\s*@\s*/g, "@")
    .replace(/([a-z0-9])\s*\.\s*([a-z0-9])/g, "$1.$2")
    .replace(/\+(?=\s*\d)/g, "")
    .replace(/(\d)[\s.\-–_/]+(?=[\dk])/g, "$1");
}

// Devuelve los datos sensibles encontrados en el texto: [{ tipo: "correo" | "telefono" | "rut", valor }].
function detectarDatosSensibles(texto) {
  const s = normalizar(texto);
  const hallazgos = [];
  for (const m of s.matchAll(/[a-z0-9._%+-]+@[a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,}/g)) {
    hallazgos.push({ tipo: "correo", valor: m[0] });
  }
  for (const m of s.matchAll(/\d+k?/g)) {
    const corrida = m[0];
    if (corrida.endsWith("k")) {
      const cuerpo = corrida.slice(0, -1);
      if (cuerpo.length >= 7 && cuerpo.length <= 8 && dvRut(cuerpo) === "K") hallazgos.push({ tipo: "rut", valor: corrida });
      continue;
    }
    if ((corrida.length === 9 && /^[29]/.test(corrida)) || (corrida.length === 11 && /^56[29]/.test(corrida))) {
      hallazgos.push({ tipo: "telefono", valor: corrida });
    } else if ((corrida.length === 8 || corrida.length === 9) && dvRut(corrida.slice(0, -1)) === corrida.slice(-1)) {
      hallazgos.push({ tipo: "rut", valor: corrida });
    }
  }
  return hallazgos;
}

function esTextoDeUsuario(m) {
  return m && (m.type || "text") === "text" && !m.deleted && m.senderId && m.senderId !== "system" &&
    !(m.metadata && m.metadata.aviso === "true") && typeof m.text === "string" && m.text.trim() !== "";
}

// Dado el final del chat (ordenado) y el mensaje recién escrito, devuelve los ids que hay que borrar.
function mensajesACensurar(mensajes, objetivoId) {
  const objetivo = mensajes.find((m) => m.id === objetivoId);
  if (!esTextoDeUsuario(objetivo)) return [];
  if (detectarDatosSensibles(objetivo.text).length) return [objetivo.id];

  // Solo los mensajes del mismo autor (los del otro en medio no cortan la secuencia).
  const mios = mensajes.filter((m) => esTextoDeUsuario(m) && m.senderId === objetivo.senderId &&
    Math.abs((m.timestamp || 0) - (objetivo.timestamp || 0)) <= VENTANA_MS);
  const i = mios.findIndex((m) => m.id === objetivoId);
  for (let tam = 2; tam <= Math.min(MAX_FRAGMENTOS, mios.length); tam++) {
    for (let ini = Math.max(0, i - tam + 1); ini <= i && ini + tam <= mios.length; ini++) {
      const ventana = mios.slice(ini, ini + tam);
      if (ventana.some((m) => m.text.trim().length > MAX_LARGO_FRAGMENTO)) continue;
      if (detectarDatosSensibles(ventana.map((m) => m.text.trim()).join("")).length) {
        return ventana.map((m) => m.id);
      }
    }
  }
  return [];
}

async function procesarMensajeChat(event) {
  const { chatId, messageId } = event.params;
  const despues = event.data.after.exists() ? event.data.after.val() : null;
  if (!despues || despues.deleted) return null;
  const antes = event.data.before.exists() ? event.data.before.val() : null;
  if (antes && antes.text === despues.text) return null; // leídos, fijados, etc.

  const ref = admin.database().ref(`messages/${chatId}`);
  const snap = await ref.orderByKey().limitToLast(MENSAJES_A_REVISAR).get();
  const mensajes = [];
  snap.forEach((hijo) => { mensajes.push({ ...hijo.val(), id: hijo.key }); });
  if (!mensajes.some((m) => m.id === messageId)) mensajes.push({ ...despues, id: messageId }); // edición de uno antiguo
  mensajes.sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0));

  const ids = mensajesACensurar(mensajes, messageId);
  if (!ids.length) return null;

  const cambios = {};
  for (const id of ids) {
    cambios[`${id}/text`] = TEXTO_CENSURADO;
    cambios[`${id}/deleted`] = true;
    cambios[`${id}/pinned`] = false;
    cambios[`${id}/censura`] = "contenido_sensible";
    cambios[`${id}/replyToText`] = null;
  }
  // Las respuestas a un fragmento llevan una copia de su texto: también se limpia.
  mensajes.filter((m) => ids.includes(m.replyToId) && !ids.includes(m.id)).forEach((m) => {
    cambios[`${m.id}/replyToText`] = TEXTO_CENSURADO;
  });
  await ref.update(cambios);
  return ids;
}

// La base de datos en tiempo real es la instancia por defecto (us-central1): el trigger va en su misma región.
exports.revisarMensajeChat = onValueWritten({
  ref: "/messages/{chatId}/{messageId}",
  instance: "cuidale-app-default-rtdb",
  region: "us-central1"
}, procesarMensajeChat);

exports._censura = { normalizar, detectarDatosSensibles, mensajesACensurar, procesarMensajeChat, TEXTO_CENSURADO };
