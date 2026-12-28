# Pipeline CI/CD

## GitHub Actions y permisos

GitHub Actions es la única plataforma de CI/CD. El workflow de Pull Request usa
`contents: read` y no recibe secretos de despliegue ni `packages:write`. El de
release recibe permisos mínimos, incluido `packages:write`, y secretos sólo
mediante GitHub Secrets.

Todas las actions se fijan a un **SHA de commit completo**; dependencias,
plugins e imágenes se fijan a versiones exactas. No se permiten `latest`,
`master` ni rangos de versión.

### Imagen del runner

Todos los jobs usan `runs-on: ubuntu-24.04` y **no** `ubuntu-latest`. La etiqueta
`latest` es flotante: GitHub la migra a Ubuntu 26.04 de forma gradual entre el
2026-10-19 y el 2026-11-19 ([actions/runner-images#14748](https://github.com/actions/runner-images/issues/14748)),
y durante ese período el mismo workflow podría ejecutarse en dos sistemas
operativos distintos, con fallos intermitentes difíciles de diagnosticar.

**Estado de la prueba en 26.04 (2026-10-06, #439):** los 7 jobs de
`pr-develop.yml` pasaron en `ubuntu-26.04` (ShellCheck con su `apt-get install`,
Hadolint, Gitleaks, los jobs con Docker y el build de Gradle con Testcontainers),
sin diferencias. **No se probaron** los jobs de `pr-main.yml` (`full-build-and-test`,
`spotbugs`, `nginx-integration`, construcción de imágenes) ni `project-sync.yml`:
un PR contra `develop` no los ejecuta. Por eso la imagen sigue fijada en 24.04.

**Cómo actualizar la imagen:** cambiar el `runs-on` de los tres workflows a la
etiqueta nueva en un PR de prueba, revisar cada job y, en especial, los de
`pr-main.yml`, que solo se ejercitan contra `main`. Recién entonces mergear. Para
verificar que no quedó ninguna etiqueta flotante:

```bash
rg -n "ubuntu-latest" .github/workflows   # no debe devolver nada
```

## CI de Pull Request

En cada PR contra `develop` o `main`:

1. compilar backend, BFF y Android;
2. ejecutar Checkstyle, tests, JaCoCo, SonarCloud y ArchUnit;
3. construir assets Node/Tailwind con lockfile;
4. ejecutar Playwright, Gatling acordado y Trivy;
5. publicar resultados sin publicar artefactos ni desplegar.

Además, el job `gitleaks` corre en `pr-develop.yml` y en `pr-main.yml` (ver
[Detección de secretos](#detección-de-secretos)).

### Job `nginx-integration`

Corre solo en PRs a `main` (`pr-main.yml`). Compila los JAR, construye `menta-api:ci` y
`menta-bff:ci`, levanta `infra/docker/nginx/docker-compose.yml` completo y comprueba por
Nginx `/health`, `/api/actuator/health` y el header `X-Frame-Options`. Como solo corre en
el PR de release, un error de este stack no aparece en `develop` y llega recién cuando se
quiere publicar.

El job hace `cp .env.example .env` y levanta el compose con ese `--env-file`. `.env.example`
está pensado para correr la API en la máquina del desarrollador (`SMTP_HOST=localhost`), y
una variable definida en el `.env` le gana al default `${VAR:-valor}` del compose; dentro de
un contenedor, `localhost` es el propio contenedor. Por eso el compose de `nginx` **fija** los
hosts internos del stack y no los lee del `.env`: `SMTP_HOST: menta-mailpit` en la API y
`REDIS_HOST: menta-redis` en el BFF (#625, #627). Lo mismo vale para los secretos sin
default: la API exige `BILLING_BANK_TRANSFER_PROOF_TOKEN_SECRET` (#622) y el stack incluye
`mailpit` para que el indicador de correo de `/actuator/health` no dé DOWN (#623).

Al cambiar ese compose, probarlo como lo hace el CI: con `--env-file .env.example` (o uno
equivalente), no con las variables exportadas a mano, y con el stack levantado. Validar solo
con `docker compose config` no alcanza: pasaron tres PR (#624, #626, #628) hasta que el
stack quedó sano.

### Validación de contratos OpenAPI

El job `openapi-validation` de `pr-develop.yml` corre `redocly lint` (imagen
`redocly/cli` con versión fijada, nunca `latest`) sobre los 5 contratos de
`api/openapi/`: `auth-v1`, `billing-v1`, `catalog-v1`, `physical-v1` y
`virtual-v1`. Los errores rompen el job; los warnings (`info-license`,
`no-server-example.com`) quedan visibles pero no bloquean.

La lista de archivos es **explícita**: para validar un contrato nuevo hay que
agregarlo al comando `lint` del job. Si no, queda sin validar aunque el job
pase. Todo contrato debe declarar su `securitySchemes` y su `security` raíz,
con `security: []` en las operaciones públicas.

### Presupuesto de tiempo

El job `quick-build-and-test` de `pr-develop.yml` declara un presupuesto de
**<15 min**. El objetivo original (<5 min) dejó de ser realista: en 7 corridas
exitosas recientes, con el flujo anterior (`./gradlew clean build` sin caché de
build), el job tardó entre 5,6 y 12,2 min, casi todo en el paso de Gradle
(336–733 s, ≈95 % del job).

Flujo actual del job:

| Paso | Qué hace |
|---|---|
| `Set up JDK 21` | `actions/setup-java` (solo JDK, sin `cache`) |
| `Set up Gradle` | `gradle/actions/setup-gradle`: caché de Gradle User Home y validación del wrapper |
| `Run Checkstyle` | Las 14 tareas `checkstyleMain`/`checkstyleTest`, primero, para fallar rápido por estilo |
| `Build with Gradle` | `./gradlew build` (sin `clean`) |

`build` ya ejecuta tests unitarios, ArchUnit (corre dentro de `test`), Checkstyle
y los umbrales de cobertura JaCoCo, así que se eliminaron los pasos separados
`Run unit tests` y `Run architecture tests`. El segundo, además, usaba
`--tests "*ArchitectureTest"`, que cambia las entradas de la tarea `test` y la
volvía a ejecutar. Checkstyle se conserva **antes** de `build` y no se duplica:
`build` encuentra esas tareas `UP-TO-DATE`.

`build` compila también las variantes debug y release de Android (la corrida más
larga con el flujo anterior ejecutó 188 de 202 tareas y tardó 9 min 43 s). Se
decidió **subir el presupuesto en vez de recortar verificación**: el job sigue
cubriendo build, tests unitarios, ArchUnit y Checkstyle de todos los módulos.

**Medición con la caché activa** (run posterior al merge de #475, mismo commit,
una muestra por caso): corrida en frío 12 min 17 s; re-run con la caché que dejó
`develop` 1 min 15 s (`build`: 192 tareas, 63 ejecutadas, 95 `FROM-CACHE`, 34
`UP-TO-DATE`). El re-run es el mejor caso; en un PR real cambian algunos módulos.
El presupuesto se mantiene en <15 min (ver [Caché de Gradle en CI](#caché-de-gradle-en-ci)).
Si el tiempo vuelve a exceder los 15 min, la opción restante es mover la
verificación de la variante release de Android a `pr-main.yml`.

En `pr-main.yml`, el job `full-build-and-test` sigue la misma lógica: Checkstyle
y un único `./gradlew build --no-build-cache`. En los 7 módulos JVM `build`
incluye `test`, `jacocoTestReport` (reporte HTML/XML que se sube como artefacto)
y `jacocoTestCoverageVerification` con las verificaciones por capa, por lo que se
quitaron los pasos separados de tests, ArchUnit, reporte y verificación de cobertura.

### Qué verifica el CI del módulo Android

Evidencia: logs de `quick-build-and-test` (run 37829415387).

| Verificación | ¿Corre en CI? | Cómo |
|---|---|---|
| Tests unitarios (`android/src/test`, 5 tests) | Sí | `:android:testDebugUnitTest`, dentro de `build` (`FROM-CACHE` si las entradas no cambian; una tarea fallida nunca se cachea) |
| Lint | Sí | `:android:lint` |
| Compilación debug y release | Sí | `:android:assembleDebug`, `:android:assembleRelease`. La variante release corre R8 (minificación y reducción de recursos, #895) y sale **sin firmar**: el CI no tiene las variables `MENTA_UPLOAD_*` (ver `android/README.md`). R8 falla el build si falta una clase, pero el comportamiento en ejecución del build minificado no se prueba en CI |
| Compilación de los tests instrumentados | Sí | `:android:assembleDebugAndroidTest`, agregado explícito a `build` |
| **Ejecución** de los tests instrumentados (`androidTest`) | **No** | No hay emulador en CI |

Decisión (#442, [ADR-0036](adr/0036-android-agp9-tooling-migration.md)): no se
agrega un job con emulador por ahora. Compilar y empaquetar `androidTest` detecta
código roto y dependencias que no resuelven; la brecha aceptada es un fallo que
solo aparezca al ejecutar en un dispositivo.

Reportes: `pr-main.yml` sube los XML de `**/build/test-results/test/` (módulos
JVM) y de `android/build/test-results/testDebugUnitTest/` (convención de AGP). El
patrón original solo cubría el primero y los reportes de Android se perdían.

### Tests del puente del lector QR (`qr-reader.yml`)

- **Qué corre.** El workflow `.github/workflows/qr-reader.yml` ejecuta `npm test`
  (`node --test`, sin dependencias npm) en `infra/qr-reader/`, el programa de la Raspberry Pi
  que lee el GM65 y llama al check-in ([ADR-0050](adr/0050-lector-qr-raspberry-pi.md), #357).
  Usa Node 20.11.1 (el mismo que `bff-accessibility.yml`), `contents: read` y las actions
  fijadas por SHA.
- **Solo cuando cambia ese directorio.** Se dispara en `pull_request` a `develop` y `main`, y
  en `push` a `develop`, con el filtro `paths:` `infra/qr-reader/**` y el propio workflow.
  Un PR que no los toca no lo ejecuta.
- **No es un check requerido.** Un check con filtro de rutas que es requerido queda en
  «Expected» para siempre en los demás PR y bloquea el merge. Por eso no se agrega a los
  contextos requeridos de la protección de `develop` ni de `main`; el job se ve en el PR
  cuando corre y su fallo se revisa a mano. Si se quisiera hacerlo obligatorio hay que
  quitar el filtro `paths:` (el job corre siempre) o agregar un job agregador.
- **Fuera de Gradle.** `infra/` no pertenece a ningún módulo de `settings.gradle.kts`, así
  que `./gradlew build` no ve este código y el job es independiente de `quick-build-and-test`.

### Caché de Gradle en CI

- **`setup-gradle` reemplaza a la caché de `setup-java`.** `actions/setup-java`
  queda solo para instalar el JDK (sin `cache: 'gradle'`) y
  `gradle/actions/setup-gradle` (fijada por SHA, con comentario de versión para
  Dependabot) gestiona la caché de Gradle User Home. Aplica a los tres jobs que
  ejecutan Gradle: `quick-build-and-test`, `spotbugs` y `full-build-and-test`.
- **Solo lectura en PRs, escritura desde `develop`.** Por defecto la acción
  escribe la caché únicamente en la rama default (`develop`) y la deja en solo
  lectura en las demás. Consecuencia: tras el merge, las primeras corridas serán
  en frío hasta que un push a `develop` publique la caché. Los tiempos
  antes/después **solo se pueden comparar después del merge**, midiendo corridas
  reales; no se documentan cifras estimadas.
- **El gate de `main` no usa la caché de build.** `full-build-and-test` corre
  `./gradlew build --no-build-cache` para que lo que llega a producción se compile
  y pruebe siempre desde las fuentes. `pr-develop.yml` sí usa la caché de build.
  Ninguno de los dos usa `clean`: el runner es efímero y `clean` anulaba el
  trabajo incremental.
- **Reintentos ante `429` de Maven Central (#904).** Maven Central responde a veces
  `429 Too Many Requests` al bajar una dependencia, también con la caché restaurada: un
  PR que sube una versión pide un artefacto que la caché de `develop` todavía no tiene.
  Gradle ya trata 408, 429 y 5xx como errores transitorios y los reintenta, pero por
  defecto hace 3 intentos con 1 s de espera inicial (unos 3 s), menos que la ventana del
  límite. La acción local `.github/actions/gradle-network-retry`, que va después de cada
  `Set up Gradle`, escribe en el `gradle.properties` del home de Gradle del runner
  `org.gradle.internal.network.retry.max.attempts=6` y `...initial.backOff=5000`
  (retroceso exponencial: hasta unos 2,5 minutos de espera antes de fallar). Solo afecta al
  CI, no a la configuración local. No oculta fallos: una dependencia inexistente (404)
  sigue fallando de inmediato, y un `429` que persiste más allá de ese tiempo también.
  Si un job falla por esto igual, relanzar el job es seguro.
- **Checksum y validación del wrapper.** `gradle-wrapper.properties` fija
  `distributionSha256Sum`: el wrapper rechaza una distribución cuyo hash no
  coincida. Además, `setup-gradle` valida los JAR del wrapper contra los
  checksums oficiales de Gradle (`validate-wrappers: true`, que es el valor por
  defecto; se declara explícito) y falla si no coinciden.
- **Actualizar Gradle.** Obtener el SHA-256 oficial en
  `https://services.gradle.org/distributions/gradle-X-bin.zip.sha256` y ejecutar:

  ```bash
  ./gradlew wrapper --gradle-version X --gradle-distribution-sha256-sum <sha>
  ```

  Esto actualiza `distributionUrl` y `distributionSha256Sum` juntos; no cambiar
  uno sin el otro.

CI verde es obligatorio para mergear. Los PR son registro de trabajo individual:
no requieren aprobación humana y los de `feature/*` a `develop` se integran con
**squash merge**. El release a `main` es la excepción (ver "Git Flow y releases").

## Imágenes de contenedor

Las imágenes que se **descargan** de un registro se fijan a un **tag de versión
exacta** (`mysql:8.4.11`, `redis:7.4.11-alpine`,
`eclipse-temurin:21.0.12.1_1-jre-alpine-3.23`), no a una línea flotante
(`mysql:8.0`, `redis:7-alpine`, `21-jre-alpine`) ni a `latest`. Rige en todos los
lugares donde aparece una imagen: los `docker-compose*.yml`, los `FROM` de los
Dockerfiles, los workflows y las imágenes de **Testcontainers** en los tests
Java. Se eligió el tag exacto y no el digest (`@sha256:`) porque es la
convención que el repo ya seguía (`nginx:1.27.3-alpine`, `grafana/grafana:11.5.2`,
`otel/opentelemetry-collector-contrib:0.131.0`) y se lee sin herramientas; el
digest puede sumarse más adelante como endurecimiento.

Al fijar un tag hay que comprobar que **apunta al mismo contenido** que reemplaza.
Al migrar las líneas flotantes se verificó con la API del registro que
`mysql:8.0.46` y `redis:7.4.11-alpine` tienen el mismo digest que `mysql:8.0` y
`redis:7.4-alpine`, y que `eclipse-temurin:21.0.12.1_1-jre-alpine-3.24` coincidía
con `21-jre-alpine` (la variante `21.0.12_8-…` es otra build, más vieja). Los
Dockerfiles de la API y el BFF usan hoy la variante `alpine-3.23` del mismo JRE: la
`3.24` trae `libexpat` 2.8.5-r0 (CVE-2026-77214, HIGH) y el escaneo de Trivy del
release la rechaza. Se vuelve a `3.24` cuando `eclipse-temurin` la publique con
`libexpat` 2.9.0 o superior.

Aun en `3.23` la imagen de Temurin trae `libexpat` 2.8.5-r0, aunque el repositorio de
Alpine 3.23 ya publica 2.9.0-r0. Por eso los Dockerfiles de la API y el BFF corren
`apk upgrade --no-cache libexpat` antes de pasar al usuario no root (#622). Esa línea y
sus comentarios se quitan cuando la imagen base ya traiga `libexpat` 2.9.0 o superior.
La alternativa, una excepción en `.trivyignore.yaml`, se descartó: el propio archivo la
define como último recurso.

El mismo `RUN` actualiza también `brotli-libs` (#690): la imagen de Temurin trae
1.2.0-r0, con CVE-2026-111497 (CRITICAL, escritura fuera de límites en el decodificador),
y Alpine 3.23 ya publica 1.2.1-r0, que lo corrige. El CVE apareció después de que
`develop` pasara el escaneo y frenó el PR `release/0.3.0` → `main` (#689), así que un
escaneo en verde en `develop` no garantiza que el release lo siga estando días después.
Esa parte de la línea se quita cuando la imagen base traiga `brotli-libs` 1.2.1-r0 o
superior.

Lo mismo pasó con `libfontenc` (#875): la imagen de Temurin trae 1.1.8-r0, con
CVE-2026-109908 (HIGH, validación de archivos de fuentes), y Alpine 3.23 ya publica
1.1.10-r0. Frenó el PR `release/0.4.0` → `main` (#874) y se agregó al mismo `RUN`. Esa
parte se quita cuando la imagen base traiga `libfontenc` 1.1.10-r0 o superior.

El escaneo del PR `release/0.5.0` → `main` (#952) frenó otra vez el release (#953) con 19
HIGH de Alpine 3.23.7 en cada imagen, todos con fix en el repositorio de Alpine, y se
agregaron al mismo `RUN`: `busybox`, `busybox-binsh` y `ssl_client` (1.37.0-r30, CVE-2026-124747,
CVE-2026-140044 y CVE-2026-38754, corregidos en 1.37.0-r34), `libcrypto3`, `libssl3` y `openssl`
(3.5.9-r0, CVE-2026-107494 y CVE-2026-124709, corregidos en 3.5.10-r0) y `sqlite-libs`
(3.53.4-r0, CVE-2026-119373, CVE-2026-119374, CVE-2026-119379 y CVE-2026-119586, corregidos en
3.54.1-r1). Cada grupo se quita cuando la imagen base traiga la versión corregida o una superior.
En ese mismo escaneo `tomcat` subió de 10.1.61 a 10.1.62 en `gradle/libs.versions.toml`
(CVE-2026-118028, CRITICAL, `RewriteValve`).

**Excepciones de Spring Framework 6.2.19 (#953).** Cuatro CVE de Spring no tienen fix abierto en
6.2.x: la 6.2.20 es solo para clientes con soporte comercial y el único fix abierto es 7.0.9
(Spring Boot 4, #426). Se agregaron a `.trivyignore.yaml` (vencen el 2027-01-31) porque se
verificó en el código que la ruta de ataque no existe:

* **CVE-2026-59313** (`spring-webmvc`, CRITICAL, corrupción de un stream SSE): ni la API ni el BFF
  usan `SseEmitter`, `ResponseBodyEmitter`, `StreamingResponseBody` ni `text/event-stream`.
* **CVE-2026-59282** (`spring-beans`, HIGH; spring.io la califica MEDIUM, DoS por *data binding*
  sobre una lista que se autocompleta): el único data binding son los 21 formularios `@ModelAttribute`
  del BFF y solo tienen campos `String` y `boolean`, sin colecciones ni objetos anidados. La API usa
  `@RequestBody` (Jackson) y no tiene `@ModelAttribute`, `@InitBinder` ni `DataBinder`. Al agregar un
  formulario con colecciones hay que revisar esta excepción.
* **CVE-2026-47889** (`spring-web`, HIGH, cookies de WebFlux sin `SameSite` sobre Jetty): los dos
  servicios corren en Tomcat, no hay Jetty en el classpath de runtime y `spring-webflux` entra solo
  por `WebClient` en el BFF.
* **CVE-2026-47893** (`spring-webflux`, solo BFF, LOW): no hay endpoints WebSocket.

Las excepciones se quitan al migrar a Spring Boot 4 (#426). Si alguna verificación deja de ser
cierta (por ejemplo, un endpoint SSE nuevo), la excepción correspondiente se elimina.

**Agente OpenTelemetry en las imágenes (#591).** `Dockerfile.api` y `Dockerfile.bff` bajan el
agente `opentelemetry-javaagent.jar` de la release `v2.34.0` de
`open-telemetry/opentelemetry-java-instrumentation` en una etapa aparte (`otel-agent`), la
verifican con `sha256sum -c` contra un SHA-256 fijado en el propio Dockerfile (si no coincide,
falla el build) y la copian a `/app/otel/` de solo lectura. El jar queda dentro de la imagen y
por eso entra en el escaneo de Trivy. Subir de versión es manual y en los dos Dockerfiles
(`OTEL_AGENT_VERSION` y `OTEL_AGENT_SHA256`; el checksum sale del `digest` del asset en la
release): Dependabot no ve esa descarga. El agente solo corre si el compose de producción define
`JAVA_TOOL_OPTIONS`; ver el runbook del VPS, sección 2.16. El job `docker-compose-validation`
exporta valores de mentira de `OTEL_EXPORTER_OTLP_ENDPOINT` y `OTEL_EXPORTER_OTLP_HEADERS`
porque el compose de producción las exige.

**Excepción:** `menta-api` y `menta-bff` pueden usar `latest` en los compose
porque son imágenes que **se construyen localmente** y no se descargan de un
registro. En producción se despliega el **digest inmutable** de la imagen
publicada, nunca un tag (ver "Release a producción").

**MySQL único en todos los entornos (#449).** Producción, los `docker-compose*.yml`
locales y los tests de Testcontainers usan la misma imagen, `mysql:8.4.11` (línea LTS).
La imagen de los tests vive en una sola constante, `MySqlTestImage`
(`config/test-support/java/`), que Gradle compila en el código de test de cada módulo
`:api:*`. `scripts/verify-local-infrastructure-contract.sh` (parte de `./gradlew check`)
falla si algún compose se separa de esa constante o vuelve a `8.0`. Ver ADR-0027.

**Deuda conocida:** Dependabot no ve el literal de la imagen de MySQL ni en la
constante de tests (#409); subir de versión es un cambio manual en los cuatro compose, el
compose de producción y `MySqlTestImage`.

## Escaneo de imágenes (Trivy)

Hadolint y Trivy miran cosas distintas. **Hadolint** revisa cómo está escrito el
Dockerfile (usuario no root, `exec form`, tags sin `latest`). **Trivy** revisa lo
que trae la imagen ya construida: paquetes del SO, el JRE y las librerías Java que
van dentro del JAR. Un Dockerfile impecable puede producir una imagen vulnerable.

El job `trivy-image` de `pr-main.yml` construye `menta-api:ci` y `menta-bff:ci` y
ejecuta `scripts/trivy-scan.sh` sobre cada una. `release.yml` (#592) invoca el
mismo script antes de publicar en GHCR. Corre solo en PRs a `main` (ADR-0042).

**Política de severidad:**

| Hallazgo | Resultado |
|---|---|
| `CRITICAL` o `HIGH` con fix disponible | Falla el job |
| `MEDIUM` | Se informa en el reporte, no bloquea |
| Cualquier severidad sin fix | Se informa en el reporte, no bloquea |

El reporte completo se sube como artefacto `trivy-reports` y se copia al resumen del
job. No se usa SARIF ni la pestaña Security: requiere GitHub Code Security, de pago
en repositorios privados.

**Trivy como imagen y no como acción.** Corre con `docker run` sobre la imagen
oficial `aquasec/trivy` con versión exacta y digest, igual que Gitleaks y ShellCheck.
Así no depende de los tags de una acción de terceros y se reproduce en local:

```bash
./gradlew :api:app:bootJar :bff:bootJar
docker build -t menta-api:ci -f infra/docker/app/Dockerfile.api .
docker build -t menta-bff:ci -f infra/docker/app/Dockerfile.bff .
scripts/trivy-scan.sh menta-api:ci
scripts/trivy-scan.sh menta-bff:ci
```

`TRIVY_CACHE_DIR` (por defecto `~/.cache/trivy`) guarda la base de vulnerabilidades y
`TRIVY_REPORT_DIR` guarda el reporte completo. En CI la base se cachea con una clave
por fecha. Para subir Trivy se elige un release, se hace `docker pull
aquasec/trivy:<versión>` y se copia el digest de `docker inspect` a `TRIVY_IMAGE`.

### Cómo triar un hallazgo

1. **Librería Java** (aparece con `(app.jar)`): subir la versión. Si Spring Boot ya
   publicó una versión del BOM que la corrige, se sube Spring Boot. Si no, se
   fija un parche en `gradle/libs.versions.toml` (hoy `tomcat`, `jackson` y
   `netty`, aplicados como `tomcat.version`, `jackson-bom.version` y
   `netty.version` en el `build.gradle.kts` raíz) y se quita cuando el BOM la
   alcance. Hay que comprobar que la versión existe en Maven Central.
2. **Paquete del SO o JRE**: subir el tag exacto de `eclipse-temurin` en los dos
   Dockerfiles.
3. **El fix exige un cambio mayor** (por ejemplo migrar de Spring Boot 3 a 4): no se
   hace en el PR del escaneo. Se registra una excepción en `.trivyignore.yaml` y se
   enlaza el issue que hará la migración.
4. **Falso positivo o inalcanzable**: se registra una excepción solo si se verifica
   en el código que la ruta de ataque no existe (por ejemplo, que no se usa la clase
   afectada).

Cada excepción de `.trivyignore.yaml` exige `statement` (por qué es seguro) y
`expired_at` (fecha de revisión). `scripts/trivy-scan.sh` rechaza una entrada que
no tenga ambos, y al vencer la fecha Trivy deja de aplicarla y el job vuelve a
fallar. No se aceptan excepciones sin motivo ni sin fecha.

## Detección de secretos

La detección se hace en tres capas complementarias (ADR-0042):

1. **Pre-commit (local):** el hook `gitleaks` de `.pre-commit-config.yaml`
   (`rev` fijado a un tag exacto) revisa el diff staged. Es una comodidad: se
   saltea con `--no-verify` o desde un cliente sin `pre-commit`.
2. **CI (bloqueante):** el job `gitleaks` de `pr-develop.yml` y `pr-main.yml`
   escanea **todo el historial** alcanzable (`fetch-depth: 0`) y falla el build
   ante un hallazgo. Usa la imagen oficial con versión exacta: la action
   `gitleaks/gitleaks-action` exige una `GITLEAKS_LICENSE` (gratuita) en
   repositorios de organización, y los PRs de Dependabot y de forks no reciben
   secrets de Actions, por lo que el job fallaría en ellos.
   El job también falla si no se escaneó ningún commit, para que un error de
   git no se confunda con "sin hallazgos".

   **Que bloquee el merge depende de la configuración del repositorio, no del
   workflow:** `gitleaks` debe figurar entre los *required status checks* de la
   protección de `develop` y de `main`. Un job que falla pero no es requerido
   no impide mergear. Para verificarlo:

   ```bash
   gh api repos/urrestarazu-org/menta-dance/branches/develop/protection/required_status_checks --jq '.contexts'
   gh api repos/urrestarazu-org/menta-dance/branches/main/protection/required_status_checks --jq '.contexts'
   ```

   Si `gitleaks` no aparece en alguna de las dos listas, esta capa dejó de ser
   bloqueante.
3. **GitHub Secret Scanning con push protection:** capa gratuita en
   repositorios públicos, habilitada en *Settings → Code security*.

Las supresiones viven en `.gitleaks.toml`. Cada una acota el **valor** exacto y
la **ruta**, y lleva un comentario que explica por qué es un falso positivo.
Nunca se suprime un directorio entero. Antes de agregar una, comprobá que el
valor no sea una credencial real (si es base64, decodificalo).

### Si el escaneo detecta un secreto real

Un secreto en un repositorio público debe considerarse **comprometido** aunque
se borre después: el objeto sigue en el historial, en los forks y en los mirrors.

1. **Rotar primero.** Revocar la credencial en el proveedor (Mercado Pago,
   Bunny.net, Google Calendar, MySQL) y emitir una nueva. No reescribas el
   historial antes de este paso.
2. Reemplazar el valor por configuración externa (variable de entorno o GitHub
   Secret) en un commit nuevo.
3. Recién después, limpiar el historial si hace falta (`git filter-repo`),
   coordinando el force-push con quien tenga clones o forks abiertos.
4. Confirmar con `gitleaks git . --redact` que el historial queda limpio.
5. Revisar los logs de uso de la credencial vieja en busca de accesos ajenos.

## Análisis estático: estilo vs. seguridad

Checkstyle y SpotBugs no se solapan, y Checkstyle **no** cubre seguridad
(ADR-0042, ADR-0043):

| Herramienta | Qué mira | Qué detecta | Qué NO detecta |
|---|---|---|---|
| **Checkstyle** (`config/checkstyle/google_checks.xml`) | Código fuente | Estilo: indentación, nombres, Javadoc, longitud de línea | Ninguna vulnerabilidad. Aprueba un `"... WHERE id = '" + id + "'"` bien indentado |
| **SpotBugs + Find Security Bugs** (`config/spotbugs/exclude.xml`) | Bytecode de producción (`src/main`) | Bugs y patrones vulnerables: inyección SQL, criptografía débil (MD5, SHA-1), deserialización insegura, path traversal, XSS en plantillas, CSRF deshabilitado | Estilo, vulnerabilidades en dependencias (SCA, ver Dependabot) ni secretos (Gitleaks) |

Checkstyle responde "¿está bien escrito?"; SpotBugs responde "¿es explotable?".
Un build con Checkstyle en verde no dice nada sobre seguridad.

### SpotBugs

* **Dónde corre:** el job `spotbugs` de `pr-main.yml` (gate de release, ADR-0042),
  en paralelo con `full-build-and-test`. No corre en `pr-develop.yml`: mantiene
  su presupuesto de feedback rápido (<15 min). Sube los reportes como artefacto
  `spotbugs-reports` aunque falle. El módulo `android` no participa: no usa el
  plugin `java` estándar y no hay una configuración equivalente.
* **Configuración:** una sola vez en el `build.gradle.kts` raíz, aplicada a los 7
  módulos JVM (`api:*` y `bff`). Versiones fijadas en `gradle/libs.versions.toml`
  (`spotbugs-gradle-plugin`, `spotbugs-tool`, `findsecbugs`); Find Security Bugs
  se registra en la configuración `spotbugsPlugins`. `effort = MAX`.
* **Qué falla el build:** `reportLevel = HIGH`, es decir, hallazgos de prioridad 1
  (la confianza más alta de SpotBugs). Los de prioridad 2 y 3 existen pero no
  bloquean. Los de prioridad 2 son ruido (p. ej. `EI_EXPOSE_REP`, que salta en
  cada constructor con inyección de dependencias). Los de categoría `SECURITY`
  son todos de prioridad 3 y **no se descartaron**: incluyen
  `CRLF_INJECTION_LOGS` y `SERVLET_HEADER`, que pueden ser reales y esperan su
  triage (#437). Se analiza sólo `src/main`; los tests no se analizan
  (`spotbugsTest` está deshabilitada).
* **Fuera de `check`:** el plugin de SpotBugs engancha sus tareas a `check`, y
  por tanto a `./gradlew build`, que corre `pr-develop.yml`. El `build.gradle.kts`
  raíz quita esa dependencia a propósito para que el análisis sólo corra donde
  ADR-0042 lo ubica; se invoca con `spotbugsMain`.
* **Correr localmente:**

  ```bash
  ./gradlew spotbugsMain                 # todos los módulos JVM
  ./gradlew :api:auth:spotbugsMain       # un módulo
  # Reporte: <módulo>/build/reports/spotbugs/main.html (y main.xml)
  ```

### Cómo triar un hallazgo

1. Abrí `main.html` del módulo y leé la descripción del patrón y la traza.
2. **Si es real, corregilo** respetando las capas: `domain` no incorpora
   dependencias de frameworks para contentar al analizador. La corrección lleva
   sus tests y no baja los umbrales de cobertura. Si toca lógica de negocio y
   es grande, abrí un issue propio.
3. **Si es un falso positivo**, suprimilo en `config/spotbugs/exclude.xml` con un
   `<Match>` acotado a la clase (y al método si se puede) y a **un** patrón, con
   un comentario XML que explique por qué no es explotable. No se aceptan
   supresiones globales, por patrón en todo el proyecto ni sin justificación.
4. No uses `@SuppressFBWarnings` ni `ignoreFailures = true` para poner el build
   en verde.

Que el job bloquee el merge depende de que `spotbugs` figure entre los *required
status checks* de la protección de `main` (misma salvedad que `gitleaks`); el
workflow por sí solo no lo garantiza.

## Análisis de dependencias (SCA)

El análisis de composición de software es responsabilidad de **Dependabot**
(ADR-0042). `.github/dependabot.yml` cubre:

| Ecosistema | Directorio | Qué vigila |
|---|---|---|
| `gradle` | `/` | Subproyectos (`api:*`, `bff`, `android`) y `gradle/libs.versions.toml` |
| `gradle` | `/buildSrc` | El build incluido `buildSrc`, que Dependabot no ve desde la raíz |
| `github-actions` | `/` | Las actions de `.github/workflows/`; actualiza el SHA completo y su comentario `# vX.Y.Z`, por lo que se conserva el pinning de ADR-0024 |

`npm` no está configurado a propósito: `infra/qr-reader/package.json` no declara ninguna
dependencia (usa solo el runner de tests de Node), así que no hay nada que escanear. Si se
agrega una dependencia npm, hay que sumar el ecosistema `npm` para `/infra/qr-reader`.

Dependabot corre los lunes y abre PRs contra `develop`. Los bumps *minor* y
*patch* llegan agrupados para no inundar la cola de revisión; los *major* llegan
como PRs individuales a propósito. Dependabot no corre dentro del pipeline de PR,
así que no afecta el presupuesto de `pr-develop.yml`.

Un grupo único bloquea todo lo que contiene si un solo miembro falla, por lo que
el build `gradle` de la raíz se divide en cuatro grupos. Una dependencia cae en el
grupo **más específico** cuyo patrón coincide; el orden en el archivo no importa
(el log de Dependabot lo dice: *"belongs to more specific group"*). El grupo
comodín `*` sólo recibe lo que ningún otro grupo reclama:

| Grupo | Contenido | Por qué separado |
|---|---|---|
| `android-build-tooling` | AGP, Kotlin, KSP y Hilt | Deben moverse juntos, pero un bump aquí no exige por sí solo un `compileSdk` mayor (#425) |
| `androidx-libraries` | Compose BOM, `core-ktx` y el resto de AndroidX | Son las que suben el `compileSdk` mínimo (#425, #451) |
| `jvm-test-tooling` | ArchUnit, WireMock y Testcontainers | Sólo afectan a los tests |
| `gradle-minor-patch` | El resto | Todo lo demás |

**Por qué Android se divide en dos:** en el CI del PR #434, 13 dependencias exigían
API 37 y el proyecto compila contra 36. Las 13 venían de AndroidX: 11 de Compose
1.12.1 (`compose-bom` 2026.09.00) y 2 de Core 1.19.1 (`core-ktx`). Ninguna era del
compilador ni de los plugins. Con un solo grupo, un cambio que probablemente
funcione quedaba bloqueado por otro que depende de `compileSdk`.

El grupo `androidx-libraries` puede quedar rojo hasta resolver #425. Se acepta a
propósito: ignorarlo ocultaría también parches de seguridad.

Al **reorganizar grupos mientras hay un PR de grupo abierto**, Dependabot lo
trata como dueño de sus dependencias durante esa pasada (`already handled by a
previous group`) y cierra ese PR después ("updatable in another way"). Los PRs de
los grupos nuevos aparecen en la pasada siguiente, es decir, la próxima corrida
semanal o un *Check for updates* manual (*Insights → Dependency graph →
Dependabot*). No indica un error de patrones.

### Actualizaciones ignoradas

Estas dependencias dependen de una generación de Spring Boot y no de la cadencia
de Dependabot, por lo que `dependabot.yml` las ignora hasta decidir la
migración (#426):

* `org.junit.platform:*`: `build.gradle.kts` las fija a la plataforma que
  corresponde al Jupiter administrado por el BOM de Spring Boot; moverlas solas
  rompe esa alineación.
* `org.testcontainers:*` (sólo *major*): la rama 2.x renombra los módulos.
* `net.logstash.logback:logstash-logback-encoder` (sólo *major*): la 9.x migra a
  Jackson 3 y exige Java 17, mientras Spring Boot 3.5 usa Jackson 2.
* `org.springframework.boot` (sólo *major*): la 4.x migra a Jackson 3, JUnit 6 y
  Testcontainers 2 y elimina `@MockBean`; la migración se decide en #426 (requiere
  antes #405). Los *minor* y *patch* de la 3.5.x siguen entrando.

Al agregar una exclusión nueva, dejá el motivo como comentario en
`dependabot.yml` y enlazá el issue que decide su levantamiento.

### Criterio de triage de los PRs de Dependabot

1. **Seguridad primero:** un PR que corrige una vulnerabilidad publicada se
   revisa antes que cualquier otro.
2. **Nada se mergea automáticamente.** Todo PR pasa por el mismo CI que el
   resto; sin CI verde no se integra (ADR-0024).
3. **Grupos *minor/patch*:** se integran cuando el CI está verde, tras mirar las
   notas de versión de lo que cambia el BOM de Spring Boot.
4. **Bumps *major*:** se leen las notas de migración y se evalúa el impacto antes
   de integrar. Si hay trabajo de adaptación, se abre un issue en el tablero y
   se cierra el PR.
5. **Si el bump cambia una versión que ADR-0024 fija como baseline**, se
   actualiza el ADR en el mismo PR.
6. Un PR que no se va a integrar se cierra con un comentario que explique el
   motivo; `@dependabot ignore` evita que reaparezca.

Las alertas de Dependabot (*Dependabot alerts*) están habilitadas en la
configuración del repositorio y son gratuitas en repositorios públicos.

## Git Flow y releases

- `feature/*` nace de `develop`.
- `release/*` nace de `develop` y se mergea a `main`.
- Después, `main` se mergea de regreso a `develop`.
- `hotfix/*` nace de `main`; su merge vuelve también a `develop`.

**El PR `release/*` → `main` se mergea con "Create a merge commit", no con squash.** Un
squash deja en `main` un commit que `develop` no conoce: las dos ramas quedan con
historias separadas y el release siguiente choca en todos los archivos tocados por ambos.
Así pasó con la `0.2.0`: `main` tenía dos PR de documentación squasheados que `develop`
había reescrito después, y el PR dio 45 conflictos (44 `add/add` y uno de contenido). Se
resolvió integrando `main` en la rama de release con `git merge -s ours origin/main`, que
conserva el árbol de `develop` y agrega a `main` como padre. Con el merge commit, `main`
incluye todos los commits de `develop`, pero `develop` no recibe el merge commit ni lo que `main`
sumó por su cuenta (un hotfix, por ejemplo). Eso se corrige con el backport de abajo.

### Actualizar una rama de release con `develop`

Si con el PR `release/*` → `main` abierto falla algo que viene de `develop` (un CVE nuevo
en Trivy, por ejemplo), el arreglo se hace en `develop` con un PR normal y después se lleva
a la rama de release. No se commitea directo en `release/*`: la rama de release solo recibe
lo que `develop` ya tiene, así las dos no divergen y no hace falta un backport extra.

1. Se mergea el PR del arreglo a `develop`.
2. `git fetch origin`.
3. `git switch release/<versión>`.
4. `git merge --ff-only origin/develop`.
5. `git push origin release/<versión>`. El push reinicia los checks del PR a `main`.

Si la rama de release no tiene commits propios, el paso 4 es un fast-forward: no crea merge
commit y las dos ramas quedan idénticas (`git rev-list --left-right --count
origin/develop...origin/release/<versión>` da `0 0`). `--ff-only` falla a propósito si la
rama de release tiene algo propio (la `0.2.1` llevó cambios de documentación): en ese caso
se decide a mano, normalmente con `git merge origin/develop`, que sí crea un merge commit.

El botón "Update branch" del PR no sirve para esto: trae la rama base (`main`) a la rama de
release, no `develop`.

Pasó con la `0.3.0`: el PR #689 falló en `trivy-image` por CVE-2026-111497 (CRITICAL) en
`brotli-libs`, publicado después de que `develop` pasara el escaneo. El arreglo entró a
`develop` por el PR #691 (#690) y se llevó a `release/0.3.0` con este procedimiento. Un
escaneo en verde en `develop` no garantiza que el release siga en verde días después: Trivy
baja la base de datos de vulnerabilidades en cada corrida, así que un CVE publicado entremedio
aparece recién en el escaneo siguiente.

### Backport de `main` a `develop`

Después de cada merge de un release o de un hotfix a `main` hay que llevar `main` de vuelta a
`develop`. Con "Require branches to be up to date before merging" (`strict: true`) activo en
`main` y en `develop`, si `develop` no lo recibe el release siguiente aparece desactualizado
respecto de `main` y obliga a actualizar la rama con un merge. Pasó con la `0.2.1`: el PR
`release/0.2.1` → `main` salió marcado como desactualizado porque `main` tenía 8 commits que
`develop` no tenía (dos PR de documentación squasheados y los merge commits de la `0.2.0`).
Mergear `main` en la rama dio un árbol idéntico, así que no cambió ningún archivo, pero hizo
falta rehacer los checks.

Se hace con una rama de sincronización, no con un PR directo desde `main`:

1. Con el release ya mergeado en `main` (y el tag creado): `git fetch origin`.
2. `git checkout -b sync/main-to-develop-<versión> origin/develop`.
3. `git merge origin/main`. Si el árbol de `main` coincide con el de `develop` el merge es
   limpio y no cambia archivos; si hay conflictos, se resuelven a favor de `develop` salvo que
   `main` traiga algo que `develop` no tenga (un hotfix), que hay que conservar.
4. Push de la rama y PR a `develop` con título `chore(release): sincronizar main en develop
   tras <versión>`. Los checks de `develop` corren como en cualquier PR.
5. Se mergea con **"Create a merge commit"**, no con squash: un squash volvería a dejar la
   historia de `main` fuera de `develop`.
6. Se comprueba con `git rev-list --count origin/develop..origin/main`, que debe dar 0.

Por qué una rama de sincronización y no un PR `main` → `develop`: con `strict: true` en
`develop`, un PR cuya rama de origen es `main` quedaría desactualizado en cuanto `develop`
recibe cualquier commit, y el botón "Update branch" haría lo contrario de lo que se quiere:
mergear `develop` dentro de `main`. La rama de sincronización sale de `develop`, así que ya
está al día con él.

**"Require linear history".** La protección de `main` la tenía activada y bloqueaba el PR de
la `0.2.0` ("This branch must not contain merge commits"); el merge commit llegó igual a
`main`, pero no quedó registrado cómo se saltó la regla. El 2026-10-20 se desactivó en
Settings → Branches (`required_linear_history: false`, comprobado con la API) porque Git Flow
necesita el merge commit del release y del backport. `develop` tampoco la exige. El resto de
la protección de `main` no cambió: PR obligatorio, los 7 checks, "Require branches to be up to
date" y sin force push ni borrado.

Los commits y títulos de PR siguen Conventional Commits 1.0.0. La versión de
release es SemVer `vMAJOR.MINOR.PATCH` y etiqueta el mismo commit, JAR, imagen y
GitHub Release.

## Release a producción

> **Estado:** `release.yml` (#592), `release-tag.yml` (#639) y `deploy.sh` (#593) están en el repositorio. El job `deploy` necesita además que `deploy.sh` esté instalado en el servidor y los secretos del Environment `production` (ver "Configuración en GitHub" y el runbook, sección 2.10); hasta entonces solo se puede probar con un tag con sufijo (`v0.1.0-rc.1`), que publica sin desplegar.

**El camino completo, en pocas líneas.** Al mergear el PR `release/X.Y.Z` → `main`, se crea
solo el tag `vX.Y.Z`, y ese tag lanza `release.yml`: compila
los JAR de la API y del BFF una sola vez, construye las imágenes copiándolos, las escanea con
Trivy y recién entonces las publica en GHCR, donde se lee el digest de cada una. Con esos
digests crea la GitHub Release (con los dos JAR) y el job `deploy` entra por SSH al VPS y
ejecuta `deploy.sh`, que levanta las imágenes por digest, nunca por tag. Cada tramo se detalla
en otro lado: [Crear y publicar el tag](#crear-y-publicar-el-tag),
[Contrato con `deploy.sh`](#contrato-con-deploysh), [Rollback](#rollback) y, en el runbook del
VPS, [2.7 Lectura de imágenes desde GHCR](32-VPS-DONWEB-RUNBOOK.md#27-lectura-de-imágenes-desde-ghcr)
y [2.10 Despliegue con deploy.sh](32-VPS-DONWEB-RUNBOOK.md#210-despliegue-con-deploysh-593).

Tras el merge `release/X.Y.Z -> main` o `hotfix/X.Y.Z -> main`, el workflow
`.github/workflows/release-tag.yml` crea el tag SemVer `vX.Y.Z` sobre el commit del merge, con
la versión tomada del nombre de la rama, y lanza el workflow de release
(`.github/workflows/release.yml`) para ese tag. Los pre-releases (`vX.Y.Z-rc.N`) se siguen
creando a mano (todo en [Crear y publicar el tag](#crear-y-publicar-el-tag)). `release.yml`
encadena cuatro jobs:

1. **`build`**: valida el formato del tag, comprueba que un tag estable apunta a un
   commit de `main` y corre `build` (tests, Checkstyle y cobertura) de los módulos
   JVM con `-Pversion=<versión del tag>`. Comprueba que `build-info.properties` de
   cada JAR declare esa versión y sube los dos JAR como artefactos. Android no entra:
   no se despliega en el VPS y ya se compila en `pr-develop.yml`.
2. **`publish`**: construye las imágenes de API y BFF copiando esos JAR (no se
   recompila dentro de Docker), las escanea con `scripts/trivy-scan.sh` (el mismo
   script y las mismas excepciones que `pr-main.yml`; ver "Escaneo de imágenes") y
   recién entonces las publica en `ghcr.io/urrestarazu-org/menta-api` y
   `menta-bff` con la versión como tag. Si el escaneo falla no se publica nada. El
   digest de cada imagen se lee tras el push y pasa a los jobs siguientes.
3. **`release`**: crea la GitHub Release con las notas generadas, los digests y los
   dos JAR (`menta-dance-api-<versión>.jar` y `menta-dance-bff-<versión>.jar`).
4. **`deploy`**: solo para tags estables. Entra por SSH al servidor y le pasa los
   **digests inmutables**, nunca un tag, junto con la configuración del stack del
   tag (compose, `nginx.conf`, `conf.d`). Usa el Environment `production` de GitHub.

Un tag con sufijo (`v0.1.0-rc.1`) ejecuta `build`, `publish` y `release` (la Release
queda marcada como pre-release) pero no `deploy`, y puede salir de una rama
`release/*`. `concurrency: production` sin cancelación impide dos releases a la vez;
GitHub conserva una sola ejecución en espera, así que si llegan dos tags mientras
otro corre, el más viejo de los dos pendientes se descarta y hay que volver a
lanzarlo (`gh workflow run release.yml --ref vX.Y.Z`; el tag ya existe y no se vuelve a
empujar).

Cada job declara los permisos mínimos: `build` y `publish` leen el contenido,
`publish` además escribe paquetes, `release` escribe contenido y `deploy` no usa el
`GITHUB_TOKEN`. En `release-tag.yml`, el único job escribe contenido (empuja el tag) y
acciones (lanza `release.yml`). Los dos workflows declaran `permissions: {}` arriba y los
permisos en cada job, porque el `GITHUB_TOKEN` del repositorio es de solo lectura por defecto
(`default_workflow_permissions: read`). Las acciones están fijadas por SHA.

### Crear y publicar el tag

**Release estable: automático (#639).** Al mergear a `main` un PR cuya rama de origen es
`release/X.Y.Z` o `hotfix/X.Y.Z` (con "Create a merge commit", ver "Git Flow y releases"),
`.github/workflows/release-tag.yml` crea el tag **anotado** `vX.Y.Z` sobre el commit del merge
(el `merge_commit_sha` del PR) y lanza `release.yml` para ese tag. La versión sale del nombre
de la rama (`scripts/resolve-release-version.sh`, probado en el job `shellcheck` de los dos
workflows de PR): nadie la escribe a mano ni elige el commit. Es el último paso antes del
backport de `main` a `develop`. Para seguirlo, el resumen de la ejecución de `release-tag.yml`
muestra el tag, el commit y el enlace a la ejecución de `release.yml`.

Salvaguardas de `release-tag.yml`:

- Solo corre con el PR **mergeado** (cerrarlo sin mergear no hace nada), con base `main` y
  desde una rama del propio repositorio, nunca desde un fork.
- La rama tiene que ser exactamente `release/X.Y.Z` o `hotfix/X.Y.Z`, con `X`, `Y` y `Z`
  numéricos (el mismo patrón que valida `release.yml`) y sin sufijo. Una rama `release/foo`,
  `release/0.4` o `release/0.4.0-rc.1` hace fallar el workflow con un mensaje que explica el
  formato, sin crear nada. El nombre de la rama lo elige el autor del PR: viaja como variable
  de entorno y solo se compara con una expresión regular, nunca se ejecuta.
- El commit del merge tiene que estar en `main` (`git merge-base --is-ancestor`).
- Si el tag ya existe en el remoto, falla sin tocarlo. El push es solo de ese tag
  (`git push origin refs/tags/vX.Y.Z`) y sin `--force`, así que tampoco pisa uno creado
  entremedio. Dos merges de la misma rama no corren en paralelo (`concurrency` por rama, sin
  cancelación).
- El tag queda a nombre de `github-actions[bot]`.
- El job `deploy` de `release.yml` sigue esperando la aprobación del Environment `production`
  (ver "Configuración en GitHub"): crear el tag no despliega por sí solo.

**Por qué `workflow_dispatch` y no el push del tag.** Un tag empujado con el `GITHUB_TOKEN` no
dispara `release.yml` por `on: push`: según la documentación de GitHub ("Triggering a workflow
from a workflow"), los eventos que genera el `GITHUB_TOKEN` no crean ejecuciones nuevas, con
una excepción: `workflow_dispatch` y `repository_dispatch` siempre las crean. Por eso
`release.yml` acepta también `workflow_dispatch` (sin inputs) y `release-tag.yml` lo lanza con
`gh workflow run release.yml --ref vX.Y.Z`; la API acepta un tag como `ref`, y con un tag
`github.ref_name` es el tag y `GITHUB_SHA` su commit, igual que con el push. Si se lanza sobre
una rama, `release.yml` falla en el primer paso de `build` con un mensaje que lo explica. Así
no hace falta un PAT ni una GitHub App: **no hay una credencial nueva** que venza o haya que
rotar, solo el `GITHUB_TOKEN` del job. Que todo esto funcione de punta a punta (el evento del
merge, el push del tag con el ruleset de abajo y el `workflow_dispatch` sobre un tag) es el
comportamiento documentado de GitHub y se comprueba con el primer release automático.

**Desde cuándo rige.** `release-tag.yml` llega a `main` con el merge de un release que lo
incluya, y según la documentación de GitHub un `workflow_dispatch` solo llega si el workflow
está en la rama por defecto del repositorio (`develop`). El primer release automático es,
entonces, el primero cuya rama `release/*` ya incluya este cambio; hasta ese merge, el tag se
crea a mano como se explica abajo.

**Si el tag se creó pero `release.yml` no arrancó.** El paso que lo lanza falla y deja en el
log y en el resumen el comando para lanzarlo a mano:

```bash
gh workflow run release.yml --ref vX.Y.Z
```

El tag no se borra (además, el ruleset de los tags `v*` lo impide): es correcto, solo falta
el release. El mismo comando sirve si un release quedó descartado en la cola de
`concurrency: production`.

**Pre-releases y respaldo: a mano.** Los tags con sufijo (`vX.Y.Z-rc.N`) se siguen creando a
mano y nunca despliegan (ver "Pre-releases" más abajo). El procedimiento manual también queda
como respaldo para un release estable si `release-tag.yml` no creó el tag (por ejemplo, si el
PR se mergeó desde una rama con un nombre inválido). Quien lo publica necesita permiso de push
al repositorio, y el push de una persona sí dispara `release.yml` por `on: push`.

```bash
git fetch origin --tags
git rev-list --parents -n1 origin/main      # <hash del merge> <padre 1> <padre 2>
git tag -a vX.Y.Z <hash del merge> -m "vX.Y.Z"
git push origin vX.Y.Z
```

1. `git fetch origin --tags` trae `main` y los tags existentes, para no etiquetar sobre una
   copia vieja de `main` ni repetir un número.
2. `git rev-list --parents -n1 origin/main` imprime el commit en el que está `main` seguido
   de sus padres. Tienen que aparecer **tres hashes**: el primero es el merge commit del
   release y los otros dos, los padres (la punta de `main` anterior y la de la rama de
   release). Si aparecen dos, el último commit de `main` no es un merge: algo se mergeó con
   squash o con rebase, o `main` avanzó después del release, y hay que revisar antes de
   etiquetar. El primer hash es el que va en el comando siguiente.
3. `git tag -a vX.Y.Z <hash> -m "vX.Y.Z"` crea el tag **anotado** sobre ese commit.
4. `git push origin vX.Y.Z` lo sube. Para seguir el release:
   `gh run list --workflow release.yml --limit 1`.

**Por qué anotado (`-a`).** Los seis tags del repositorio (`v0.1.0` a `v0.3.0`, incluidos los
`rc`) son anotados, y se mantiene la convención: un tag anotado es un objeto con autor,
fecha y mensaje, y es el que `git describe` toma por defecto; uno liviano es solo un puntero
a un commit. `release-tag.yml` también crea tags anotados. `release.yml` funciona con los dos
(`gh release create --verify-tag` solo comprueba que el tag exista), así que es una regla de
consistencia, no del workflow.

**Por qué el hash explícito.** Sin él, `git tag` etiqueta el `HEAD` de la copia local, que
puede ser `develop`, una rama de trabajo o un `main` desactualizado. El workflow no lo
atrapa: para un tag estable solo exige que el commit sea **ancestro** de `main`
(`git merge-base --is-ancestor`), no que sea el merge commit ni la punta. Como la rama
de release sale de `develop` y se mergea a `main`, la punta de `develop` (si no avanzó desde
entonces) es ancestro de `main`: pasa la verificación y la versión se publicaría sobre el
commit equivocado. Por eso el
paso 2 se hace a mano. `release-tag.yml` no tiene ese problema: etiqueta el `merge_commit_sha`
que GitHub informa para el PR, no el `HEAD` de una copia.

**`git push` no sube los tags.** Un `git push` común envía ramas, no tags: el tag solo viaja
si se nombra (`git push origin vX.Y.Z`). No conviene `git push --tags`, que sube todos los
tags locales, incluidos los que no se quieren publicar. En el camino manual, el push del tag
es lo que dispara `release.yml` (`on.push.tags: v*.*.*`); el workflow además valida el formato
`vX.Y.Z[-sufijo]` y rechaza un tag estable cuyo commit no esté en `main`, y en ese caso falla
el job `build` y no se publica nada.

**Pre-releases.** Un tag con sufijo, `vX.Y.Z-rc.N`, publica las imágenes y una GitHub Release
marcada como pre-release, pero no despliega: sirve para probar el pipeline sin tocar
producción. Puede salir de una rama `release/*`, así que en vez del merge commit de `main`
se etiqueta la punta de la rama (`git rev-parse origin/release/X.Y.Z`). El procedimiento es
el mismo, con `-m "vX.Y.Z-rc.N"`.

**Un tag publicado no se mueve ni se reescribe.** No se usa `git tag -f`, ni se borra y se
vuelve a subir, ni `git push --force` sobre un tag. La imagen, los JAR y la GitHub Release ya
salieron de ese commit y el deploy referencia digests; un tag que cambia de commit hace que
el nombre diga una cosa y lo publicado, otra. Además `git fetch` no actualiza un tag que ya
existe en la copia local, así que cada clon quedaría apuntando a un commit distinto. Si el tag
quedó mal, o el workflow falló, se corrige lo que haga falta y se crea uno nuevo: `vX.Y.Z+1`
para un release estable o el `rc.N` siguiente para un pre-release. Así pasó con `v0.2.0-rc.1`:
Trivy rechazó las imágenes, el tag quedó sin Release y la prueba siguió en `v0.2.0-rc.2`
(runbook, sección 2.10).

**Protección de los tags `v*`.** Un ruleset de GitHub ("Proteger tags de release (v*)", tipo
tag, sobre `refs/tags/v*`) bloquea borrar un tag (`deletion`), moverlo (`update`) y reescribirlo
con force push (`non_fast_forward`). No tiene actores de bypass, así que rige también para
quien administra el repositorio: se probó el 2026-11-03 con un tag de prueba y tanto
`git push origin :refs/tags/<tag>` como `git push --force` fueron rechazados
(`push declined due to repository rule violations`). No incluye la regla `creation`, para que
`git push origin vX.Y.Z` de un tag nuevo, el que dispara `release.yml`, siga funcionando (también
se probó con una persona). Por la misma razón no bloquea a `release-tag.yml`, que crea el tag
con el `GITHUB_TOKEN`; con `github-actions[bot]` se comprueba en el primer release automático.
Antes de este ruleset (#703) no había ninguna protección: no existían rulesets y la
protección legada de tags, que GitHub migró a rulesets en agosto de 2024, ya no responde por API.

La definición está en `.github/rulesets/protect-release-tags.json`. Para recrearla en otro
repositorio o tras borrarla: `gh api -X POST repos/<owner>/<repo>/rulesets --input
.github/rulesets/protect-release-tags.json`. Si hay que cambiarla, se edita en Settings → Rules →
Rulesets y se actualiza ese archivo. Si de verdad hay que borrar un tag (uno de prueba, por
ejemplo), se desactiva el ruleset a propósito
(`gh api -X PUT repos/<owner>/<repo>/rulesets/<id> -f enforcement=disabled`; el `<id>` sale de
`gh api repos/<owner>/<repo>/rulesets`), se borra y se vuelve a activar con
`-f enforcement=active` (así se limpiaron los tags de prueba de #703). Consecuencia buscada: un tag de
release publicado con un error no se puede borrar y el error queda en el historial; se corrige
con la versión siguiente.

### Configuración en GitHub (una vez)

El job `deploy` lee sus datos del Environment `production` (Settings → Environments):

| Secreto | Contenido |
|---|---|
| `DEPLOY_HOST` | Nombre o IP del servidor |
| `DEPLOY_PORT` | Puerto SSH del servidor (si falta, el workflow usa 22) |
| `DEPLOY_USER` | `deploy` |
| `DEPLOY_SSH_KEY` | Clave privada de despliegue, cuya parte pública tiene el comando forzado en el servidor |
| `DEPLOY_KNOWN_HOSTS` | Línea de `known_hosts` del servidor, para el puerto real (`[host]:puerto ssh-ed25519 AAAA...`) |

Conviene comprobar la huella contra la del servidor (`ssh-keygen -lf
/etc/ssh/ssh_host_ed25519_key.pub`, ejecutado en el VPS) antes de guardarla: es lo
único que impide aceptar un servidor falso, porque el workflow usa
`StrictHostKeyChecking=yes`. El puerto va como secreto y no como variable para que no
quede visible en los logs del workflow cuando el repositorio sea público.

El Environment tiene al operador como *required reviewer*: el job de deploy espera una
aprobación manual ("Review deployments" en la página del run) antes de tocar producción.
El revisor se agregó el 2026-10-19, cuando el repositorio pasó a ser público: con el
repositorio privado la regla fallaba (`HTTP 422`: el plan no la soporta) y el Environment
se había creado sin reglas de protección. `prevent_self_review` está apagado a propósito:
el proyecto lo mantiene una sola persona, que es quien mergea el release (lo que crea el tag)
y quien aprueba. Si
se suma más gente, conviene encenderlo.

La primera vez que se publican las imágenes, GHCR crea los paquetes `menta-api` y
`menta-bff` vinculados al repositorio por la etiqueta `org.opencontainers.image.source`.
El servidor las lee con el PAT de solo lectura de la sección 2.7 del runbook.

Los paquetes no se pueden descargar sin credenciales. El 2026-11-03 se pidió al registro un
token anónimo de lectura (`https://ghcr.io/token?scope=repository:urrestarazu-org/menta-api:pull`,
y lo mismo para `menta-bff`): respondió `401 authentication required`, mientras que un
paquete público de control (`github/super-linter`) devolvió 200. La configuración exacta de
visibilidad de cada paquete no se consultó por la API de paquetes, porque pide un token con
`read:packages` que la sesión de `gh` no tenía.

### Contrato con `deploy.sh`

La clave de despliegue ejecuta siempre `/opt/menta/deploy.sh` (comando forzado de
`authorized_keys`). El workflow le entrega dos cosas:

- los dos digests, como comando SSH. El servidor los recibe en `SSH_ORIGINAL_COMMAND`:
  `sha256:<64 hex de la API> sha256:<64 hex del BFF>`;
- por la entrada estándar, un `tar.gz` con `prod/` y `nginx/conf/conf.d/` de
  `infra/docker/`. Así el compose y el `nginx.conf` del servidor son siempre los del
  tag que se despliega, sin clonar el repositorio ni dejar credenciales de Git en el
  VPS.

`deploy.sh` valida los dos digests y el contenido del `tar.gz` (solo archivos y
carpetas dentro de esas dos rutas, tope de 5 MB) antes de usarlos: es lo que se ejecuta
con la clave. Después hace, en este orden:

1. toma un lock (un solo deploy a la vez) y deja la configuración en `/opt/menta/stack`;
2. `mysqldump` de MySQL a `/opt/menta/backups` (se conservan los últimos 14; si el
   backup falla o queda incompleto, no se despliega);
3. descarga las imágenes por digest (si falla, nada cambió);
4. guarda los digests vigentes en `/opt/menta/previous-digests` y escribe los nuevos
   en `/opt/menta/.env`;
5. `docker compose up -d` (Nginx se recrea solo si cambió la configuración);
6. espera hasta 240 s a que API, BFF y Nginx respondan UP;
7. deja de cada imagen solo la actual y la anterior.

Una salida distinta de 0 hace fallar el job `deploy`. Si el health check no llega a UP, el
script no revierte nada por su cuenta: imprime el comando para volver a la versión
anterior (ver "Rollback"). `deploy.sh` no se actualiza solo: si el release trae una
versión distinta de la instalada, lo avisa en el log y hay que reinstalarlo a mano
(runbook, sección 2.10).

El stack que levanta `deploy.sh` corre siempre con el perfil `prod`. La demo pública no
usa el perfil `demo` (`DemoProfileGuard` no permite combinarlo con `prod`): sus datos se
cargan a mano sobre este mismo despliegue (runbook, sección 2.15, y la enmienda #380 de
[ADR-0045](adr/0045-despliegue-vps-donweb.md)).

### Rollback

El rollback es **manual**: si el health check falla, el script termina con error y
se vuelve a ejecutar con los digests de la release anterior
(`/opt/menta/deploy.sh $(cat /opt/menta/previous-digests)`; pasos y restauración del
backup en el runbook, sección 2.10). No existe rollback
automático de base de datos: Flyway solo avanza. Si la release trajo una migración
incompatible con la versión anterior, se restaura el backup previo al deploy. Las
migraciones destructivas se ejecutan solo en una release posterior a dejar de usar
los datos o columnas.

El rollback automático condicionado a evidencia de compatibilidad (ADR-0018) y la
publicación del JAR en GitHub Packages quedan fuera del flujo actual: el JAR se
adjunta a la GitHub Release.
