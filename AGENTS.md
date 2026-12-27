# Estado del repositorio (leer primero)

- El repositorio es **solo documentación hoy**. Antes de escribir código, revisar `docs/02-ARCHITECTURE.md`, `docs/27-CLEAN-ARCHITECTURE-GUIDE.md`, `docs/24-LOCAL-DEV-SETUP-REQUIREMENTS.md` y los ADRs relevantes; el scaffold que crees debe satisfacer esos contratos.
- Stack objetivo: Java 21 + Spring Boot 3 monolito modular (`api`) compuesto por `api:app`, cliente Android Kotlin + Jetpack Compose, Node 20.11.1 para assets web, Docker Compose para helpers de infraestructura.

# Boundaries y ownership de módulos

- La API es un único JAR construido desde los módulos `auth`, `billing`, `virtual`, `physical`, más `api:shared` para contratos cross-module mínimos. `api:app` conecta todo; puede hospedar orquestación pero **sin lógica de dominio**.
- La interfaz web es un JAR BFF separado que habla con la API por HTTP; los clientes del navegador nunca hablan directamente con la API ni almacenan tokens.
- Cada módulo backend debe seguir `domain -> application -> infrastructure` (sin dependencias inversas). `domain` permanece libre de frameworks, `application` expone puertos/casos de uso, `infrastructure` posee adaptadores, controllers, persistencia y config.
- La colaboración entre módulos siempre va a través de interfaces Java (típicamente definidas en `api:shared`). Prohibido: compartir entidades JPA, repositorios, SQL joins, llamadas HTTP, messaging, o cualquier infraestructura de otro módulo.
- Android replica la misma dirección (`presentation -> domain <- data`), con el wiring de Hilt aislado en `di`.

## Documentación de código

- Las interfaces públicas de `domain` y los puertos de `application` deben incluir Javadoc descriptivo: responsabilidad, semántica relevante, invariantes y efectos no obvios.
- No repetir la firma; documentar el porqué y los límites arquitectónicos cuando aporten contexto.

# Datos y migraciones

- Schema único de MySQL `menta`; las tablas tienen prefijo por módulo (`auth_`, `billing_`, etc.). Las foreign keys y queries nunca deben cruzar prefijos de módulo.
- Flyway en `api:app` es el único componente autorizado a modificar el schema. Hibernate permanece en `ddl-auto:validate`; las migraciones fallidas se arreglan con nuevas migraciones, no rollbacks.
- Redis es requerido con `maxmemory-policy noeviction` para locks/blacklists; Caffeine cachea solo datos reconstruibles.

# Entorno local

- Herramientas requeridas: JDK 21, Node 20.11.1, Docker Compose, Gradle wrapper (generar en Fase 0), cliente HTTP Bruno (colección `bruno/` versionada). **No** depender de Gradle instalado globalmente.
- `docker compose up -d` debe iniciar MySQL 8 (DB `menta`, usuario app no-root), Redis, y el stack de observabilidad (OTel/Loki). Las credenciales vienen de un `.env` no versionado.
- Una vez scaffoldeado, los comandos base esperados son:
  ```bash
  docker compose up -d
  ./gradlew check      # ejecuta style + tests + ArchUnit + quality gates
  ./gradlew :api:app:bootRun
  ./gradlew :bff:bootRun
  ```

# Quality gates y testing

- Cada módulo debe incluir tests de ArchUnit que refuercen: sin Spring/JPA en `domain`/`application`, sin acceso a infraestructura o repositorios foráneos, controllers delegando solo a través de puertos.
- CI (GitHub Actions) debe ejecutar: build backend, Checkstyle, tests unitarios + ArchUnit, JaCoCo, SonarCloud, Playwright, Gatling, y Trivy antes del merge. Conectar estos en `./gradlew check`/workflows mientras el código aterriza.
- Observabilidad (Logback JSON + OpenTelemetry) es parte de la definición de done—asegurar que los nuevos servicios emitan `correlationId` y respeten las reglas de retención de 90 días descritas en docs.

## Contrato y documentación HTTP

- Cada vez que se agregue, modifique o elimine un endpoint de la API —incluyendo ruta, método, parámetros, autenticación, respuestas, errores o rate limits— verificar si corresponde actualizar la colección versionada de Bruno en `bruno/` y el contrato OpenAPI/Swagger.
- Cuando el endpoint esté cubierto por Bruno, ajustar la request, sus variables y aserciones para que representen el contrato real; no dejar ejemplos o expectativas obsoletos.
- Cuando exista documentación OpenAPI/Swagger para el área afectada, actualizar paths, schemas, seguridad, códigos de respuesta y ejemplos en el mismo cambio. Si todavía no corresponde documentarlo, dejar explícito el motivo en la entrega.
- Los contratos de `api/openapi/` son OpenAPI 3.1: un campo que admite nulo se escribe `type: ["string", "null"]` (y un enum nulo lleva `null` en su lista), nunca `nullable: true`, que es de 3.0 y hace fallar el job `openapi-validation` del CI. Antes de abrir el PR de un cambio que toque un contrato, correr `redocly lint` con el comando de `api/openapi/README.md` («Validación local»).

# Workflow y delivery

## Git Flow

El proyecto sigue Git Flow con las siguientes ramas:

| Rama | Propósito | Protección |
|------|-----------|------------|
| `main` | Producción estable | Requiere PR, sin force push (ver "Reglas" por el merge de releases) |
| `develop` | Integración (rama default) | PRs apuntan acá por defecto |
| `feature/*` | Desarrollo de funcionalidades | Temporal, se elimina post-merge |
| `release/*` | Preparación de release | Temporal, se elimina post-merge |
| `hotfix/*` | Fixes urgentes en producción | Temporal, se elimina post-merge |

