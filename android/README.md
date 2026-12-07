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

Para no dejar las contraseñas en el historial del shell:

```bash
export MENTA_UPLOAD_STORE_FILE="<ruta-fuera-del-repo>/menta-upload.jks"
export MENTA_UPLOAD_KEY_ALIAS="<alias-de-la-clave>"
read -rs MENTA_UPLOAD_STORE_PASSWORD && export MENTA_UPLOAD_STORE_PASSWORD
read -rs MENTA_UPLOAD_KEY_PASSWORD && export MENTA_UPLOAD_KEY_PASSWORD
```

## 3. Generar el AAB

1. Subí `versionCode` (y `versionName` si corresponde) según la política de abajo.
2. Desde la raíz del repositorio:

   ```bash
   ./gradlew :android:bundleRelease
   ```

3. El resultado es `android/build/outputs/bundle/release/android-release.aab`. El
   `mapping.txt` de R8 viaja dentro del AAB (`BUNDLE-METADATA/.../proguard.map`), así que Play
   Console desofusca los crashes solo; no hace falta subirlo aparte.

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

1. Play Console → la app → **Testing → Internal testing → Create new release**.
2. Subí el `.aab` y completá las notas de la versión.
3. Guardá, revisá y lanzá la release a la pista interna; invitá a los testers por su lista de
   correos y probá con el enlace de instalación.

La alta de la cuenta, la activación de Play App Signing, la ficha y los formularios de la
consola son parte de #896 y #897; este documento cubre solo el artefacto. La parte de la
consola de Google Play está en [`docs/33-ANDROID-PUBLICACION-RUNBOOK.md`](../docs/33-ANDROID-PUBLICACION-RUNBOOK.md).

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
