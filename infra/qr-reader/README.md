# Lector QR de la puerta (`infra/qr-reader`)

Puente entre el lector GM65 (USB, modo HID) de una Raspberry Pi y el check-in `QR` de la API.
Diseño y decisiones: [ADR-0050](../../docs/adr/0050-lector-qr-raspberry-pi.md) (issue #357).

> **Estado: PR 1 de 3.** Por ahora solo está la librería de lectura del GM65 copiada y sus tests.
> La configuración, el cliente del check-in, el zumbador, la unidad `systemd` y el README completo
> llegan en los PR siguientes de #357.

## Origen del código

`lib/` y `test/` se copiaron **tal cual** del repositorio
[`node-gm65-qr-reader`](https://github.com/urrestarazu-alejandro/node-gm65-qr-reader)
(licencia MIT, mismo autor) en el commit `975585f` (merge cuyo árbol es idéntico al de `32868d5`),
según la decisión 10 del ADR-0050.

- Copiados: `lib/keymap.js`, `lib/reader.js`, `lib/domain/*`, `lib/infrastructure/*` y todos los
  archivos de `test/`.
- No copiados: el CLI `gm65.js` (los tests no lo usan; el programa del puente tendrá su propio
  punto de entrada), su README, `CLAUDE.md`, `.gitignore` y `.idea/`.

**Desde ahora esta copia es la fuente de verdad** dentro de este repositorio: no se sincroniza con
el repositorio externo y los cambios se hacen aquí, junto con el contrato del check-in.

## Tests

```bash
cd infra/qr-reader
npm test
```

Usa el runner nativo de Node (`node --test`, sin dependencias npm; requiere Node 18 o superior).
El job de CI `qr-reader-tests` lo ejecuta solo cuando cambia algo bajo `infra/qr-reader/`.