### Flujo de trabajo

```
1. feature/* → PR → develop       (desarrollo normal)
2. develop → release/vX.Y.Z       (preparar release)
3. release/* → PR → main          (publicar)
4. Tag vX.Y.Z automático al mergear (release-tag.yml; versión = nombre de la rama)
5. sync/main-to-develop-X.Y.Z → PR → develop   (backport de main, con merge commit)
```

### Reglas

- **Commits**: Usar Conventional Commits (`feat:`, `fix:`, `docs:`, `chore:`, `refactor:`).
- **PRs**: Mergear via squash una vez que CI está verde. Nunca agregar atribuciones de AI.
- **Release a `main`**: el PR `release/*` → `main` se mergea con merge commit, no con squash, para que `main` y `develop` compartan historia (detalle en `docs/16-CICD-PIPELINE.md`, "Git Flow y releases").
- **Backport a `develop`**: después de cada release o hotfix a `main`, una rama `sync/main-to-develop-<versión>` (desde `develop`, mergeando `origin/main`) con PR a `develop` y merge commit. Se comprueba con `git rev-list --count origin/develop..origin/main` = 0. Con "Require branches to be up to date" activo, sin el backport el release siguiente sale desactualizado (detalle en `docs/16-CICD-PIPELINE.md`, "Backport de `main` a `develop`").
- **Tags**: Releases se tagean `vMAJOR.MINOR.PATCH` y publican JAR + imágenes GHCR usando digests inmutables. El tag de un release estable lo crea `release-tag.yml` al mergear a `main` el PR `release/X.Y.Z` o `hotfix/X.Y.Z` (la versión sale del nombre de la rama) y lanza `release.yml`; no se crea a mano. Los pre-releases (`vX.Y.Z-rc.N`) siguen siendo manuales. Un tag publicado nunca se mueve ni se borra (detalle en `docs/16-CICD-PIPELINE.md`, "Crear y publicar el tag").
- **Actions**: Los workflows de deployment deben pinear cada GitHub Action a un SHA completo (sin `latest`).

### Sincronización con origen

- Antes de crear, actualizar o mergear un Pull Request, ejecutar `git fetch origin` y verificar que la rama esté actualizada respecto de su rama base remota.
- Si la rama quedó detrás de su base, integrarla mediante rebase o merge según la política del repositorio; al rebasear una feature ya publicada, usar `git push --force-with-lease`, nunca `--force`.

# Guía de selección de modelos

Antes de iniciar una tarea, sugerir el modelo apropiado según la complejidad:

## Modelos Anthropic Claude

| Modelo | Mejor para | Evitar para |
|--------|------------|-------------|
| **Fable 5** | Investigación, tareas de varios días, razonamiento más capaz | Ediciones rápidas, tareas sensibles al costo |
| **Opus 4.8** | Proyectos complejos, flujos agénticos, programación | Q&A simple, documentación |
| **Sonnet 5** | Tareas diarias, escritura, balance costo/rendimiento | Análisis arquitectónico profundo |
| **Haiku 4.5** | Respuestas rápidas, alto volumen, bajo costo | Razonamiento complejo, refactors multi-archivo |

### Mapeo Tarea-Modelo

| Tipo de Tarea | Modelo Recomendado |
|---------------|-------------------|
| Scaffold de nuevo módulo | Opus 4.8 |
| Refactoring multi-archivo | Opus 4.8 / Fable 5 |
| Diseño de arquitectura | Fable 5 |
| Edición de archivo único | Sonnet 5 / Haiku 4.5 |
| Actualizaciones de documentación | Sonnet 5 |
| Verificaciones rápidas de estado | Haiku 4.5 |
| Code review | Opus 4.8 |
| Debug de issue complejo | Opus 4.8 / Fable 5 |
| Investigación | Fable 5 |

## Modelos Google Gemini

| Modelo | Mejor para |
|--------|------------|
| **Gemini Flash** | Ediciones simples, actualizaciones de archivo único, verificaciones rápidas |
| **Gemini Pro** | Diseño arquitectónico, refactoring multi-módulo, análisis profundo |

# Project Skills

Los siguientes skills están disponibles en este proyecto:

## prcreator

**Path:** `skills/prcreator/SKILL.md`

**Trigger:** create a PR, open a pull request, gh pr create, crear un PR, hacer pull request

**Descripción:** Orquesta la creación de Pull Requests en GitHub usando el CLI `gh` local. Aplica formato Conventional Commits v1.0.0, detecta automáticamente scope desde los archivos modificados, respeta branch protection, y genera body estructurado según el tipo de PR (feat, fix, hotfix, docs, etc.).

**Características:**
- **Verificación de PRs duplicados** (STEP 2 CRÍTICO): Detecta PRs existentes del mismo branch ANTES de crear uno nuevo
- Auto-detección de tipo de PR desde commits y branch name
- Scope inferido automáticamente desde paths modificados (auth, billing, virtual, physical, etc.)
- Detección de breaking changes (BREAKING CHANGE: o `!`)
- Templates específicos por tipo con checklist en español
- Respeta Git Flow (feature/* → develop, hotfix/* → main)
- Validación de ambiente (gh auth, branch pushed, etc.)

**⚠️ IMPORTANTE - Lección aprendida:**
- SIEMPRE verificar PRs existentes ANTES de crear uno nuevo (`gh pr list --head <branch>`)
- Un mismo branch puede tener múltiples PRs abiertos si apuntan a diferentes bases
- Si un PR existe con base incorrecta: actualizar base (`gh pr edit --base`) o cerrar y recrear
- Nunca crear PR duplicado - actualizar el existente o corregir su base
