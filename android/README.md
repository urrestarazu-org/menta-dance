# Android authentication custody

The Android client retains the access token only in the process memory of
`AuthSessionRepository`. It is never written to preferences, files, saved UI
state, analytics, crash reports, or logs.

The opaque refresh token is encrypted with a non-exportable AES-256-GCM key in
Android Keystore. The only persisted values are the ciphertext and its random
GCM nonce in private `SharedPreferences`; backup and device transfer are
disabled for the application. `replace()` and `clear()` use synchronous commits
so a completed rotation or logout leaves no previous plaintext copy.

## Lifecycle

- Refresh is sent only in `X-Refresh-Token` to `POST /api/v1/auth/refresh`.
- Login accepts credentials in its request body and reads its replacement refresh
  only from `X-Refresh-Token`; it follows the same encrypted persistence path.
- A successful rotation first persists the replacement refresh, then updates
  the in-memory access token. If local persistence fails, all local auth state
  is deleted and the user must sign in again; the previous refresh is never
  retried.
- Logout always clears local access and refresh material in `finally`, even
  when remote revocation fails.
- API errors are accepted as `application/problem+json` and classified by the
  `code` member only. For `429`, `Retry-After` is retained as a number of
  seconds. Response details, headers, and tokens are never logged.

# Publicar una versión

