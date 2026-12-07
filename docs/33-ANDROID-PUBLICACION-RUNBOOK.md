# Runbook de publicación de la app Android en Google Play

Guía operativa de la parte **de la consola de Google Play** para publicar la app Android de Menta Dance (#896 y #897, partes de #773). Cubre la cuenta, la ficha de la tienda, los formularios, las pruebas y la salida a producción. La parte técnica (keystore de subida, variables de entorno, generar y comprobar el AAB, política de versionado) está en [`android/README.md`](../android/README.md), sección «Publicar una versión»: aquí solo se enlaza, no se repite.

## Metadata

- **App**: `com.menta.android` (`versionCode = 1`, `versionName = "0.1.0"`, `minSdk = 29`, `targetSdk = 36`), backend de producción `https://api.mentadance.com`
- **Política de privacidad pública**: `https://mentadance.com/politica-privacidad`
- **Estado (2026-12-07)**: el keystore de subida se creó fuera del repositorio el 2026-12-07 (el respaldo y el gestor de contraseñas son responsabilidad de la persona titular). **La cuenta de Play Console es de tipo personal y ya está creada** (informado por la persona titular el 2026-12-07; la verificación de identidad y de dispositivo no está confirmada). La app se creó y el primer AAB (`1 (0.1.0)`) se subió a la pista **interna** el 2026-12-07 (ver el registro de la sección 7.5). Falta todo lo demás: ficha, formularios, prueba cerrada y producción.
- **Fuentes**: todo lo que se afirma sobre Google Play lleva una referencia `[Fn]` a la tabla de la sección 10, con su URL; **todas las páginas se leyeron el 2026-12-07**. Las políticas de Google cambian: antes de ejecutar cada paso hay que releer la fuente. Lo que no se pudo comprobar está en la sección 9 («No verificado»), no en el cuerpo.

> No se registran contraseñas, claves, huellas ni datos personales de la persona titular en este documento. Las credenciales de la cuenta de Play Console, del keystore y de la cuenta de prueba para el revisor viven en el gestor de contraseñas de la persona titular.

---

## 1. Resumen del estado y de la ruta crítica

### 1.1 Qué falta, en orden

| # | Paso | Depende de | Espera de calendario |
|---|---|---|---|
| 1 | Decidir el tipo de cuenta (personal u organización) | decisión de la persona titular (sección 9.2) | ninguna |
| 2 | Crear y verificar la cuenta de Play Console | 1 | pago hasta 5 días; D-U-N-S hasta 30 días si es organización [F5]; revisión de identidad «unos días» [F7] (sin plazo oficial) |
| 3 | Crear la app, cargar la ficha, completar los formularios | 2 | solo trabajo propio |
| 4 | Subir el primer AAB firmado a la pista **interna** | 3 y #895 | minutos [F22] |
| 5 | Prueba **cerrada** con ≥ 12 testers durante ≥ 14 días continuos (**solo cuenta personal**) | 4 | **14 días mínimo** [F1] |
| 6 | Solicitar acceso a producción y publicar | 5 | Google «suele» responder en 7 días, puede tardar más [F1] |

**Ruta crítica**: verificación de la cuenta → prueba cerrada de 14 días → revisión de la solicitud de producción. Si la cuenta es personal, la suma mínima desde que se sube el primer AAB es **14 + hasta ~7 días** (estimación a partir de [F1]), sin contar la verificación de la cuenta. Por eso conviene crear la cuenta ya, antes de tener el AAB definitivo.

### 1.2 Requisito de prueba cerrada

Según [F1] (leído 2026-12-07):

- Aplica a las **cuentas personales creadas después del 13 de noviembre de 2023**. Una cuenta nueva (como la que se creará) entra en esa regla.
- Hay que correr una **prueba cerrada con un mínimo de 12 testers que hayan estado inscritos (opted in) de forma continua durante al menos 14 días**. Si un tester se da de baja y vuelve, necesita otro período consecutivo de 14 días.
- La pista que sirve es la **cerrada**; la interna no cuenta como esa prueba [F1].
- Con la prueba cumplida se usa **Apply for production** en el Dashboard y se completan tres secciones: «About your closed test», «About your app/game» y «About your production readiness» [F1].
- El artículo [F1] **no menciona las cuentas de organización**: su alcance es solo «cuentas personales nuevas».

### 1.3 Qué opción encaja

| | Cuenta personal | Cuenta de organización |
|---|---|---|
| Qué es | Para uso personal; permite monetizar [F3] | Para actividades comerciales, profesionales o gubernamentales; mismas funciones centrales [F3] |
| Prueba cerrada de 12 testers / 14 días | **Sí**, si se creó después del 2023-11-13 [F1] | El artículo oficial [F1] solo habla de cuentas personales (la ausencia para organizaciones es lo único verificado) |
| Verificación de dispositivo | Hay que verificar acceso a un celular Android real con la app móvil Play Console, antes de publicar [F4][F7] | No figura en las fuentes leídas para organizaciones |
| Documentos | Documento de identidad oficial del gobierno [F7] | D-U-N-S, documento de identidad oficial y documento oficial de la organización [F7] |
| D-U-N-S | No | **Obligatorio** [F2]; gratis en Dun & Bradstreet; la solicitud puede tardar hasta 30 días; el nombre y la dirección legales del perfil de pagos deben coincidir exactamente con el registro de D&B [F3][F5] |
| Datos públicos en Google Play | Nombre legal, país y email del desarrollador (la dirección completa «si monetizás») [F5] | Nombre legal, D-U-N-S, dirección legal, email y teléfono del desarrollador [F5] |

Recomendación (no es una fuente): si **no existe una persona jurídica** que titule la academia, la cuenta personal es la única opción práctica y el cronograma debe contar con los 14 días de prueba. Si existe una persona jurídica con D-U-N-S (o puede obtenerlo), la cuenta de organización evita la prueba de 12 testers, a cambio de la espera del D-U-N-S (hasta 30 días) y de exponer públicamente los datos de la organización. Decisión pendiente: sección 9.2.

---

## 2. Cuenta de Play Console

### 2.1 Requisitos y costo

- Mayor de 18 años y una cuenta de Google; aceptar el Acuerdo de Distribución de Google Play; **pago único de USD 25**; elegir tipo de cuenta; completar la verificación de identidad [F4].
- Tarjetas aceptadas: Mastercard, Visa, American Express, Discover (solo EE. UU.) y Visa Electron (fuera de EE. UU.); **no** se aceptan tarjetas prepagas; la aceptación varía por país [F4].
- «Si esta información no es válida, Google no reembolsa la tarifa de registro» [F4]. Por eso conviene tener a mano el documento y una tarjeta a nombre de quien titula la cuenta antes de pagar.
- Recomendación (no es una fuente): usar una cuenta de Google dedicada a Play Console y no la personal del día a día; la fuente solo exige «una cuenta de Google».

### 2.2 Qué se pide

Cuenta personal [F5][F7]:

- Nombre del desarrollador (puede diferir del legal), nombre y dirección legales (salen del **perfil de pagos de Google** vinculado), email y teléfono de contacto, email del desarrollador.
- Email de contacto, teléfono de contacto y email del desarrollador se confirman con un código de un solo uso (6 dígitos) y deben seguir funcionando durante toda la vida de la cuenta [F5][F7].
- Documento de identidad oficial, vigente, en color y legible, no una fotocopia; los datos del documento deben coincidir exactamente con el perfil de pagos [F7][F8].
- Verificación de dispositivo: acceso a un celular Android real con la app Play Console, requisito previo a publicar [F4][F7]. Hay que tener un dispositivo a mano.
- Estado de comerciante («trader status») donde la normativa lo exige, por ejemplo UE y Reino Unido [F5]. Depende de los países de distribución (sección 9.2).

Cuenta de organización: además, D-U-N-S, nombre de la organización, teléfono y sitio web de la organización y contacto [F5]; las cuentas creadas desde febrero de 2024 deben verificar un sitio web [F7].

### 2.3 Datos públicos

- Cuenta personal: Google muestra nombre legal, país y email del desarrollador; el contacto (email y teléfono) no se muestra a los usuarios [F5]. [F5] agrega que, si se monetiza, se muestra la dirección completa; [F6] no menciona la dirección entre los datos públicos de las cuentas personales. **Las dos páginas no coinciden**: la app es gratuita y no monetiza, pero se debe confirmar en la consola qué se muestra antes de cargar la dirección (sección 9.1).
- Cuenta de organización: se muestran nombre legal, D-U-N-S, dirección legal, email y teléfono del desarrollador [F5][F6].
- Contacto específico de la app (soporte): se puede fijar en Store settings, separado de los datos de la cuenta [F5].

### 2.4 Cuánto tarda

- Verificación del método de pago: hasta 5 días; D-U-N-S: hasta 30 días [F5].
- Revisión de la identidad tras enviar los datos: «puede tardar unos días» [F7]. No hay un plazo oficial más preciso en las fuentes leídas.
- La cuenta debe verificarse antes de poder enviar apps a revisión [F7].
- Mantener los datos al día: si Google no puede verificar los datos, las apps pueden retirarse hasta reverificar [F8].

### 2.5 Registro del alta (completar al ejecutar)

| Dato | Valor |
|---|---|
| Fecha de creación de la cuenta | informada el 2026-12-07 (confirmar la fecha exacta en la consola, porque define si aplica la regla de las cuentas posteriores al 2023-11-13) |
| Tipo de cuenta | **Personal** (se ve en «Detalles de la cuenta → Acerca de ti») |
| Fecha de verificación de identidad | _pendiente_ |
| Fecha de verificación del dispositivo | _pendiente_ |
| Dónde están las credenciales | gestor de contraseñas de la persona titular (no se anota aquí) |

---

## 3. Alta de la app y Play App Signing

### 3.1 Crear la app

Play Console → **Create app**. Según [F9]:

| Campo | Qué poner | ¿Reversible? |
|---|---|---|
| Nombre | `Menta Dance` (máx. 30 caracteres [F9]) | sí, se puede cambiar |
| Idioma predeterminado | `es-419` o el español que ofrezca la consola (confirmar el código en la lista) | no está documentado si se puede cambiar [F9]: elegirlo bien |
| App o juego | **App** | sí, se puede cambiar [F9] |
| Gratis o de pago | **Gratis** | **No: una app ofrecida gratis no puede pasar a paga**; para cobrar habría que crear otra app con otro `applicationId` [F11]. De paga a gratis sí. |
| Email de contacto | uno de soporte de la academia (no el de la cuenta) | sí |
| Declaraciones | Políticas del programa para desarrolladores, leyes de exportación de EE. UU. y Términos de Play App Signing [F9] | — |

La app no cobra dentro de la app: los pagos de clases presenciales se hacen en la web (Mercado Pago o transferencia), así que «gratis» es coherente con el producto actual. Si en el futuro se quisiera vender algo dentro de la app habría que decidirlo antes de crear la ficha (sección 9.2).

### 3.2 `applicationId`

`com.menta.android`. Los nombres de paquete son «únicos y permanentes»; «no se pueden eliminar ni reutilizar» [F9]. Si se publica con otro nombre por error, hay que crear una app nueva. Verificarlo contra `android/build.gradle.kts` antes de subir el primer AAB.

### 3.3 Activar Play App Signing y registrar la upload key

Según [F10]:

1. Al crear la app, esta queda inscrita por defecto en Play App Signing con claves generadas por Google; la inscripción efectiva ocurre al subir el primer bundle. Configurarlo requiere permiso de administrador.
2. La **upload key** es la del keystore de subida creado el 2026-12-07 (ver [`android/README.md`](../android/README.md) § 1). Antes de que una release llegue a prueba abierta o producción se puede cambiar la clave de firma de la app (por ejemplo, aportar una propia); para esta app **se deja la clave que genera Google**.
3. Exportar el certificado público de la upload key, solo si se necesita cargarlo o registrar una huella (por ejemplo, para un reinicio de la upload key). Es un certificado **público**, no un secreto; no entra al repositorio:

   ```bash
   keytool -export -rfc \
     -keystore <ruta-fuera-del-repo>/menta-upload.jks \
     -alias <alias-de-la-clave> \
     -file <ruta-fuera-del-repo>/upload_certificate.pem
   ```

   `keytool` pide la contraseña por la terminal; no se pasa en la línea de comandos.
4. Para comprobar que el AAB sale firmado con la upload key, la huella SHA-256 del AAB (`keytool -printcert -jarfile ...`, `android/README.md` § 4) debe coincidir con la que muestra la consola en la página de Play App Signing. El README la llama «App integrity»; [F10] la llama «Play app signing page»: confirmar el nombre real al ejecutarlo.

### 3.4 Si se pierde la upload key

Con Play App Signing activo no se queda sin poder actualizar: se crea una nueva upload key, se exporta su certificado en PEM (comando de arriba) y se usa **Request upload key reset** en la sección «Upload key certificate» de la página de Play App Signing, con el motivo y el PEM [F10]. Esto **no** aplica a la clave de firma de la app si fuera autogestionada [F10]. No se verificó cuánto tarda Google en aprobarlo (sección 9.1).

### 3.5 Requisito de `targetSdk`

Las apps nuevas y las actualizaciones deben apuntar a **Android 16 (API 36) o superior desde el 2026-08-31** [F26]. La app ya declara `targetSdk = 36`: cumple a la fecha de este documento. Hay que revisar la tabla de [F26] antes de cada subida: el nivel exigido sube cada año.

---

## 4. Política de privacidad

### 4.1 Requisitos de Google

- Hay que cargar la URL de la política en el campo designado de la consola **y también incluirla dentro de la app** (un enlace o el texto) [F17][F21].
- La URL debe estar activa, ser pública, con SSL, accesible sin login ni restricción geográfica, ser una página web normal (no un PDF), aplicar específicamente a la app y explicar cómo se recopilan, usan y comparten los datos, incluidos los destinatarios [F17].
- La política es obligatoria para completar el formulario Data safety y para completar «Target audience and content» [F14][F16].

### 4.2 Cómo se leyó la política y la app

- Política: `bff/src/main/resources/templates/legal/politica-privacidad.html`, revisada el 2026-12-07. **No se modificó**: su contenido legal es decisión de la persona titular. Los cambios se proponen más abajo.
- App: `android/src/main` (manifest, recursos, código), `android/build.gradle.kts` y `gradle/libs.versions.toml`, revisados el 2026-12-07.

**Hechos de la app, verificados en el código:**

- **Permisos**: solo `android.permission.INTERNET` (`AndroidManifest.xml`). Sin cámara, ubicación, contactos, almacenamiento ni notificaciones. La app **muestra** el QR (lo genera con ZXing core), no lo lee, así que no pide cámara. Un permiso normal como `INTERNET` no requiere el formulario de declaración de permisos, que cubre permisos de alto riesgo o sensibles (ejemplos de [F19]: SMS y registro de llamadas); [F19] no nombra `INTERNET` explícitamente (sección 9.1).
- **SDK de terceros**: ninguno de analítica, caídas, anuncios, Firebase ni pagos. Las dependencias son AndroidX/Compose, Hilt, OkHttp, kotlinx-serialization, coroutines, Navigation y ZXing core. No hay referencias a Mercado Pago ni a Bunny.net en `android/`.
- **Red**: solo `https://api.mentadance.com` en `release`; el cleartext (`http://10.0.2.2:8081`) existe únicamente en `debug`. Sin interceptor de logs: los tokens no llegan a ningún log.
- **Datos que la app envía**: email y contraseña al iniciar sesión; el token de acceso (JWT) en cada pedido; el refresh token al renovar; el identificador de la clase al pedir el QR; el rango del mes al pedir la asistencia.
- **Datos que la app guarda**: el JWT de acceso, **solo en memoria**; el refresh token **cifrado con AES-GCM** con una clave no exportable del Android Keystore, en `SharedPreferences` (solo texto cifrado y nonce). No hay base de datos local ni caché de clases o asistencia.
- **Copias de seguridad**: `android:allowBackup="false"`, y además el archivo del refresh token está excluido de la copia en la nube y de la transferencia de dispositivo.
- **QR de acceso**: la credencial del QR es de corta duración, se renueva mientras la pantalla está visible, y la pantalla del QR bloquea capturas y miniatura de recientes (`FLAG_SECURE`).
- **Quién puede usar la app**: solo el rol `STUDENT`; si inicia sesión otro rol, la sesión se revoca.
- **Qué muestra**: Mis clases (curso, horario, instructor), QR de acceso con confirmación de ingreso, historial de asistencia por mes, cierre de sesión.
- **Lo que la app no hace**: no tiene alta de cuenta, ni recuperación de contraseña, ni baja de cuenta, ni pagos. Hasta #905 tampoco tenía enlace a la política de privacidad; desde #905 lo tiene en el login y en el menú lateral (se abre en el navegador).

### 4.3 Comparación punto por punto

| Qué hace la app | Qué dice la política | Falta o sobra |
|---|---|---|
| Envía **email y contraseña** al iniciar sesión (HTTPS) | §1: «nombre, email y contraseña (se guarda cifrada)»; §6: conexión cifrada, hash | **OK.** No nombra a la app: dice «sitio»/«cuenta» en general. Falta decir que la política también rige para la app Android. |
| Guarda un **refresh token cifrado** en el dispositivo y un JWT en memoria | §1 «Técnicos»: solo «la cookie de sesión» de la web | **Falta**: describir que la app guarda un token de sesión cifrado en el celular, para qué (mantener la sesión) y que se borra al cerrar sesión. |
| Pide y muestra el **QR de acceso** (credencial temporal por clase) | No menciona QR ni credenciales de acceso | **Falta**: explicar que se genera una credencial temporal para registrar el ingreso a la clase y que el ingreso queda registrado. |
| Muestra el **historial de asistencia** y las clases con lugar confirmado | §1 «De uso»: «las clases presenciales a las que asistís» | **Cubierto en lo esencial.** Falta aclarar que incluye la hora de ingreso y si fue por QR o en recepción. |
| El rol, nombre del instructor y curso salen del servidor | No se menciona al instructor como dato de terceros | **Opcional**: aclarar que se muestran nombres de instructores. No es un dato recopilado del alumno. |
| **No usa analítica, anuncios, ni SDK de terceros** | §3: «No vendemos tus datos», proveedores como pagos y envío de emails | **Falta** decir expresamente que la app no incluye publicidad ni analítica de terceros (es verdad y ayuda al Data safety). **Sobra / no aplica a la app**: Mercado Pago y envío de emails, que la app no usa (la política es de toda la plataforma: aclararlo). |
| Los datos viajan a `api.mentadance.com`, alojado en un VPS (DonWeb); hay backups cifrados en almacenamiento de objetos (R2) y videos en Bunny.net, según [`docs/32-VPS-DONWEB-RUNBOOK.md`](32-VPS-DONWEB-RUNBOOK.md) | §3 solo nombra «procesador de pagos» y «servicio de envío de emails» | **Falta** nombrar (o describir por categoría) el alojamiento y el almacenamiento de backups; verificar si implican transferencia internacional de datos (la política cita la Ley 25.326). Bunny.net no lo usa la app, pero sí la plataforma. |
| **Conservación**: el refresh token se borra al cerrar sesión; en el servidor, la cuenta sigue activa | §4: «mientras la cuenta esté activa y durante los plazos legales y contables… después se eliminan o se anonimizan» | **Vago**: no hay plazos concretos ni qué datos exactos se anonimizan. Google pide indicar con claridad las prácticas de retención si se conservan datos por seguridad, fraude o normativa [F20]. |
| **No hay baja de cuenta** en la app ni en la web; la API no tiene endpoint de baja de usuario (búsqueda en `api/` y `bff/`, 2026-12-07) | §5: acceso, rectificación y supresión «escribinos desde la página de contacto» | **Brecha**: el derecho existe en el texto pero no hay un procedimiento. Ver sección 4.4. |
| La app es solo para alumnos; el alta pide **nombre, apellido, email, teléfono y fecha de nacimiento (opcional)** (`register.html`) | §1 lista nombre, email y contraseña | **Falta** en la política: teléfono y fecha de nacimiento. Es un dato de la web, pero la política que se enlace desde la ficha debe describirlo. |
| La fecha de nacimiento permite saber si hay **menores** | No hay mención a menores | **Falta**: indicar a partir de qué edad se puede abrir una cuenta y cómo se trata a menores (consentimiento de madre/padre/tutor). Depende de la decisión de público objetivo (sección 5.3). |
| — | Cabecera «Este texto es una versión de partida, pendiente de revisión por el titular…» (`review-notice`) | **Hay que sacarlo antes de enviar a revisión**: la página pública lo muestra y contradice «política vigente». No se tocó. |
| — | No identifica al **responsable del tratamiento** (nombre/razón social y domicilio) ni da un email directo | **Falta**: Google exige que la política aplique a la app y describa quién recopila los datos [F17]; el domicilio y el email salen hoy de la página de contacto, que muestra «Datos de contacto pendientes de configuración» si no están cargados. Confirmar que estén cargados. |
| — | No menciona **el enlace en la app** | **Resuelto en la app por #905** (no en la política): enlace «Política de privacidad» en el login y en el menú lateral, que abre `https://mentadance.com/politica-privacidad` en el navegador [F17][F21]. Falta verificarlo en el build de release firmado. |

### 4.4 Eliminación de cuenta (Account deletion)

**Qué exige Google** (leído 2026-12-07):

- Aplica a las apps que permiten crear una cuenta **desde la app**, incluida la que **envía al usuario a un flujo de alta fuera de la app** [F20][F21].
- Si aplica: una opción de baja **dentro de la app**, fácil de encontrar; **y** un enlace web, funcional, que mencione la app o al desarrollador, donde se pueda pedir la baja sin reinstalar; ese enlace se ingresa en el formulario de la consola. Desactivar o «congelar» la cuenta **no** cuenta como baja; hay que borrar también los datos asociados [F20][F21].
- Si se conservan datos por seguridad, fraude o normativa, hay que informarlo claramente (por ejemplo en la política) [F20].
- Todas las apps deben responder las preguntas de «Data deletion» del formulario Data safety [F20][F14]: «¿Tu app ofrece una forma de pedir que se borren los datos?».

**Qué hace hoy el producto** (revisado en el código el 2026-12-07):

- La app Android **no** crea cuentas y **no** enlaza a un alta; solo inicia sesión. La web (`/registro`) sí permite crear cuentas.
- No hay en la app ni en la web una opción de baja de cuenta; la API no expone un endpoint de baja de usuarios (los `DeleteMapping` que existen son de suscripciones, cursos, lecciones y videos).
- La política dice que se puede pedir la supresión por la página de contacto (§5), que es un procedimiento manual no documentado.

**Conclusión honesta**: Google no aclara si una app que solo inicia sesión, con las cuentas creadas en una web del mismo desarrollador, está o no comprendida en este requisito (la fuente solo nombra el alta dentro de la app o el desvío a un flujo de alta externo; sobre este caso no dice nada). **No se puede afirmar que la app esté exenta.** Lo que sí es seguro: (a) el formulario Data safety obliga a contestar si se ofrece forma de pedir la baja; (b) con la política actual la respuesta honesta es «Sí, por contacto» solo si se documenta un procedimiento y se da una URL. Opciones, con su costo:

| Opción | Qué implica | Costo |
|---|---|---|
| A. Declarar el procedimiento manual | Una página web (por ejemplo, una sección en `/contacto` o una página nueva) que explique cómo pedir la baja por email y qué se borra y qué se conserva; URL cargada en el formulario | Bajo; docs/BFF, sin API |
| B. Baja automática | Endpoint en `auth` que borre/anonimice al usuario y sus datos en `billing`, `physical` y `virtual`, botón en la web y en la app | Alto: toca varios módulos y hay que decidir qué conservar por obligaciones contables |
| C. Decir que no se ofrece | Respuesta «No» en el formulario | Posible riesgo de rechazo si Google considera que la app está comprendida; no verificado |

Recomendación: A como mínimo antes de enviar a revisión, y B como issue aparte. La decisión es de la persona titular (sección 9.2).

### 4.5 Cambios de redacción propuestos (no aplicados)

Sugerencias para que la persona titular las revise con su asesoría legal; **no se editó la plantilla**.

1. §1, agregar un punto «**En la app Android**»: «La app guarda en tu celular una credencial de sesión cifrada con el sistema de seguridad de Android, solo para mantener tu sesión iniciada; se borra cuando cerrás sesión. No guardamos tu contraseña en el celular».
2. §1, agregar «**Del alta**: teléfono y, si querés darla, fecha de nacimiento».
3. §1/§2, agregar «**Del ingreso a clases**: cuando mostrás tu QR de acceso generamos una credencial temporal de ese ingreso y registramos la asistencia, con la fecha, la hora y si fue por QR o en recepción».
4. §3, agregar «La app no incluye publicidad ni herramientas de analítica o seguimiento de terceros» y nombrar por categoría al proveedor de alojamiento y de copias de seguridad, aclarando que el pago con Mercado Pago y el envío de emails son funciones de la plataforma web, no de la app.
5. §4, reemplazar la fórmula genérica por plazos concretos (cuántos años se conservan los datos contables y de pagos, qué se borra al dar de baja, qué se anonimiza).
6. §5, describir **cómo** se pide la baja (dirección o formulario, plazo de respuesta) y enlazar la página de baja (sección 4.4).
7. Agregar **responsable del tratamiento** (nombre o razón social, domicilio, email) y una sección sobre **menores** coherente con el público objetivo elegido.
8. Quitar la cabecera «versión de partida» cuando la persona titular termine la revisión.

---

## 5. Formularios de la consola

Todas las respuestas de esta sección son **propuesta, confirmar**: salen del código de la app (sección 4.2) y de las definiciones oficiales leídas; la consola puede cambiar las preguntas. La persona titular es quien responde y quien responde por la exactitud [F14].

El orden importa: antes de «Target audience and content» hay que haber cargado la política, declarado los anuncios y dado las instrucciones de acceso [F16].

### 5.1 Data safety

Reglas de [F14]: «recopilar» es **transmitir datos fuera del dispositivo desde la app**; lo que se procesa solo en el dispositivo no se declara; «compartir» es transferir a un tercero, y no cuenta lo que procesa un proveedor de servicios por cuenta del desarrollador. Es obligatorio completarlo para apps en pruebas cerradas, abiertas y producción; están **exentas las apps solo en pruebas internas**, así que hay que tenerlo listo antes de la prueba cerrada. Exige política de privacidad. Debe mantenerse actualizado.

Propuesta (propuesta, confirmar):

| Pregunta | Respuesta propuesta | Fundamento en el código |
|---|---|---|
| ¿La app recopila o comparte datos? | **Recopila: sí. Comparte: no** | Solo habla con la API propia; sin SDK de terceros |
| Información personal → **Email** | Recopilado, **obligatorio**; propósito: **funcionalidad de la app** y **administración de la cuenta**; no compartido | Se envía en `LoginRequest` |
| Información personal → **ID de usuario** | Recopilado, obligatorio; propósitos: funcionalidad de la app, administración de la cuenta, seguridad; no compartido | JWT y refresh token identifican a la persona; el pedido del QR lleva el id de la clase |
| **Contraseña** | Ver nota abajo | Se envía solo al iniciar sesión por HTTPS; no se guarda |
| Nombre, teléfono, dirección, fecha de nacimiento | **No recopilados por la app** (los pide la web en el alta) | No hay campos ni envíos en la app |
| Actividad en la app → **Otras acciones** (asistencia/QR) | **Decisión de la persona titular**: la app no envía el historial (lo **lee** del servidor), pero pide un QR por clase, lo que revela que la persona piensa asistir. Opción conservadora: declararlo como «Otras acciones», propósito funcionalidad de la app | `OkHttpPhysicalSessionsRepository`, `OkHttpAttendanceHistoryRepository` |
| Ubicación, contactos, fotos, archivos, audio, salud, finanzas, mensajes | **No** | Sin permisos ni código |
| Información y rendimiento de la app (fallos, diagnósticos) | **No** declarado por la app (la app no tiene SDK de fallos) | Ver nota de abajo |
| ID de dispositivo o publicidad | **No** | Sin SDK ni permisos |
| Datos cifrados en tránsito | **Sí** | HTTPS; sin cleartext en `release` |
| ¿Se ofrece forma de pedir el borrado? | Depende de la opción de la sección 4.4 (**A**: «Sí», con URL; **C**: «No») | — |
| Política de privacidad | `https://mentadance.com/politica-privacidad` (con los cambios de 4.5) | — |

Notas:

- **Contraseña**: en la lista de tipos de datos de [F14] **no figura** «contraseña» ni se indica a qué categoría pertenece. La persona titular debe decidir cómo declararla (por ejemplo, junto a «Otra información personal» o dentro de la administración de la cuenta); se registra como pendiente de confirmar en la sección 9.1.
- **Cifrado en reposo**: las preguntas de seguridad que se verificaron son cifrado en tránsito y borrado [F14]. Que la app cifre el refresh token en el celular no se declara como recopilación (es procesamiento local).
- **Datos de Play (Android vitals)**: no se verificó si los datos de caídas que recoge Google por sí mismo deben declararse (sección 9.1).

### 5.2 Clasificación de contenido (IARC)

- Obligatoria para apps nuevas; se completa en **App content** con un email para la correspondencia con IARC y una categoría que se elige antes del cuestionario. Sin clasificación la app queda como «Unrated» y puede ser retirada. Declarar mal el contenido puede llevar a retiro o suspensión [F15][F17].
- Propuesta (propuesta, confirmar): categoría de la app tipo **utilidad/productividad/referencia** o la más cercana que ofrezca la consola (las categorías no se verificaron). Respuestas esperables: sin violencia, sin contenido sexual, sin lenguaje fuerte, sin drogas, sin juegos de azar, **sin contenido generado por usuarios ni interacción entre usuarios**, sin compartir ubicación, sin compras digitales dentro de la app. Se debe contestar la pregunta real que muestre la consola, no esta lista.
- Repetir el cuestionario si cambia el contenido o las funciones de la app [F15].

### 5.3 Público objetivo y contenido

Opciones de edad de [F16]: hasta 5, 6–8, 9–12, 13–15, 16–17 y 18 o más. Reglas relevantes de [F16]:

- Hay que marcar más de un grupo **solo** si la app está diseñada y es apropiada para cada uno; los grupos hasta 12 incluyen niños en la mayoría de los países, y 13–15 y 16–17 pueden incluirlos en algunas jurisdicciones; para menores de 21 hay que considerar la ley local.
- Si el público incluye niños, aplica la política de Familias (incluido usar solo SDK de anuncios certificados) y hay que declarar la recolección de datos personales de niños.
- Marcar **solo «18 o más»** activa la función «Restrict Minor Access».

Propuesta (propuesta, confirmar): la app no está dirigida a niños; es una herramienta de alumnos de una academia. Hay una **decisión de negocio previa**: si la academia tiene alumnos menores de 18 y pueden iniciar sesión, «18 o más» sería falso y debe marcarse el grupo real (por ejemplo 13–15, 16–17, 18+), con la política de menores correspondiente (sección 4.5). Si solo hay alumnos adultos, «18 o más». No se debe marcar «hasta 12» salvo que se quiera aplicar la política de Familias. Pendiente (sección 9.2).

### 5.4 Anuncios

**«No contiene anuncios.»** Es cierto en el código (sin SDK de anuncios). Una declaración errónea puede suspender la app [F17].

### 5.5 Acceso a la app (credenciales para el revisor)

La app exige iniciar sesión y solo funciona con una cuenta de rol `STUDENT`. Google exige instrucciones y credenciales de prueba [F17][F18].

Qué hay que proveer, **sin escribir ninguna credencial aquí**:

- Una **cuenta de prueba de alumno** (`STUDENT`) con email y contraseña **que no caduquen**, reutilizables y válidos desde cualquier ubicación [F18]. Las credenciales se cargan en el campo de la consola (hasta 5 conjuntos de instrucciones [F17]) y se guardan en el gestor de contraseñas de la persona titular.
- Las instrucciones deben estar **en inglés** [F18]. Aunque la app esté en español, hay que redactar en inglés el texto de acceso.
- Esa cuenta debe tener **al menos una clase próxima con lugar confirmado**, o el revisor verá «No tenés clases próximas con lugar confirmado» y no podrá probar el QR. El QR solo se habilita cuando abre el check-in. Esto lo resuelve la demo pública de #380 ([`docs/32-VPS-DONWEB-RUNBOOK.md`](32-VPS-DONWEB-RUNBOOK.md) § 2.15, **sin ejecutar al 2026-12-07**): hasta que esté cargada, producción no tiene clases.
- Una cuenta marcada como `demo` (§ 2.13 del runbook del VPS) **no recibe correos**, incluido el de recuperación de contraseña: la contraseña no se puede recuperar, hay que tenerla guardada.
- Nunca usar credenciales de un alumno real [F19].

### 5.6 Permisos sensibles

Solo se declara `INTERNET`. No hay permisos de alto riesgo, así que **no se espera** formulario de declaración de permisos [F19] (sección 9.1 sobre la mención explícita de `INTERNET`). Si una versión futura agrega permisos, el formulario aparece al subir el bundle y la revisión puede tardar semanas [F19].

### 5.7 Categoría de la app

Se elige en Store settings → App category (tipo «Application» y categoría) [F27]. Las categorías de aplicaciones incluyen Education, Health and Fitness, Lifestyle, Productivity, Business y Sports [F27]. Propuesta (propuesta, confirmar): **Health & Fitness** o **Lifestyle** (no hay una categoría de «danza»). La consola puede mostrar otras; hasta 5 etiquetas, con las más relevantes; los cambios pueden tardar hasta 24 horas en verse [F27]. Si se puede cambiar después de publicar no se verificó.

### 5.8 Datos de contacto

- Email de contacto de la app (obligatorio al crear la app) [F9]; teléfono y sitio web son opcionales según la consola (confirmar).
- Sitio web propuesto: `https://mentadance.com`.
- La persona titular decide qué email se publica (sección 9.2). No se anota aquí.

---

## 6. Ficha de la tienda

### 6.1 Especificaciones oficiales

| Elemento | Especificación | Fuente |
|---|---|---|
| Título | Máx. **30** caracteres; sin emojis, sin mayúsculas innecesarias, sin indicar ranking, precio o promociones | [F9][F13] |
| Descripción corta | Máx. **80** caracteres | [F9] |
| Descripción larga | Máx. **4000** caracteres | [F9] |
| Ícono | **512 × 512 px**, PNG de 32 bits con alfa, máx. 1024 KB | [F12] |
| Gráfico destacado | **1024 × 500 px**, JPEG o PNG de 24 bits (sin alfa) | [F12] |
| Capturas de teléfono | De **2 a 8**; PNG o JPEG, máx. 8 MB cada una; cada lado entre 320 y 3840 px; el lado largo no puede superar 2,3 veces el corto | [F12] |
| Capturas recomendadas | Para apps, al menos 4 con 1080 px mínimo (1080 × 1920 en vertical) | [F12] |
| Video promocional | Opcional; URL de YouTube pública o no listada | [F12] |
| Notas de la versión | Máx. 500 caracteres por idioma | [F23] |

El ícono de la tienda es **distinto** del adaptativo del AAB (#895): el de 512 px es un archivo que se sube en la consola. Los logos originales están fuera del repositorio, en la carpeta `menta-dance-assets-originales` de la persona titular (no versionada); de ahí se exporta el PNG de 512 px y el gráfico de 1024 × 500. **No** se agregan al repositorio sin una decisión aparte.

### 6.2 Capturas de pantalla

Las toma la persona titular en un celular o emulador con el build de `release` y la cuenta de prueba (sección 5.5), no se pueden generar desde el repositorio. Pantallas disponibles: Inicio de sesión, Mis clases, QR de acceso con confirmación de ingreso, Mi asistencia.

**Advertencia (inferida del código, no probada en dispositivo)**: la pantalla del QR y su confirmación de ingreso activan `FLAG_SECURE` (`WindowEffects.kt`), que bloquea capturas y la miniatura de recientes. Es probable que esas pantallas salgan en negro en un celular, en `adb screencap` y en el emulador. Para mostrarlas en la ficha habría que decidirlo aparte: composiciones de diseño (mockups) o un cambio de código en un issue propio. Mientras tanto se pueden usar las capturas de las otras tres pantallas. Ver sección 9.2.

### 6.3 Textos propuestos (propuesta, confirmar)

Se redactan **solo con lo que la app hace hoy**. No prometer reservas, pagos, cursos virtuales ni notificaciones: no están en la app.

**Título** (11 caracteres):

> Menta Dance

**Descripción corta** (75 caracteres):

> Tus clases, tu QR de ingreso y tu asistencia en la academia, en el celular.

**Descripción larga** (unos 1300 caracteres; máx. 4000):

> Menta Dance es la app para alumnos de la academia. Ingresá con la cuenta que ya tenés en mentadance.com y tené a mano lo que necesitás para tus clases presenciales.
>
> Qué podés hacer:
>
> • Ver tus próximas clases con lugar confirmado: curso, día, horario e instructor.
> • Mostrar tu QR de acceso en la entrada. El QR se habilita cuando abre el check-in de la clase, se renueva solo y la pantalla bloquea las capturas para proteger tu ingreso.
> • Ver la confirmación de tu ingreso, con el nombre de la clase y la hora, apenas se registra.
> • Consultar tu historial de asistencia mes por mes, con la hora de ingreso y si fue por QR o en recepción.
> • Cerrar tu sesión cuando quieras.
>
> Cómo empezar: necesitás una cuenta de alumno. Si todavía no la tenés, creála en mentadance.com. Esta app es solo para alumnos: las cuentas de gestión o de instructores no pueden usarla.
>
> Tu privacidad: la app usa una conexión cifrada, guarda tu sesión cifrada en el celular y no incluye publicidad ni herramientas de seguimiento de terceros. Más información en nuestra política de privacidad: https://mentadance.com/politica-privacidad
>
> ¿Dudas o problemas? Escribinos desde la página de contacto de mentadance.com.

Antes de publicar, revisar que el texto no contradiga lo que la app hace en el momento de la subida. La frase sobre capturas bloqueadas es cierta para el QR (código al 2026-12-07); quitarla si se cambia ese comportamiento. La promesa de «no incluye herramientas de seguimiento» depende de que no se agregue ninguna.

**Notas de la primera versión** (≤ 500 caracteres, por idioma):

> Primera versión: inicio de sesión, tus próximas clases, QR de acceso con confirmación de ingreso e historial de asistencia.

---

## 7. Pruebas, producción y subida de versiones nuevas

### 7.1 Pista interna

- Hasta **100 testers**, agregados por email; la versión queda disponible «en minutos»; se puede empezar antes de terminar la configuración de la app. Los testers de la pista interna no son elegibles para pruebas abiertas o cerradas y reciben solo la versión interna [F22].
- La primera subida muestra un nombre y una ficha temporales hasta 48 horas [F22].
- Pasos del artefacto: [`android/README.md`](../android/README.md) § 5 (**Testing → Internal testing → Create new release**). Verificar el AAB en un dispositivo real con la cuenta de prueba (#897).

### 7.2 Prueba cerrada

1. **Testing → Closed testing → Manage track → Testers → Create email list**: nombre de la lista y los emails (de Google) de cada tester, o un CSV (una dirección por línea, sin comas, **no** en UTF-8 con BOM; un CSV sobrescribe lo ya cargado). Límites: hasta 2000 testers por lista, 50 listas por pista y 200 por cuenta. Alternativa: un Google Group [F22].
2. Cargar el AAB como release de la pista cerrada (la política de numeración de `versionCode` está en el README).
3. Copiar el **enlace de inscripción** (opt-in) y enviarlo a los testers. El enlace **solo se muestra cuando el estado de la app es «Published»**; cada tester debe aceptar con ese enlace; los testers no encuentran la app buscando en Play: hay que compartirles la URL [F22].
4. Anotar la **fecha de inicio** en #897.

**Cómo se cuenta el plazo** [F1]: se necesitan **≥ 12 testers inscritos de forma continua durante ≥ 14 días**, y esos 12 deben estar inscritos al momento de pedir producción. Quien se da de baja y vuelve reinicia sus 14 días. Recomendación (no es una fuente): reunir **15 a 20** personas para tener margen ante bajas, y pedirles que **abran la app y la usen** durante el período, porque Google puede pedir más pruebas si hay menos de 12 testers o poca actividad [F1].

**Durante la espera** (recomendaciones):

- Corregir lo que aparezca con **nuevos `versionCode`** sin reiniciar el plazo: [F1] condiciona el plazo a que los testers sigan inscritos y no menciona la versión (inferencia: cambiar de `versionCode` no lo reinicia; confirmarlo en la consola). No quitar ni reemplazar testers.
- Recoger la devolución por un canal fijo (el email o URL de feedback que pide el enlace de inscripción [F22]), porque la solicitud de producción pide describir la participación de los testers, la devolución recogida y qué se cambió [F1].
- Mantener actualizado el Data safety y la ficha si cambian las funciones [F14].

### 7.3 Solicitud de producción y revisión

- Dashboard → **Apply for production** → completar las tres secciones («About your closed test», «About your app/game», «About your production readiness») [F1].
- Google «suele revisar en siete días, aunque puede tardar más» [F1]. Si la respuesta es que hace falta más prueba, hay que seguir con la cerrada [F1].
- Con el acceso concedido: crear la release de producción (**Production → Create new release**), notas de la versión, revisar, y **Start rollout to production**. Para la primera release no hay despliegue escalonado [F23]. Guardar sin publicar deja los cambios en «Changes ready to send for review» de Publishing overview; Publish los envía [F23].
- Errores bloquean la publicación; las advertencias no [F23].

### 7.4 Subir una versión nueva

1. Subir `versionCode` (y `versionName` si corresponde) según la política de [`android/README.md`](../android/README.md) («Política de versionado»): +1 por cada subida a Play, aunque la anterior no se haya publicado. El tope de subida es 2 100 000 000 [F28].
2. Generar y comprobar el AAB (README §§ 3 y 4).
3. Subirlo a la pista que corresponda (interna → cerrada → producción) con notas de la versión.
4. Comprobar que `targetSdk` cumple la tabla vigente [F26].
5. Anotar la fila en el registro de abajo.

Una release no puede iniciar si hay otras pendientes: hay que completar el despliegue o descartar la release no publicada [F23].

### 7.5 Registro de versiones subidas

| Fecha | `versionCode` | `versionName` | Pista | Notas |
|---|---|---|---|---|
| 2026-12-07 | 1 | 0.1.0 | Interna | Primera subida. La consola la mostró «Disponible para verificadores internos». Una advertencia esperable (código nativo sin símbolos: es `libandroidx.graphics.path.so`, de AndroidX). Pendiente: probarla en un celular real |

---

## 8. Lista de verificación final y cómo volver atrás

### 8.1 Listo para enviar a revisión

- [ ] Cuenta de Play Console verificada (identidad, contacto y dispositivo si es personal) [F7].
- [ ] App creada con `com.menta.android`, gratis, nombre y email de contacto [F9][F11].
- [ ] Play App Signing activo y la huella del AAB coincide con la de la upload key [F10].
- [ ] Política de privacidad publicada, **sin** la cabecera «versión de partida», con los cambios aprobados de la sección 4.5, y enlazada **dentro de la app** (#905: hecho; verificar en el release que se sube) [F17][F21].
- [ ] Decisión tomada y publicada sobre la baja de cuenta (sección 4.4) y URL cargada si corresponde [F20].
- [ ] Ficha: título, descripciones, ícono 512 px, gráfico destacado y ≥ 2 capturas (recomendado ≥ 4) [F12].
- [ ] Data safety completado y coherente con la política [F14].
- [ ] Clasificación de contenido completada [F15].
- [ ] Público objetivo y contenido completado [F16].
- [ ] Declaración de anuncios («No») [F17].
- [ ] Acceso a la app: cuenta `STUDENT` de prueba con clases confirmadas, instrucciones en inglés, sin caducidad [F18].
- [ ] Categoría y datos de contacto cargados [F27][F9].
- [ ] `targetSdk` vigente [F26] y `versionCode` nuevo.
- [ ] El AAB se instaló y recorrió a mano en un dispositivo real con el build de release (README § 4).
- [ ] Prueba cerrada con ≥ 12 testers ≥ 14 días continuos (cuenta personal) [F1].
- [ ] Dashboard sin tareas pendientes («Forma de validación» de #896: la consola muestra la app lista para recibir una versión, sin formularios pendientes).

### 8.2 Cómo volver atrás

| Qué | Se puede | Fuente |
|---|---|---|
| Descartar una release que aún no se publicó (borrador, lista para enviar, en revisión) | Sí, solo la más reciente de la pista | [F23] |
| Detener una release **ya desplegada al 100 %** de una pista | Sí: **Releases → Manage rollout → Halt rollout**; deja de servirse y una versión previa totalmente desplegada la reemplaza para usuarios nuevos y elegibles. No sirve para la primera release de una pista, ni si la previa viola políticas, ni para la pista interna. Los usuarios que ya actualizaron la conservan | [F25] |
| Reemplazar una versión mala | Subir un AAB nuevo con `versionCode` **mayor** (no se baja un `versionCode`) | [F23] y README |
| **Despublicar** la app | Sí: **Test and release → Setup → Advanced settings → App Availability → Unpublish**. Los usuarios actuales siguen usándola y recibiendo actualizaciones; los nuevos no la encuentran. Requiere que no haya errores pendientes ni Managed publishing activo | [F24] |
| Cambiar de gratis a paga | **No**: una app gratis no pasa a paga | [F11] |
| Reutilizar o borrar el `applicationId` | **No**: «no se puede borrar ni reutilizar» | [F9] |
| Bajar un `versionCode` | **No** | [F23] y README |
| Perder la upload key | Reinicio desde la consola (sección 3.4), no es irreversible | [F10] |
| Borrar la app de la consola por completo | No se verificó (sección 9.1) | — |

---

## 9. No verificado y decisiones abiertas

### 9.1 No verificado

Cosas que **no se pudieron confirmar** en una fuente oficial y que no deben tomarse por ciertas:

1. **Plazo real de la verificación de identidad** de una cuenta personal: [F7] dice «unos días» y no da un máximo.
2. **Dirección pública de una cuenta personal que no monetiza**: [F5] la menciona solo «si monetizás» y [F6] no la lista; las dos páginas no coinciden. Confirmar en la consola antes de cargarla.
3. **Si el requisito de baja de cuenta alcanza a una app que solo inicia sesión** con cuentas creadas en la web del mismo desarrollador [F20]; el alcance exacto no está dicho.
4. **Cómo declarar la contraseña** en Data safety: no figura como tipo de dato [F14].
5. **Si los datos de caídas que recoge Google (Android vitals)** deben declararse en Data safety.
6. **Si `INTERNET` queda exento por nombre** del formulario de permisos: [F19] solo habla de permisos de alto riesgo o sensibles (SMS, registro de llamadas).
7. **Si la «prominent disclosure»** (aviso dentro de la app con consentimiento activo) de [F21] aplica a esta app: la política la exige donde hay datos personales o sensibles fuera de la expectativa razonable; no se evaluó con el texto completo.
8. **Categorías disponibles del cuestionario IARC** y sus preguntas exactas: [F15] no las lista.
9. **Si la categoría de la app se puede cambiar después de publicar** [F27], **si el idioma predeterminado se puede cambiar** [F9], y el **procedimiento y plazo del reinicio de la upload key** [F10].
10. **Borrado total de la app de la consola** y **si el `versionCode`/AAB de una release descartada libera el número**.
11. **Plazo y criterio de la revisión de la primera versión** en producción: [F23] no los da; solo se verificó el plazo de la solicitud de acceso (7 días, [F1]).
12. **Si la aplicación de la política de Pagos de Google Play** alcanza a los pagos de clases presenciales que se hacen en la web: la app no vende nada ni enlaza a pagos, pero no se leyó esa política.
13. **El nombre exacto de la página de huellas** (README: «App integrity»; [F10]: «Play app signing page»).
14. **La experiencia real de la consola** (menús, textos) puede diferir de las páginas de ayuda; ningún paso se ejecutó en una consola.
15. Que las capturas de las pantallas con `FLAG_SECURE` salgan en negro: se infiere del código, no se probó en un dispositivo.

### 9.2 Decisiones que debe tomar la persona titular

1. ~~**Tipo de cuenta**~~ **Resuelta (2026-12-07): personal.** Por lo tanto aplica la prueba cerrada de 12 testers durante 14 días [F1]. Se podría cambiar a organización más adelante solo si [F3] lo permite; no se verificó.
2. **Países de distribución** y, si incluyen la UE o el Reino Unido, el estado de comerciante.
3. **Baja de cuenta**: opción A (procedimiento manual + página + URL), B (baja automática) o C (no ofrecerla) [sección 4.4].
4. **Texto definitivo de la política** (sección 4.5), quitar la cabecera de «versión de partida» y cargar los datos de contacto reales en `/contacto`.
5. ~~**Enlace a la política dentro de la app**~~ **Resuelta**: #905 (requisito de [F17][F21]); falta comprobarlo en el release firmado.
6. **Público objetivo**: si hay alumnos menores de 18, qué grupos marcar y qué política de menores aplicar.
7. **Cuenta de prueba para el revisor**: crearla como `STUDENT` con clases confirmadas (depende de la demo #380, sección 2.15 del runbook del VPS) y guardarla en el gestor de contraseñas.
8. **Capturas del QR**: mockup o un cambio de código para poder capturarlo (el `FLAG_SECURE` está a propósito).
9. **Email y datos de contacto públicos** que se publican en la ficha.
10. **Cuándo empezar**: crear la cuenta de Play Console ya, sin esperar el AAB, porque es la ruta crítica.
11. **Qué testers invitar** (≥ 12, idealmente 15 a 20, con cuenta de Google) y quién los coordina.
12. **Categoría de la app** (Health & Fitness, Lifestyle u otra que ofrezca la consola) y el **idioma predeterminado**.

---

## 10. Fuentes

Todas las páginas se leyeron el **2026-12-07**. Las referencias `[Fn]` del texto remiten a esta tabla.

| Ref | Tema | URL |
|---|---|---|
| F1 | Requisitos de prueba para cuentas personales nuevas | [support.google.com/…/answer/14151465][F1] |
| F2 | Requisitos de Play Console (tipos de cuenta, D-U-N-S) | [support.google.com/…/answer/10788890][F2] |
| F3 | Elegir tipo de cuenta | [support.google.com/…/answer/13634885][F3] |
| F4 | Crear la cuenta, tarifa de USD 25 | [support.google.com/…/answer/6112435][F4] |
| F5 | Información requerida para crear la cuenta | [support.google.com/…/answer/13628312][F5] |
| F6 | Requisitos de contacto de las cuentas | [support.google.com/…/answer/10840893][F6] |
| F7 | Verificar la identidad del desarrollador | [support.google.com/…/answer/10841920][F7] |
| F8 | Mantener actualizados los datos de la cuenta | [support.google.com/…/answer/13634888][F8] |
| F9 | Crear y configurar la app (incluye límites de la ficha) | [support.google.com/…/answer/9859152][F9] |
| F10 | Play App Signing | [support.google.com/…/answer/9842756][F10] |
| F11 | Precios (gratis y de pago) | [support.google.com/…/answer/6334373][F11] |
| F12 | Recursos de la ficha (ícono, gráfico, capturas) | [support.google.com/…/answer/9866151][F12] |
| F13 | Política de metadatos | [support.google.com/…/answer/9898842][F13] |
| F14 | Sección Data safety | [support.google.com/…/answer/10787469][F14] |
| F15 | Clasificación de contenido | [support.google.com/…/answer/9859655][F15] |
| F16 | Público objetivo y contenido | [support.google.com/…/answer/9867159][F16] |
| F17 | Preparar la app para revisión (declaraciones) | [support.google.com/…/answer/9859455][F17] |
| F18 | Credenciales de acceso para el revisor | [support.google.com/…/answer/15748846][F18] |
| F19 | Declaración de permisos | [support.google.com/…/answer/9214102][F19] |
| F20 | Eliminación de cuenta | [support.google.com/…/answer/13327111][F20] |
| F21 | Política de datos de usuario | [support.google.com/…/answer/10144311][F21] |
| F22 | Pruebas internas, cerradas y abiertas | [support.google.com/…/answer/9845334][F22] |
| F23 | Preparar y desplegar una release | [support.google.com/…/answer/9859348][F23] |
| F24 | Actualizar o despublicar la app | [support.google.com/…/answer/9859350][F24] |
| F25 | Detener una release desplegada | [support.google.com/…/answer/16285429][F25] |
| F26 | Requisito de target API level | [support.google.com/…/answer/11926878][F26] |
| F27 | Categorías y etiquetas | [support.google.com/…/answer/9859673][F27] |
| F28 | Subir el bundle y versiones (`versionCode`) | [support.google.com/…/answer/113469][F28] |

[F1]: https://support.google.com/googleplay/android-developer/answer/14151465
[F2]: https://support.google.com/googleplay/android-developer/answer/10788890
[F3]: https://support.google.com/googleplay/android-developer/answer/13634885
[F4]: https://support.google.com/googleplay/android-developer/answer/6112435
[F5]: https://support.google.com/googleplay/android-developer/answer/13628312
[F6]: https://support.google.com/googleplay/android-developer/answer/10840893
[F7]: https://support.google.com/googleplay/android-developer/answer/10841920
[F8]: https://support.google.com/googleplay/android-developer/answer/13634888
[F9]: https://support.google.com/googleplay/android-developer/answer/9859152
[F10]: https://support.google.com/googleplay/android-developer/answer/9842756
[F11]: https://support.google.com/googleplay/android-developer/answer/6334373
[F12]: https://support.google.com/googleplay/android-developer/answer/9866151
[F13]: https://support.google.com/googleplay/android-developer/answer/9898842
[F14]: https://support.google.com/googleplay/android-developer/answer/10787469
[F15]: https://support.google.com/googleplay/android-developer/answer/9859655
[F16]: https://support.google.com/googleplay/android-developer/answer/9867159
[F17]: https://support.google.com/googleplay/android-developer/answer/9859455
[F18]: https://support.google.com/googleplay/android-developer/answer/15748846
[F19]: https://support.google.com/googleplay/android-developer/answer/9214102
[F20]: https://support.google.com/googleplay/android-developer/answer/13327111
[F21]: https://support.google.com/googleplay/android-developer/answer/10144311
[F22]: https://support.google.com/googleplay/android-developer/answer/9845334
[F23]: https://support.google.com/googleplay/android-developer/answer/9859348
[F24]: https://support.google.com/googleplay/android-developer/answer/9859350
[F25]: https://support.google.com/googleplay/android-developer/answer/16285429
[F26]: https://support.google.com/googleplay/android-developer/answer/11926878
[F27]: https://support.google.com/googleplay/android-developer/answer/9859673
[F28]: https://support.google.com/googleplay/android-developer/answer/113469
