process.env.RUT_HMAC_SECRET = "secreto-de-prueba";
const { test, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const path = require("path");
const { store } = require("./harness");
const F = require(path.join(__dirname, "..", "index.js"));

const evento = (antes, despues) => ({
  params: { userId: "uid_ana" },
  data: {
    before: { exists: Boolean(antes), data: () => antes },
    after: { exists: Boolean(despues), data: () => despues }
  }
});

beforeEach(() => store.clear());

test("Perfil público: copia lo visible y deja fuera los datos personales", async () => {
  await F.sincronizarPerfilPublico(evento(null, {
    uid: "uid_ana", nombre: "Ana", apellido_pa: "Soto", fotoUrl: "https://f", rol: "cuidador", comuna: "Maipú",
    valorHoraReferencial: 5000, certificados: [{ nombre: "Curso" }], latitud: -33.5,
    rut: "11.111.111-1", rut_key: "k", correo: "ana@correo.cl", telefono: "+56911111111", fcmToken: "tok",
    favoritos: ["x"], guardados: ["y"], no_deseados: ["z"], linkedAccounts: [{ providerId: "google.com" }],
    accountHistory: [{}], codigos: [{ tipo: "recovery" }], recovery_verified: true, verification_code_hash: "h"
  }));
  const perfil = store.get("perfiles/uid_ana");
  assert.equal(perfil.nombre, "Ana");
  assert.equal(perfil.comuna, "Maipú");
  assert.equal(perfil.latitud, -33.5);
  assert.deepEqual(perfil.certificados, [{ nombre: "Curso" }]);
  for (const privado of ["rut", "rut_key", "correo", "telefono", "fcmToken", "favoritos", "guardados",
    "no_deseados", "linkedAccounts", "accountHistory", "codigos", "recovery_verified", "verification_code_hash"]) {
    assert.equal(privado in perfil, false, `${privado} no debe ser público`);
  }
});

test("Perfil público: refleja cambios y se borra con el usuario", async () => {
  await F.sincronizarPerfilPublico(evento(null, { nombre: "Ana", descripcion: "Hola" }));
  await F.sincronizarPerfilPublico(evento({ nombre: "Ana", descripcion: "Hola" }, { nombre: "Ana María" }));
  assert.deepEqual(store.get("perfiles/uid_ana"), { nombre: "Ana María", uid: "uid_ana" });
  await F.sincronizarPerfilPublico(evento({ nombre: "Ana María" }, null));
  assert.equal(store.has("perfiles/uid_ana"), false);
});