Procedimiento para generar el AAB firmado que se sube a Google Play (#895, parte de #773).
La app se firma con una **upload key**; Google re-firma lo que se distribuye con la clave de
Play App Signing. Ningún secreto vive en el repositorio ni en el CI.

Lo que se sube a Play es un **AAB** (`.aab`), no un APK.

## Resumen: qué hacer y en qué orden

**La primera vez** (una sola vez en la vida de la app):

1. [Crear el keystore de subida](#1-crear-el-keystore-de-subida-una-sola-vez) y guardarlo.
2. Tener la cuenta de Play Console y la app creada con el paquete `com.menta.android`
   (ver [`docs/33-ANDROID-PUBLICACION-RUNBOOK.md`](../docs/33-ANDROID-PUBLICACION-RUNBOOK.md), secciones 2 y 3).
3. Seguir los pasos 2 a 5 de abajo.

**Cada versión nueva**:

1. Subir `versionCode` (y `versionName` si corresponde) según la
   [política de versionado](#política-de-versionado).
2. [Definir las variables de firma](#2-variables-de-entorno) en la terminal.
3. [Generar el AAB](#3-generar-el-aab).
4. [Comprobarlo](#4-comprobar-el-aab-antes-de-subirlo).
5. [Subirlo a la pista interna](#5-subirlo-a-play-pista-de-prueba-interna).

**Qué necesitás en la máquina**: el JDK (trae `keytool` y `jarsigner`), el SDK de Android que
ya usa `./gradlew`, y `bundletool` (`brew install bundletool`) para probar el AAB en un celular.

## 1. Crear el keystore de subida (una sola vez)

Se crea **fuera del repositorio** (por ejemplo en `~/.menta/`), con valores propios en lugar
de los marcadores `<...>`:

```bash
keytool -genkeypair -v \
  -keystore <ruta-fuera-del-repo>/menta-upload.jks \
  -storetype PKCS12 \
  -alias <alias-de-la-clave> \
  -keyalg RSA -keysize 2048 -validity 10000
```

`keytool` pide las contraseñas y los datos del certificado. Con `PKCS12` la contraseña de la
clave y la del keystore son la misma (aunque se pida otra, se ignora); igual hay que
declarar las dos variables de entorno.

- Guardá el archivo `.jks`, el alias y las contraseñas en un **gestor de contraseñas** y hacé
  una **copia de respaldo fuera del repositorio y de esta máquina**.
- Nunca los subas a Git, ni a `gradle.properties`, ni a un workflow de CI sin una decisión aparte.
- Si se pierde la upload key y Play App Signing está activo, se pide a Google un
  **reinicio de la upload key** desde la Play Console. Sin Play App
  Signing, perderla impide actualizar la app para siempre.

**Si no te acordás del alias**: `keytool -list -keystore <ruta-fuera-del-repo>/menta-upload.jks`
pide la contraseña del keystore y muestra el alias de la clave. No muestra la contraseña de
la clave: esa no se puede recuperar.

## 2. Variables de entorno

`android/build.gradle.kts` lee la firma **solo** del entorno:

| Variable | Contenido |
|---|---|
| `MENTA_UPLOAD_STORE_FILE` | Ruta absoluta del `.jks` |
| `MENTA_UPLOAD_STORE_PASSWORD` | Contraseña del keystore |
| `MENTA_UPLOAD_KEY_ALIAS` | Alias de la clave |
| `MENTA_UPLOAD_KEY_PASSWORD` | Contraseña de la clave |

Comportamiento:

- **Ninguna definida** (el CI): `assembleRelease` y `bundleRelease` compilan **sin firmar**.
- **Las cuatro definidas**: el build `release` sale firmado.
- **Solo algunas**: Gradle falla al configurar y nombra las variables que faltan (nunca sus
  valores). Si `MENTA_UPLOAD_STORE_FILE` no apunta a un archivo, también falla.

Definilas **en la misma terminal en la que vas a correr Gradle** (las variables viven solo en
esa terminal y se pierden al cerrarla). Para no dejar las contraseñas en el historial del shell:

```bash
export MENTA_UPLOAD_STORE_FILE="<ruta-absoluta>/menta-upload.jks"
export MENTA_UPLOAD_KEY_ALIAS="<alias-de-la-clave>"
read -rs MENTA_UPLOAD_STORE_PASSWORD && export MENTA_UPLOAD_STORE_PASSWORD
read -rs MENTA_UPLOAD_KEY_PASSWORD && export MENTA_UPLOAD_KEY_PASSWORD
```

Cada `read -rs` espera que escribas la contraseña **sin mostrarla**: tipeala y terminá con
Enter. No hay mensaje que te lo indique. Con `PKCS12` las dos contraseñas son la misma.

Comprobá lo que no es secreto: `echo "$MENTA_UPLOAD_STORE_FILE"` debe mostrar la ruta del
`.jks`. No imprimas las contraseñas.

## 3. Generar el AAB

1. Subí `versionCode` (y `versionName` si corresponde) según la política de abajo. Play
   rechaza un `versionCode` ya usado.
2. Con las variables definidas (paso 2), desde la raíz del repositorio:

   ```bash
   ./gradlew :android:bundleRelease
   ```

3. El resultado es `android/build/outputs/bundle/release/android-release.aab`. Comprobá que
   existe: `ls -lh android/build/outputs/bundle/release/`. El `mapping.txt` de R8 viaja
   dentro del AAB (`BUNDLE-METADATA/.../proguard.map`), así que Play Console desofusca los
   crashes solo; no hace falta subirlo aparte.

Si Gradle falla nombrando variables, es que falta alguna de las cuatro (paso 2). Si compila
pero el AAB sale **sin firmar** (el paso 4 lo detecta), es que ninguna estaba definida en esa
terminal.

## 4. Comprobar el AAB antes de subirlo

```bash
# La firma es válida y es la de la upload key (compará la huella SHA-256 con la que
# figura en la Play Console, App integrity):
jarsigner -verify -verbose:summary android/build/outputs/bundle/release/android-release.aab
keytool -printcert -jarfile android/build/outputs/bundle/release/android-release.aab
```

`jarsigner` avisa que la cadena no es de confianza y que el certificado es autofirmado: es
esperable para una upload key. Un AAB **sin** `META-INF/*.SF` está sin firmar y Play lo rechaza.

Instalarlo en un dispositivo o emulador con `bundletool` (`brew install bundletool`). El
`.apks` se firma con el keystore de debug por defecto, no hace falta pasarle el de subida:

```bash
bundletool build-apks --bundle=android/build/outputs/bundle/release/android-release.aab \
  --output=/tmp/menta.apks --connected-device
bundletool install-apks --apks=/tmp/menta.apks
```

Luego hay que **recorrer a mano el flujo completo con el build de release**, porque R8 no se
verifica con tests JVM ni con el CI (no hay emulador): login, Mis sesiones, QR de acceso y
confirmación de ingreso, historial de asistencia y cierre de sesión (que debe pedir
credenciales de nuevo al reabrir la app). Una falla típica de R8 es un crash al abrir una
pantalla o al decodificar una respuesta del API; en ese caso agregá la regla mínima en
`proguard-rules.pro` con un comentario que diga qué clase se usa por reflexión.

## 5. Subirlo a Play (pista de prueba interna)

Antes: la app tiene que estar creada en la Play Console con el paquete `com.menta.android`
(no se puede cambiar después). Los textos de los menús pueden variar un poco según la consola.

1. Play Console → la app → **Testing → Internal testing**.
2. En la pestaña **Testers**, creá una lista de correos con las cuentas de Google que van a
   probar (empezá por la tuya) y asignala a la pista.
3. **Create new release** (la consola la titula «Crea una versión de prueba interna»). La
   primera vez te pide aceptar **Play App Signing**: aceptá; Google genera la clave de firma de
   la app y tu keystore queda como upload key.
4. En **Paquetes de aplicación** (*App bundles*) usá **Subir** o arrastrá el archivo
   `android/build/outputs/bundle/release/android-release.aab` (ruta relativa a la raíz del
   repositorio). Nunca un APK. Para ubicarlo en el Finder y arrastrarlo, desde la raíz del
   repositorio:

   ```bash
   open -R android/build/outputs/bundle/release/android-release.aab
   ```

   Cuando Google lo procese, comprobá que muestra el paquete `com.menta.android` y el
   `versionCode` y `versionName` que esperabas.
5. En **Detalles de la versión**:
   - **Nombre de la versión**: dejá el que propone la consola, con el formato
     `<versionCode> (<versionName>)`, por ejemplo `1 (0.1.0)`. Es una etiqueta interna para
     identificar la versión: no la ven los usuarios ni hace falta ponerle un número «beta». El
     carácter de versión previa ya lo da el `versionName` `0.x.y`; cambiar el número real
     exige regenerar el AAB (política de versionado).
   - **Notas de la versión**: el cuadro viene con una frase de ejemplo entre las etiquetas
     `<es-419>` y `</es-419>`. Reemplazá **solo la frase**, sin borrar las etiquetas. Máximo
     500 caracteres por idioma. En la pista interna solo las ven los testers. Para la primera:

     ```
     <es-419>
     Primera versión de prueba: inicio de sesión, tus próximas clases, QR de acceso con confirmación de ingreso e historial de asistencia.
     </es-419>
     ```

     En las versiones siguientes, **Copiar de una versión anterior** pega las notas previas
     para editarlas.
6. **Next / Siguiente** abre «Obtener vista previa y confirmar». Los **errores** bloquean el
   lanzamiento; las advertencias no. Resolvé los errores y lanzá la release a la pista interna.
   Con el AAB actual la consola muestra **una advertencia esperable**: «Este App Bundle
   contiene código nativo y no subiste símbolos de depuración». Se puede ignorar: el único
   código nativo es `libandroidx.graphics.path.so`, de una librería de AndroidX (Compose), no
   propio. Se comprueba con `unzip -l android/build/outputs/bundle/release/android-release.aab | rg '\.so$'`.
   Los símbolos solo servirían para depurar crashes nativos de código propio, que la app no tiene.
7. De la pestaña **Testers** copiá el enlace de inscripción y abrilo en el celular con la cuenta
   de Google del tester: instala la app desde Play.
8. Solo la primera vez: en la página de **Play App Signing** de la consola, comprobá que la
   huella SHA-256 de la upload key es la que mostró `keytool -printcert` en el paso 4.

La pista interna admite hasta 100 testers y la versión queda disponible en minutos. No cuenta
para los 14 días de la prueba cerrada de las cuentas personales: eso está en el runbook.

La alta de la cuenta, la activación de Play App Signing, la ficha y los formularios de la
consola son parte de #896 y #897; este documento cubre solo el artefacto. La parte de la
consola de Google Play está en [`docs/33-ANDROID-PUBLICACION-RUNBOOK.md`](../docs/33-ANDROID-PUBLICACION-RUNBOOK.md).

### Si algo falla

| Síntoma | Causa probable | Qué hacer |
|---|---|---|
| Gradle falla nombrando variables `MENTA_UPLOAD_*` | Falta alguna de las cuatro, o la ruta del `.jks` no existe | Definirlas en esa terminal (paso 2) |
| Play rechaza el AAB por estar sin firmar | Se generó sin las variables definidas | Definirlas y volver a generar (paso 3); comprobar con `jarsigner` |
| Play rechaza el `versionCode` | Ya se subió uno igual o mayor | Subir `versionCode` y regenerar (política de versionado) |
| Play dice que la firma no es la de la upload key | Se usó otro keystore | Usar el keystore correcto; si se perdió, pedir el reinicio de la upload key (runbook, sección 3.4) |

## Política de versionado

- **`versionCode`**: entero estrictamente creciente. Se suma **1 por cada subida** a Play, de
  cualquier pista, **aunque la subida anterior no se haya publicado**: Play rechaza un AAB
  con un `versionCode` que ya recibió y no permite bajarlo; si una subida falló o se descartó,
  la siguiente igual usa un número nuevo. Es el único criterio que usa Google para ordenar
  versiones.
- **`versionName`**: [SemVer](https://semver.org/lang/es/) `MAYOR.MENOR.PARCHE`; es lo que ve
  el usuario y no afecta a Play. Se sube cuando cambia lo que la app hace: parche para
  correcciones, menor para funciones nuevas, mayor para cambios incompatibles. Por ahora la
  versión de la app es **independiente** de los tags `vX.Y.Z` del repositorio
  ([`docs/16-CICD-PIPELINE.md`](../docs/16-CICD-PIPELINE.md)): esos tags versionan el API y el
  BFF, y `release.yml` no construye Android.
- **Dónde se cambian**: ambos siguen siendo **literales** en `defaultConfig` de
  `android/build.gradle.kts` (`versionCode = ...`, `versionName = "..."`). Se prefirió así a
  derivarlos de variables o de Git: es un cambio de dos líneas, visible en el PR de la subida,
  y mantiene el build reproducible y sin variables extra en el CI. Una subida = un commit que
  cambia esas líneas.
