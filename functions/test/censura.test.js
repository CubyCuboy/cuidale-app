const { test, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const path = require("path");
const { store } = require("./harness");
require(path.join(__dirname, "..", "index.js"));
const { detectarDatosSensibles, mensajesACensurar, procesarMensajeChat, TEXTO_CENSURADO } = require(path.join(__dirname, "..", "censura.js"))._censura;

const tipos = (t) => detectarDatosSensibles(t).map((h) => h.tipo);
const T0 = 1_700_000_000_000;
const msg = (id, senderId, text, seg = 0, extra = {}) => ({ id, senderId, text, timestamp: T0 + seg * 1000, type: "text", ...extra });

beforeEach(() => store.clear());

test("Detecta RUT, teléfono y correo completos, también disfrazados", () => {
  assert.deepEqual(tipos("mi rut es 12.345.678-5"), ["rut"]);
  assert.deepEqual(tipos("rut 7.654.321-6"), ["rut"]);
  assert.deepEqual(tipos("llámame al +56 9 8765 4321"), ["telefono"]);
  assert.deepEqual(tipos("987654321"), ["telefono"]);
  assert.deepEqual(tipos("escríbeme a juan.perez@gmail.com"), ["correo"]);
  assert.deepEqual(tipos("juan perez arroba gmail punto com"), ["correo"]);
  assert.deepEqual(tipos("juanperez (at) gmail . com"), ["correo"]);
});

test("No marca conversación normal", () => {
  for (const t of ["hola, llego a las 9", "son $15.000 la hora", "tiene 85 años", "el 12/05 a las 14:30",
    "punto de encuentro en la plaza", "toma 2 pastillas cada 8 horas", "12.345.678-9"]) {
    assert.deepEqual(tipos(t), [], t);
  }
});

test("RUT enviado por partes: borra todos los fragmentos", () => {
  const mensajes = [
    msg("a1", "ana", "hola", 0), msg("a2", "ana", "12", 5), msg("b1", "beto", "?", 6),
    msg("a3", "ana", "345", 8), msg("a4", "ana", "678", 9), msg("a5", "ana", "5", 10)
  ];
  assert.deepEqual(mensajesACensurar(mensajes, "a5"), ["a2", "a3", "a4", "a5"]);
  // Antes del último fragmento todavía no hay dato completo.
  assert.deepEqual(mensajesACensurar(mensajes.slice(0, 5), "a4"), []);
});

test("Correo y teléfono por partes", () => {
  const correo = [msg("1", "ana", "juanperez", 0), msg("2", "ana", "@gmail", 3), msg("3", "ana", ".com", 4)];
  assert.deepEqual(mensajesACensurar(correo, "3"), ["1", "2", "3"]);
  const tel = [msg("1", "ana", "+56 9", 0), msg("2", "ana", "8765", 3), msg("3", "ana", "4321", 4)];
  assert.deepEqual(mensajesACensurar(tel, "3"), ["1", "2", "3"]);
});

test("No une fragmentos de otra persona, viejos o de mensajes largos", () => {
  const otroAutor = [msg("1", "ana", "9876", 0), msg("2", "beto", "54321", 2)];
  assert.deepEqual(mensajesACensurar(otroAutor, "2"), []);
  const viejo = [msg("1", "ana", "9876", 0), msg("2", "ana", "54321", 11 * 60)];
  assert.deepEqual(mensajesACensurar(viejo, "2"), []);
  const largo = [msg("1", "ana", "te cuento que el paciente toma la pastilla a las 9876", 0), msg("2", "ana", "54321", 2)];
  assert.deepEqual(mensajesACensurar(largo, "2"), []);
});

test("Trigger: reemplaza los fragmentos en la base y limpia las respuestas que los citan", async () => {
  const chat = "messages/ana_beto";
  const datos = [
    msg("m1", "ana", "98765", 0), msg("m2", "beto", "¿qué?", 2, { replyToId: "m1", replyToText: "98765" }),
    msg("m3", "ana", "4321", 4)
  ];
  datos.forEach((m) => { const { id, ...v } = m; store.set(`${chat}/${id}`, v); });
  const nuevo = store.get(`${chat}/m3`);
  const ids = await procesarMensajeChat({
    params: { chatId: "ana_beto", messageId: "m3" },
    data: { before: { exists: () => false }, after: { exists: () => true, val: () => nuevo } }
  });
  assert.deepEqual(ids, ["m1", "m3"]);
  for (const id of ["m1", "m3"]) {
    const m = store.get(`${chat}/${id}`);
    assert.equal(m.text, TEXTO_CENSURADO);
    assert.equal(m.deleted, true);
    assert.equal(m.censura, "contenido_sensible");
  }
  assert.equal(store.get(`${chat}/m2`).text, "¿qué?");
  assert.equal(store.get(`${chat}/m2`).replyToText, TEXTO_CENSURADO);
});

test("Trigger: ignora cambios que no tocan el texto y mensajes ya borrados", async () => {
  const ev = (antes, despues) => ({
    params: { chatId: "c", messageId: "m" },
    data: { before: { exists: () => Boolean(antes), val: () => antes }, after: { exists: () => Boolean(despues), val: () => despues } }
  });
  const m = msg("m", "ana", "987654321", 0);
  assert.equal(await procesarMensajeChat(ev(m, { ...m, pinned: true })), null);
  assert.equal(await procesarMensajeChat(ev(null, { ...m, deleted: true })), null);
});
