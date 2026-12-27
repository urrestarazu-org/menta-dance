# Lector QR de la puerta (`infra/qr-reader`)

Puente entre el lector GM65 (USB, modo teclado HID) de una Raspberry Pi 5 y el check-in `QR` de la API,
con un zumbador por GPIO que avisa el resultado en la puerta.
Diseño y decisiones: [ADR-0050](../../docs/adr/0050-lector-qr-raspberry-pi.md) (issue #357).

> **Alcance.** Este programa **solo registra asistencia y avisa con un sonido**. No abre nada: no hay
> molinete. **No conecte ninguna cerradura, relé ni molinete a este programa** hasta que el QR esté
> firmado con HMAC (#892): hoy cualquiera puede armar un QR con el formato correcto (ver «Qué NO hacer»).
>
> **Qué no se probó.** Todo lo que sigue se verificó con tests y herramientas falsas, **sin** una
> Raspberry Pi, un GM65, un zumbador ni `systemd` reales. Los pasos de instalación, el cableado y la
> unidad `systemd` los valida el propietario en la Pi (cada sección indica cómo).

## Cómo funciona

Cada escaneo del GM65 es un texto `qr:<studentId>:<sessionId>:<jti>:<exp>` (`qr:` más cuatro campos
separados por `:`; `studentId` y `sessionId` son UUID). El puente:

1. toma el `sessionId` (tercer campo separado por `:`, un UUID); si el texto no tiene esa forma
   responde «QR con formato inválido» y **no** llama a la API;
2. hace `POST {apiBaseUrl}/api/v1/physical/sessions/{sessionId}/check-ins` con
   `{"type":"QR","qrCredentials":"<texto leído, sin tocar>","deviceId":"…","deviceToken":"…"}`.
   No envía ninguna cabecera de autenticación ni usa tokens de usuario;
3. traduce la respuesta a una de tres categorías (`accepted`, `rejected`, `offline`) con un mensaje
   en español en el registro y un patrón de pitidos en el zumbador.

El puente **no verifica** la firma, el vencimiento ni ningún otro dato del QR: eso lo hace la API.

Decisiones de comportamiento:

| Tema | Decisión |
|---|---|
| Timeout | 5000 ms por pedido (`requestTimeoutMs`); incluye conexión y respuesta completa |
| Redirecciones | No se siguen: un `3xx` es un rechazo |
| Cuerpo de respuesta | Se lee hasta 16 KiB; un `201`/`200` es aceptado aunque el cuerpo sea más grande |
| `409 ALREADY_PROCESSING` | Se reintenta **una sola vez** tras 500 ms (`conflictRetryDelayMs`); si vuelve a fallar se informa el segundo resultado |
| `429` y `503` | No se reintentan. Se respeta `Retry-After` (segundos o fecha HTTP), acotado a 1 s – 5 min; sin cabecera, 30 s. Mientras dura la espera, los escaneos se responden en local («Demasiados intentos, esperá») sin llamar a la API |
| Sin conexión (red, DNS, TLS, timeout) | Se avisa y **no se encola nada**: un check-in tardío cae fuera de la ventana. El alumno pide el ingreso a la recepción (`/gestion/recepcion`) |
| Doble lectura | Un texto idéntico repetido dentro de 2 s del primero (`duplicateWindowMs`), o mientras su pedido sigue en curso, se ignora: sin segunda llamada ni segundo aviso. La ventana es fija desde la primera lectura |
| QR de más de 512 caracteres | «Formato inválido» en local (es el tope que la API ya rechaza con `400`) |
| Error fatal del lector (`EACCES` sobre `/dev/input`) | El programa sale con código `1` y `systemd` lo reinicia (ver la unidad) |

Límites de pedidos de la API (ADR-0044), útiles para entender un `429`: **60 pedidos por minuto por
`deviceId`** y, aparte, **120 por minuto por IP** (todos los lectores detrás del mismo NAT comparten
ese segundo presupuesto). Ambos son valores por defecto de la API y pueden cambiarse allí.

## Sonidos de la puerta

| Resultado | Patrón (sonido / silencio, en ms) | Cómo suena |
|---|---|---|
| `accepted` (ingreso registrado o ya registrado) | `150` | **un** pitido corto |
| `rejected` (la API o el puente lo rechazan, incluidos `429` y `503`) | `120 / 120 / 120 / 120 / 120` | **tres** pitidos cortos seguidos |
| `offline` (la API no respondió) | `900` | **un** pitido largo |

Por qué estos tres: se distinguen de oído sin mirar nada. La diferencia entre «uno» y «tres» es de
**cantidad** y entre «uno corto» y «uno largo» es de **duración** (seis veces más largo), de modo que
no dependen del tono, que un zumbador activo no puede variar. Un solo pitido para lo normal evita que
la puerta suene mucho cuando todo anda bien; tres para el rechazo llama la atención; el largo es
inconfundible y significa «no se registró, avise a la recepción».

Importante: **el GM65 tiene su propio zumbador y pita al decodificar**, antes de llamar a la API. Ese
pitido solo significa «leí un código», **no** «la API lo aceptó», y en modo HID el programa no puede
controlarlo. Con el pitido del módulo activo, un ingreso aceptado suena «bip» (módulo) y poco después
«bip» (nuestro): puede confundirse con un doble pitido. Se recomienda silenciar el del módulo (ver
«Silenciar el pitido del GM65»).

Los patrones se pueden cambiar con `buzzer.patterns` (ver «Configuración»). Cada patrón alterna
sonido y silencio en milisegundos, empieza y termina en sonido (cantidad impar de pasos), de 1 a 9
pasos, de 20 a 5000 ms cada uno y 10 s como máximo en total. La duración real de cada pitido es un
poco menor (el arranque de `gpioset` consume unas decenas de milisegundos).

## Hardware y cableado

Lista de materiales:

- Raspberry Pi **5** (8 GB) con su gabinete oficial, fuente oficial y tarjeta microSD con Raspberry Pi OS
  de 64 bits (Bookworm). Con el gabinete oficial puesto, el header de 40 pines se alcanza quitando la
  tapa (no se verificó cómo pasar cables con la tapa puesta).
- Módulo lector **GM65** en modo teclado USB HID, por USB a la Pi.
- **Zumbador activo** compatible con 3,3 V o 5 V (ver abajo), cables y, según el caso, un transistor NPN
  (2N2222 o BC337) con resistencias de 1 kΩ y 10 kΩ.

**Activo vs. pasivo.** Un zumbador *activo* trae su propio oscilador: con tensión continua hace un tono
fijo (encendido/apagado, sin PWM). Uno *pasivo* es solo un parlante piezoeléctrico y necesita una señal
con frecuencia; este programa **no genera PWM**, así que un zumbador pasivo no suena (a lo sumo hace un
«clic»). Compre uno activo.

**Corriente.** Los GPIO de la Pi son de **3,3 V y no toleran 5 V**. La documentación de Raspberry Pi
indica que un pin puede entregar hasta 16 mA, que la tabla de corriente del RP1 (el controlador de E/S
de la Pi 5) no especifica un máximo por pin y que el total de todos los GPIO no debe pasar de 50 mA.
Regla práctica: si el zumbador consume **menos de unos 8 mA**, puede conectarse directo al pin; si
consume más o no se conoce su consumo, use el **transistor** (el pin solo entrega unos 2–3 mA a la base).

Pines usados (numeración física del header; GPIO17 es el pin 11 y el pin 9 es tierra):

| Señal | Pin físico | BCM |
|---|---|---|
| Señal al zumbador (valor por defecto de `buzzer.line`) | 11 | GPIO17 |
| Tierra (GND) | 9 | — |
| 5 V (solo con el transistor y un zumbador de 5 V) | 2 | — |
| 3,3 V (solo con el transistor y un zumbador de 3,3 V) | 1 | — |

**Opción A: directo (zumbador de menos de ~8 mA y de 3,3 V)**

| Desde | Hasta |
|---|---|
| Pin 11 (GPIO17) | patita **+** del zumbador |
| Patita **−** del zumbador | Pin 9 (GND) |
| Resistencia de 10 kΩ | entre el pin 11 y el pin 9 (mantiene el pin en bajo cuando nadie lo maneja) |

**Opción B: con transistor NPN (recomendada)**

| Desde | Hasta |
|---|---|
| Pin 11 (GPIO17) | resistencia de 1 kΩ → **base** del transistor |
| **Emisor** del transistor | Pin 9 (GND) |
| **Colector** del transistor | patita **−** del zumbador |
| Patita **+** del zumbador | Pin 2 (5 V) o pin 1 (3,3 V), según la tensión del zumbador |
| Resistencia de 10 kΩ | entre la base y GND |

Verifique la polaridad del zumbador (la patita larga o marcada con «+» va al positivo) y el pinout de su
transistor en la hoja de datos antes de energizar. Los módulos de zumbador «con transistor incluido»
(placas de tres pines) pueden sonar con nivel **bajo**: si el suyo lo hace, ponga `"activeHigh": false`.

Cuando el programa no está sonando, `gpioset` ya liberó el pin y la documentación de libgpiod solo
garantiza que vuelve a su estado por defecto (no garantiza el nivel); la resistencia de 10 kΩ evita que
el pin quede flotando y el zumbador suene solo.

## Instalación en la Raspberry Pi

Pasos sobre Raspberry Pi OS Bookworm de 64 bits, con un usuario administrador (`sudo`).

### 1. Paquetes: Node y `gpiod`

```bash
sudo apt update
sudo apt install -y nodejs gpiod jq curl
node --version        # Bookworm: v18.20.4
gpioset --version     # Bookworm: v1.6.3
gpiodetect            # debe listar un chip con la etiqueta pinctrl-rp1
```

Qué se verificó y qué no:

- El paquete `nodejs` de Debian Bookworm es la **18.20.4** y `gpiod` es la **1.6.3**
  ([nodejs](https://packages.debian.org/bookworm/nodejs), [gpiod](https://packages.debian.org/search?keywords=gpiod&searchon=names&suite=all&section=all)).
  Raspberry Pi OS toma estos paquetes de Debian, pero **no se comprobó en una Pi** que no los reemplace.
- El programa declara `node >=18` (`package.json`), pero Node 18 ya no tiene soporte del proyecto Node.js
  y la suite de tests de CI corre con Node 20.11.1; **en Node 18 los tests no se ejecutaron**. Para una
  versión vigente se puede usar el binario oficial: descargue `node-vXX.YY.Z-linux-arm64.tar.xz` y
  `SHASUMS256.txt` de <https://nodejs.org/dist/latest-v22.x/> (el nombre existe en ese índice), compruebe
  `sha256sum -c --ignore-missing SHASUMS256.txt`, descomprímalo en `/opt/node`, cree el enlace
  `sudo ln -s /opt/node/bin/node /usr/local/bin/node` y cambie `ExecStart` de la unidad a
  `/usr/local/bin/node`. No instale Node bajo `/home` (la unidad usa `ProtectHome=yes`).
- `gpiodetect` en Bookworm usa libgpiod **v1**; Debian Trixie trae **v2** (2.2.1). El programa detecta la
  versión con `gpioset --version` y usa la sintaxis correspondiente (`--chip <chip> <línea>=<valor>` en v2;
  `--mode=signal <chip> <línea>=<valor>` en v1). Lo que **no** se pudo comprobar es la salida de
  `gpioset --version` en v1 en una Pi real; si no se entiende, el zumbador se desactiva y lo avisa.
- Chip del header de la Pi 5: es el que `gpiodetect` etiqueta `pinctrl-rp1` (RP1). Su número **no es
  fijo**: era `gpiochip4` en los kernels iniciales y pasó a `gpiochip0` en kernels posteriores
  ([raspberrypi/linux#6144](https://github.com/raspberrypi/linux/pull/6144), integrado en `rpi-6.6.y` en
  agosto de 2024). Por eso el programa **busca el chip por la etiqueta** y no por el número; si no la
  encuentra, se fija a mano con `buzzer.chip`.

### 2. Usuario del servicio y carpetas

```bash
# Usuario sin shell ni home, con acceso a /dev/input (lector) y /dev/gpiochip* (zumbador)
sudo useradd --system --no-create-home --shell /usr/sbin/nologin --groups input,gpio menta-qr

sudo install -d -o root -g root -m 755 /opt/menta-qr-reader
sudo install -d -o root -g root -m 755 /etc/menta-qr-reader
```

Los grupos `input` y `gpio` existen en Raspberry Pi OS (no se comprobó en una instalación nueva); si
`useradd` se queja de que falta alguno, cree el grupo o revise `getent group input gpio`.

### 3. Copiar el código

No hace falta `npm install` (el paquete no tiene dependencias). Desde su computadora, con el repositorio
clonado:

```bash
rsync -a infra/qr-reader/ <usuario>@<ip-de-la-pi>:/tmp/menta-qr-reader/
```

y en la Pi:

```bash
cd /tmp/menta-qr-reader
sudo cp -r bin src lib package.json /opt/menta-qr-reader/
sudo chown -R root:root /opt/menta-qr-reader        # el servicio solo puede leer el código
```

Para actualizar, repita la copia y ejecute `sudo systemctl restart menta-qr-bridge`.

### 4. Registrar el lector en la API

Cada lector tiene su propio dispositivo y su propia credencial (`secret`), que **se muestra una sola vez**.
El registro lo hace un usuario `ADMIN` con
`POST /api/v1/admin/physical/devices` (cuerpo: `name` y `location` obligatorios, `expiresAt` opcional;
responde `201` con `{"device": {"id", "name", "location", "status", "expiresAt", …}, "secret": "…"}`).
Si se pone `expiresAt`, al llegar esa fecha el check-in responde `DEVICE_EXPIRED`; déjelo vacío salvo
que quiera forzar un recambio periódico.

**Nunca pegue el secreto, la contraseña ni el token de administrador en un chat, un ticket, un commit o
la línea de comandos.** Los pasos siguientes los leen sin eco y los pasan por entrada estándar, de modo
que no quedan en el historial del shell. En la Pi (reemplace `API` por la URL real, `https`):

```bash
API=https://api.ejemplo.test
read -rp  'Email del administrador: '  ADMIN_EMAIL
read -rsp 'Contraseña (no se muestra): ' ADMIN_PASSWORD; echo

# Token de acceso del administrador (dura 15 minutos)
ACCESS_TOKEN=$(jq -n --arg e "$ADMIN_EMAIL" --arg p "$ADMIN_PASSWORD" '{email:$e,password:$p}' \
  | curl -fsS -X POST "$API/api/v1/auth/login" -H 'Content-Type: application/json' -d @- \
  | jq -r .access_token)
unset ADMIN_PASSWORD

# Alta del dispositivo: la respuesta (con el secreto) queda en un archivo 0600 de su usuario
umask 077
RESP=$(mktemp)
printf 'Authorization: Bearer %s' "$ACCESS_TOKEN" \
  | curl -fsS -X POST "$API/api/v1/admin/physical/devices" -H @- -H 'Content-Type: application/json' \
      -d '{"name":"Lector puerta principal","location":"Entrada"}' -o "$RESP"
unset ACCESS_TOKEN

# Archivo de configuración: 0600 y dueño menta-qr desde que se crea
sudo install -m 600 -o menta-qr -g menta-qr /dev/null /etc/menta-qr-reader/config.json
jq --arg url "$API" '{apiBaseUrl: $url, deviceId: .device.id, deviceToken: .secret,
                      buzzer: {enabled: true, line: 17}}' "$RESP" \
  | sudo tee /etc/menta-qr-reader/config.json > /dev/null
shred -u "$RESP"
```

Si algo falla después del `POST`, el secreto sigue en `$RESP`: no lo pierda (si se perdió, se rota; ver
«Rotación del secreto»). Esos pasos se probaron contra un servidor falso (no contra la API real). Para
revisar el resultado sin mostrar el secreto: `sudo jq 'del(.deviceToken)' /etc/menta-qr-reader/config.json`.

### 5. Servicio `systemd`

```bash
sudo cp /tmp/menta-qr-reader/systemd/menta-qr-bridge.service /etc/systemd/system/
sudo systemd-analyze verify /etc/systemd/system/menta-qr-bridge.service   # no debe imprimir errores
sudo systemctl daemon-reload
sudo systemctl enable --now menta-qr-bridge
systemctl status menta-qr-bridge
journalctl -u menta-qr-bridge -f
```

La unidad ([`systemd/menta-qr-bridge.service`](systemd/menta-qr-bridge.service)) corre como `menta-qr`
con los grupos `input` y `gpio`, lee `/etc/menta-qr-reader/config.json`, registra en `journald` y:

| Directiva | Para qué |
|---|---|
| `Restart=on-failure`, `RestartSec=10` | El programa sale con código `1` ante un error fatal del lector (por diseño); `systemd` lo reinicia |
| `StartLimitIntervalSec=300`, `StartLimitBurst=5` | Un `EACCES` permanente no reinicia a toda velocidad: a los 5 fallos en 5 minutos queda en `failed` (corrija y use `systemctl reset-failed menta-qr-bridge && systemctl start menta-qr-bridge`) |
| `RestartPreventExitStatus=64 78` | Una opción o una configuración inválidas no se reintentan: repetirlas no las arregla |
| `NoNewPrivileges`, `CapabilityBoundingSet=` (vacío), `ProtectSystem=strict`, `ProtectHome`, `PrivateTmp`, `ProtectKernel*`, `ProtectControlGroups`, `RestrictNamespaces`, `LockPersonality`, `RestrictSUIDSGID`, `UMask=0077` | Endurecimiento conservador: el servicio no puede escribir en el sistema ni elevar privilegios |
| `DevicePolicy=closed` + `DeviceAllow=char-input rw` + `DeviceAllow=char-gpiochip rw` | Solo los dispositivos de `/dev/input` y `/dev/gpiochip*` (más `/dev/null`, `/dev/urandom`…). **No** se usa `PrivateDevices=`: ocultaría `/dev/input` y los GPIO |

Cómo se validó la unidad, con honestidad:

- Cada directiva existe en systemd 252 (el de Bookworm) según su página de manual; los nombres de grupo
  `input` y `gpiochip` de `DeviceAllow` corresponden a las entradas de `/proc/devices` (en `DeviceAllow` no
  se admiten comodines en rutas, por eso se usan grupos). Un test estático comprueba que las directivas
  clave estén y que no haya secretos (`npm test`).
- **`systemd-analyze` no estaba disponible** donde se escribió (macOS): la unidad **no se verificó** con
  `systemd-analyze verify` ni se arrancó. Hágalo en la Pi: el comando de arriba, `systemctl status` y
  `systemctl show menta-qr-bridge -p DeviceAllow -p DevicePolicy`. Compruebe también
  `grep -E ' (input|gpiochip)$' /proc/devices` (deben aparecer ambos) y que el lector y el zumbador
  funcionan con el servicio corriendo. Si algo queda bloqueado, el síntoma es `EACCES`/`Permission denied`
  en el registro.
- `RestrictAddressFamilies` incluye `AF_NETLINK` por precaución con la resolución de nombres; no se
  probó sin él.

## Configuración

Archivo JSON con permisos `0600` y dueño `menta-qr`. La ruta se pasa con `--config <ruta>` o con la
variable de entorno `QR_READER_CONFIG` (el argumento gana). Hay un ejemplo con valores de relleno en
[`config.example.json`](config.example.json):

```json
{
  "apiBaseUrl": "https://api.ejemplo.test",
  "deviceId": "00000000-0000-0000-0000-000000000000",
  "deviceToken": "REEMPLAZAR-con-el-valor-que-muestra-el-alta-del-dispositivo",
  "buzzer": { "enabled": true, "line": 17 }
}
```

| Campo | Obligatorio | Descripción |
|---|---|---|
| `apiBaseUrl` | sí | URL base de la API. Debe ser `https`; `http` solo se acepta para `127.0.0.1`, `localhost` o `::1`. Sin usuario, query ni fragmento |
| `deviceId` | sí | UUID del dispositivo registrado en `POST /api/v1/admin/physical/devices` |
| `deviceToken` | sí | Credencial del dispositivo (se muestra una sola vez al registrarlo o rotarlo) |
| `requestTimeoutMs` | no | Timeout por pedido, 1–60000 (default `5000`) |
| `conflictRetryDelayMs` | no | Espera antes del único reintento por `409`, 0–10000 (default `500`) |
| `duplicateWindowMs` | no | Ventana de doble lectura, 0–60000 (default `2000`; `0` la desactiva) |
| `devicePath` | no | Dispositivo `/dev/input/eventX` del GM65; si se omite se detecta solo |
| `buzzer.enabled` | no | `true` activa el zumbador por GPIO (default `false`: solo se escribe en el registro) |
| `buzzer.line` | con `enabled` | Número **BCM** del GPIO, entero de 0 a 27 (ej. `17` = pin físico 11) |
| `buzzer.chip` | no | Fija el chip GPIO (`"gpiochip4"`, `"4"` o `"/dev/gpiochip4"`). Si se omite se busca el que `gpiodetect` etiqueta `pinctrl-rp1` |
| `buzzer.activeHigh` | no | `true` (default): el zumbador suena con el pin en alto. `false`: suena con el pin en bajo |
| `buzzer.patterns` | no | Reemplaza uno o más patrones: `{"accepted": [150], "rejected": [120,120,120,120,120], "offline": [900]}` (ver «Sonidos de la puerta») |

El programa **se niega a arrancar** (código `78`) si el archivo tiene algún permiso para grupo u otros
(aparece `chmod 600 <ruta>` en el error), si falta un campo obligatorio, si hay un campo desconocido, si
`buzzer` está mal formado o si la URL no es `https`. Ningún mensaje de error ni línea de registro incluye
la credencial: el objeto de configuración la guarda como propiedad no enumerable (no sale en
`JSON.stringify`, `util.inspect` ni `String()`) y el registro enmascara cualquier aparición como
`[REDACTED]`.

### Política de fallos del zumbador

El zumbador es un complemento: **nunca rompe ni demora un check-in**.

- Los sonidos se encolan y se reproducen **de a uno, en orden**: dos escaneos seguidos no mezclan sus
  pitidos. La cola está acotada (8 patrones esperando): una ráfaga descarta los sobrantes y lo avisa una
  vez (`buzzer_queue_full`).
- Cada pitido es un proceso corto (`timeout … gpioset …`, sin shell, con argumentos numéricos validados)
  que nunca bloquea el event loop de Node. Si el propio programa muere sin avisar, `timeout` igual
  corta el pitido a su hora y el pin queda libre.
- Si falta `gpiod`/`gpioset`, `gpiodetect` no encuentra el chip, o el usuario no tiene permiso sobre
  `/dev/gpiochip*`, se escribe **un** aviso en español con la pista (instalar `gpiod`, agregar el
  usuario al grupo `gpio`, fijar `buzzer.chip`) y el programa sigue funcionando sin sonido. Un fallo al
  sonar se vuelve a avisar solo si reaparece después de un sonido correcto.
- Al apagar (`SIGTERM`/`SIGINT`) se corta el pitido en curso, se descarta la cola y el pin queda libre
  (zumbador en silencio) antes de salir.

## Probar sin un alumno real

1. **Zumbador solo**, sin el puente (el servicio puede estar detenido). `gpiodetect` indica el chip y
   `gpioset --version` la versión; `timeout` sale con `124` al cumplirse el tiempo, es lo normal:

   ```bash
   gpiodetect
   sudo -u menta-qr timeout 1 gpioset --mode=signal gpiochip4 17=1   # libgpiod v1 (Bookworm)
   sudo -u menta-qr timeout 1 gpioset --chip gpiochip4 17=1          # libgpiod v2
   ```

   Debe sonar un segundo. Si no, revise el cableado y `activeHigh`.
2. **Rechazo** (tres pitidos): escanee un QR con la forma correcta pero datos inventados, por ejemplo
   `qr:11111111-1111-4111-8111-111111111111:22222222-2222-4222-8222-222222222222:prueba:1893456000`.
   La API lo rechaza (el código exacto depende del orden de sus validaciones; en el registro debe verse
   `category=rejected`) y **no registra asistencia**. Puede generarlo en pantalla con
   `sudo apt install qrencode` y `qrencode -t ANSIUTF8 '<texto>'` (no se probó que el GM65 lea un QR
   dibujado en una terminal; una imagen en el celular o impresa es más confiable).
3. **Sin conexión** (un pitido largo): con el servicio detenido, ponga temporalmente una `apiBaseUrl`
   que no responda (p. ej. `https://127.0.0.1:9`; use `sudo -e` para no tocar los permisos) o desconecte
   la red, escanee cualquier QR válido de forma y restaure la configuración.
4. **Aceptado** (un pitido corto): solo con un QR real de un alumno con cupo en una clase dentro de su
   ventana de ingreso (**registra asistencia de verdad**; úselo con un alumno de prueba).

## Operación y registro

```bash
journalctl -u menta-qr-bridge -f          # seguir el registro
journalctl -u menta-qr-bridge --since today
```

Cada línea es una sola línea `clave=valor`. `info` va a stdout; `warn` y `error`, a stderr (ambos a
`journald`):

```
ts=2026-12-27T20:15:30.123Z level=info event=start config=/etc/menta-qr-reader/config.json deviceId=… api=https://… devicePath=auto buzzer=gpio17 node=v18.20.4
ts=2026-12-27T20:15:30.250Z level=info event=buzzer_ready chip=gpiochip4 line=17 libgpiod=1
ts=2026-12-27T20:15:41.870Z level=info event=check_in index=1 session=<uuid> qr=9f2c41ab category=accepted code=CHECKED_IN attempts=1
ts=2026-12-27T20:15:41.871Z level=info event=notify category=accepted code=CHECKED_IN msg="Ingreso registrado"
```

`qr` es una huella corta (8 hex del SHA-256) del texto leído, solo para correlacionar; nunca se
registra el QR completo, el `studentId` ni la credencial.

### Ejecutar a mano (sin `systemd`)

```bash
cd infra/qr-reader
node bin/qr-bridge.js --config /etc/menta-qr-reader/config.json
# equivalente: QR_READER_CONFIG=/etc/menta-qr-reader/config.json npm start
```

El usuario necesita leer `/dev/input/event*` (grupo `input`) y, con el zumbador, `/dev/gpiochip*` (grupo
`gpio`). Ctrl+C o `SIGTERM` apagan el programa de forma ordenada, esperando los check-ins en curso.
Códigos de salida: `0` apagado normal, `1` error fatal del lector (p. ej. sin permiso sobre el
dispositivo), `64` opción inválida, `78` configuración inválida.

## Problemas frecuentes

| Síntoma | Causa probable | Qué hacer |
|---|---|---|
| `event=reader_fatal error=EACCES` y el servicio reinicia | El usuario no puede leer `/dev/input/event*` | `sudo usermod -aG input menta-qr`, `sudo systemctl restart menta-qr-bridge`. Si llegó a `failed` por reintentos: `sudo systemctl reset-failed menta-qr-bridge && sudo systemctl start menta-qr-bridge` |
| `event=reader_reconnecting device=null` repetido | No se encuentra el lector | Revise el cable USB y `ls /dev/input/by-id`; fije `devicePath` si hay varios teclados |
| Sale con código `78` (`config_error`) | Permisos distintos de `0600`, dueño equivocado, JSON inválido o un campo mal formado | Lea el mensaje: `sudo chown menta-qr:menta-qr` y `sudo chmod 600` sobre el archivo |
| `event=buzzer_unavailable` | Falta `gpiod`, `gpiodetect` no ve el chip `pinctrl-rp1` o la versión es ilegible | `sudo apt install gpiod`; ejecute `gpiodetect` y, si no aparece `pinctrl-rp1`, fije `buzzer.chip` |
| `event=buzzer_error reason=permission_denied` | `menta-qr` no está en el grupo `gpio` o `DeviceAllow` bloquea `gpiochip` | `sudo usermod -aG gpio menta-qr` y reinicie; compruebe `grep gpiochip /proc/devices` |
| No suena nada pero el registro dice `notify` | Cableado, polaridad, zumbador pasivo o `activeHigh` equivocado | Pruebe el zumbador solo (sección «Probar sin un alumno real»); use un zumbador **activo** |
| Suena solo el pitido del módulo, nunca el nuestro | El zumbador del GPIO no está conectado o el servicio no corre | `systemctl status menta-qr-bridge`; el pitido del GM65 solo dice «leí un código» |
| Pitido largo (`category=offline`) | La API no respondió: red, DNS, TLS o timeout | `curl -sSI <apiBaseUrl>` desde la Pi; revise el cable de red |
| Pitido largo y fallos de TLS aunque haya red | Reloj de la Pi atrasado (tras un corte de luz y sin batería de RTC, hasta que NTP sincronice) | `timedatectl`; espere la sincronización (`System clock synchronized: yes`) |
| Tres pitidos con `code=CHECK_IN_RATE_LIMITED` o `RATE_LIMITED_LOCAL` | Se agotó el presupuesto de la API (60/min por dispositivo, 120/min por IP compartida) o se está dentro de la espera de `Retry-After` | Espere unos segundos; si ocurre con poco tráfico, revise si otro dispositivo comparte la IP |
| Tres pitidos con `INVALID_DEVICE_TOKEN` | `deviceId`/`deviceToken` incorrectos o secreto rotado | Corrija la configuración o rote el secreto |
| Tres pitidos con `DEVICE_REVOKED` o `DEVICE_EXPIRED` | El dispositivo se revocó o venció | Hay que **registrar otro dispositivo** (no se puede rotar uno revocado) |
| Tres pitidos con `EXPIRED_QR_CREDENTIAL` / `OUTSIDE_CHECK_IN_WINDOW` | El QR del alumno venció (dura 60 s) o la clase no está en su ventana | Pedir al alumno que actualice el QR; revisar el horario de la clase |
| `event=duplicate_ignored` | El GM65 entregó el mismo código dos veces seguidas | Es normal; no se vuelve a llamar a la API |

## Respaldo manual

Si el lector falla (sin sonido, sin red, Pi apagada, servicio caído), el alumno le pide el ingreso a la
recepcionista, que lo registra a mano desde su PC en **`/gestion/recepcion`** (check-in manual, ya
existente). La recepcionista no opera el lector en el uso normal. Un rechazo (tres pitidos) y un
«sin conexión» (pitido largo) se resuelven igual: el motivo exacto queda en el registro
(`journalctl`), y el alumno puede ver el estado de su asistencia en la app.

## Rotación del secreto y revocación

- **Rotar** (`POST /api/v1/admin/physical/devices/{deviceId}/rotate-secret`, solo `ADMIN`, responde `200`
  con el secreto nuevo, también **una sola vez**): el secreto anterior **deja de valer de inmediato**. El
  código de la API no prevé ningún período de gracia, así que entre la rotación y el reinicio del
  servicio el lector responde `INVALID_DEVICE_TOKEN`: haga todo seguido. No se puede rotar un dispositivo
  `REVOKED` (`409 DEVICE_REVOKED`); un dispositivo vencido (`DEVICE_EXPIRED`) sí se puede rotar, pero su
  `expiresAt` no cambia: hay que registrar uno nuevo.
- Con `ACCESS_TOKEN` obtenido como en el paso 4 y `DEVICE_ID` igual al `deviceId` de la configuración:

  ```bash
  DEVICE_ID=<deviceId de la configuración>
  umask 077
  RESP=$(mktemp)
  printf 'Authorization: Bearer %s' "$ACCESS_TOKEN" \
    | curl -fsS -X POST -H @- "$API/api/v1/admin/physical/devices/$DEVICE_ID/rotate-secret" -o "$RESP"
  unset ACCESS_TOKEN
  sudo install -m 600 -o menta-qr -g menta-qr /dev/null /etc/menta-qr-reader/config.json.new
  jq --slurpfile cfg <(sudo cat /etc/menta-qr-reader/config.json) '$cfg[0] + {deviceToken: .secret}' "$RESP" \
    | sudo tee /etc/menta-qr-reader/config.json.new > /dev/null
  sudo mv /etc/menta-qr-reader/config.json.new /etc/menta-qr-reader/config.json
  shred -u "$RESP"
  sudo systemctl restart menta-qr-bridge
  ```

  Si el `POST` funcionó y un paso posterior falló, el secreto está solo en `$RESP`; si se perdió, vuelva
  a rotar. Esos pasos se probaron contra un servidor falso, no contra la API real.
- **Revocar** (`POST …/devices/{deviceId}/revoke`) es definitivo: el dispositivo no se puede reactivar ni
  rotar; se registra otro. Hágalo si se perdió o robó la Pi, y detenga el servicio.

## Silenciar el pitido del GM65

El módulo se configura **escaneando códigos de barras de su manual** (no se puede cambiar por software en
modo HID). Busque en el manual del GM65 (o del módulo equivalente de su proveedor) la sección del
zumbador / sonido de lectura, que suele tener códigos para desactivarlo o dejarlo fijo; también puede
tener un LED bicolor que se puede dejar encendido. **No se pudo verificar el manual del GM65 durante esta
tarea**, así que los códigos exactos no se incluyen aquí: escanee los del manual de su lote. Si prefiere
mantener el pitido del módulo, sepa que ocurre en cada decodificación, antes de la respuesta de la API, y
no indica aceptación.

## Qué NO hacer

- **No conecte un molinete, cerradura o relé** a este programa. El QR actual lleva una firma
  determinista sin secreto (formato provisorio): cualquiera puede construir un QR válido de forma para un
  alumno con cupo. Antes de accionar nada físico, el QR debe firmarse con HMAC (#892) y el ADR-0050 debe
  revisarse (decisión 11).
- No pegue el `deviceToken`, la contraseña ni el token de administrador en chats, tickets, commits ni en
  la línea de comandos; no deje el archivo de configuración con permisos distintos de `0600`.
- No ejecute el servicio como `root` ni abra puertos: el programa solo hace pedidos salientes.
- No desactive la verificación TLS ni use `http` fuera de `localhost`.
- No comparta un mismo dispositivo/secreto entre dos lectores: cada lector se registra por separado y se
  revoca por separado.
- No use un zumbador pasivo ni conecte un consumo mayor a ~8 mA directo al pin.
- No pruebe «aceptado» con el QR de un alumno que no sabe que se le va a registrar asistencia.

## Resultado de cada respuesta

| Respuesta de la API | `code` | Categoría | Mensaje |
|---|---|---|---|
| `201` | `CHECKED_IN` | `accepted` | Ingreso registrado |
| `200` (replay idempotente) | `ALREADY_CHECKED_IN` | `accepted` | El ingreso ya estaba registrado |
| `403` | `CAPACITY_ASSIGNMENT_REQUIRED` | `rejected` | El alumno no tiene un cupo confirmado para esta clase |
| `400` | `INVALID_QR_CREDENTIAL` | `rejected` | QR inválido: está mal formado o no corresponde a esta clase |
| `410` | `EXPIRED_QR_CREDENTIAL` | `rejected` | QR vencido: el alumno tiene que actualizarlo en la app |
| `403` | `OUTSIDE_CHECK_IN_WINDOW` | `rejected` | Fuera del horario de ingreso de la clase |
| `403` | `SESSION_CANCELLED` | `rejected` | La clase fue cancelada |
| `404` | `SESSION_NOT_FOUND` | `rejected` | La clase no existe |
| `401` | `INVALID_DEVICE_TOKEN` | `rejected` | Credencial del lector inválida: revisá `deviceId` y `deviceToken` de la configuración |
| `401` | `DEVICE_REVOKED` | `rejected` | El lector fue revocado: hay que registrarlo de nuevo |
| `401` | `DEVICE_EXPIRED` | `rejected` | La credencial del lector venció: hay que registrarlo de nuevo |
| `409` (tras el reintento) | `ALREADY_PROCESSING` | `rejected` | El ingreso se está procesando en otro lector: probá de nuevo en unos segundos |
| `400` | `INVALID_REQUEST` | `rejected` | La API rechazó la solicitud por datos inválidos |
| `429` | `CHECK_IN_RATE_LIMITED` | `rejected` | Demasiados intentos, esperá N s antes de volver a escanear |
| `503` | `CHECK_IN_DEGRADED` | `rejected` | Servicio de check-in no disponible por el momento, reintentá en N s |
| Sin respuesta (red, DNS, timeout) | `OFFLINE` | `offline` | Sin conexión con la API: el ingreso NO se registró. Pedí el ingreso a la recepción |
| Cualquier otro estado o código | el `code` de la API, o `HTTP_<estado>` | `rejected` | Respuesta inesperada de la API (HTTP `<estado>`, `<code>`) |
| Texto que no es un QR de ingreso (local) | `INVALID_QR_FORMAT` | `rejected` | QR con formato inválido |
| Dentro de una espera de `Retry-After` (local) | `RATE_LIMITED_LOCAL` | `rejected` | Demasiados intentos, esperá |

Cada categoría hace sonar su patrón (ver «Sonidos de la puerta»).

## Origen del código

`lib/` y `test/` se copiaron del repositorio
[`node-gm65-qr-reader`](https://github.com/urrestarazu-alejandro/node-gm65-qr-reader)
(licencia MIT, mismo autor) en el commit `975585f` (merge cuyo árbol es idéntico al de `32868d5`),
según la decisión 10 del ADR-0050.

- Copiados: `lib/keymap.js`, `lib/reader.js`, `lib/domain/*`, `lib/infrastructure/*` y todos los
  archivos de `test/`.
- No copiados: el CLI `gm65.js` (el puente tiene su propio punto de entrada, `bin/qr-bridge.js`),
  su README, `CLAUDE.md`, `.gitignore` y `.idea/`.

**Desde ahora esta copia es la fuente de verdad** dentro de este repositorio: no se sincroniza con
el repositorio externo y los cambios se hacen aquí, junto con el contrato del check-in.

### Divergencias respecto al commit `975585f`

- `test/reader.test.js` y `test/domain/ScanBuffer.test.js` ya no son una copia literal. Varios tests
  dejaban un `bufferTimeout` de 60 s pendiente (agregaban caracteres sin llegar a `flush()`, `clear()`
  ni `stop()`), y ese timer mantenía vivo el proceso: `npm test` tardaba ~60 s. Ahora cada lector y
  cada buffer creado en un test se detiene (`stop()`/`clear()`) en un `afterEach`. `lib/` no cambió: ya
  limpiaba el timer en `stop()` y `clear()`. La suite tarda unos pocos segundos.

## Estructura

```
infra/qr-reader/
├── bin/qr-bridge.js    # punto de entrada: configuración → lector GM65 → puente (+ zumbador)
├── src/                # config, qr, client, outcome, bridge, logger, notifier, buzzer (sin hardware)
├── lib/                # lector GM65 (copiado, ver «Origen del código»)
├── systemd/            # menta-qr-bridge.service (se instala en /etc/systemd/system/)
└── test/               # un archivo de test por módulo; test/helpers/ simula la API y las herramientas GPIO
```

## Tests

```bash
cd infra/qr-reader
npm test
```

Usa el runner nativo de Node (`node --test`, sin dependencias npm; requiere Node 18 o superior, probado
con Node 24 localmente y con Node 20.11.1 en CI). El cliente se prueba contra un servidor HTTP local; el
zumbador, con un ejecutor de comandos falso y con `gpiodetect`/`gpioset`/`timeout` falsos en el `PATH` de
un proceso real; el lector, con un archivo de eventos en lugar de `/dev/input`. **Ningún test necesita
hardware ni toca un GPIO real.** El job de CI `qr-reader-tests` los ejecuta solo cuando cambia algo bajo
`infra/qr-reader/`.
