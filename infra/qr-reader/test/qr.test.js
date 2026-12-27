"use strict";
const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const { extractSessionId, QR_MAX_LENGTH } = require("../src/qr");

const STUDENT = "11111111-1111-4111-8111-111111111111";
const SESSION = "22222222-2222-4222-8222-222222222222";
const qr = (session = SESSION, jti = "jti-1", exp = "1790000000") =>
  `qr:${STUDENT}:${session}:${jti}:${exp}`;

describe("extractSessionId — formato válido", () => {
  it("devuelve el segundo segmento después del prefijo qr", () => {
    assert.equal(extractSessionId(qr()), SESSION);
  });

  it("acepta un UUID en mayúsculas y lo devuelve tal cual", () => {
    const upper = SESSION.toUpperCase();
    assert.equal(extractSessionId(qr(upper)), upper);
  });

  it("no verifica el resto de los segmentos (firma, jti, exp)", () => {
    assert.equal(extractSessionId(qr(SESSION, "cualquier-cosa", "no-es-numero")), SESSION);
  });
});

describe("extractSessionId — formato inválido", () => {
  const invalid = {
    "no es string (null)": null,
    "no es string (undefined)": undefined,
    "no es string (número)": 42,
    "texto vacío": "",
    "sin prefijo": `${STUDENT}:${SESSION}:jti:1`,
    "prefijo en mayúsculas": `QR:${STUDENT}:${SESSION}:jti:1`,
    "prefijo con espacio previo": ` ${qr()}`,
    "espacio final": `${qr()} `,
    "salto de línea final": `${qr()}\n`,
    "un segmento de menos": `qr:${STUDENT}:${SESSION}:jti`,
    "un segmento de más": `${qr()}:extra`,
    "segmento vacío (studentId)": `qr::${SESSION}:jti:1`,
    "segmento vacío (sessionId)": `qr:${STUDENT}::jti:1`,
    "segmento vacío (jti)": `qr:${STUDENT}:${SESSION}::1`,
    "segmento vacío (exp)": `qr:${STUDENT}:${SESSION}:jti:`,
    "sessionId que no es UUID": qr("123"),
    "sessionId con path traversal": qr("../../admin"),
    "sessionId con barra codificada": qr("..%2F..%2Fadmin"),
    "sessionId con barra": qr("a/b"),
    "sessionId con query": qr(`${SESSION}?x=1`),
    "sessionId con fragmento": qr(`${SESSION}#x`),
    "sessionId con un UUID y basura": qr(`${SESSION}%00`),
    "sessionId con UUID de más": qr(`${SESSION}/check-ins`),
    "sessionId con caracteres unicode parecidos": qr("２２２２２２２２-2222-4222-8222-222222222222"),
    "más largo que el tope de la API": `qr:${STUDENT}:${SESSION}:${"j".repeat(QR_MAX_LENGTH)}:1`,
  };

  for (const [name, text] of Object.entries(invalid)) {
    it(`devuelve null: ${name}`, () => {
      assert.equal(extractSessionId(text), null);
    });
  }

  it("el tope coincide con el de la API (512 caracteres)", () => {
    assert.equal(QR_MAX_LENGTH, 512);
  });

  it("acepta un texto justo en el tope", () => {
    const base = `qr:${STUDENT}:${SESSION}::`.length; // sin jti ni exp
    const jti = "j".repeat(QR_MAX_LENGTH - base - 1);
    const text = `qr:${STUDENT}:${SESSION}:${jti}:1`;
    assert.equal(text.length, QR_MAX_LENGTH);
    assert.equal(extractSessionId(text), SESSION);
  });
});
