<!-- translated-from: README.md @ 6410fba4c8de -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

Asistente de automatización con IA para Android basado en [Mika](https://github.com/wangzan101/Mika), con controles de juego calibrados, decisiones Jev y grabación de gestos con reproducción por lenguaje natural.

[English](../../README.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-Hant.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Türkçe](README.tr.md)

## Descripción

Conserva chat, control del teléfono, navegador, memoria, archivos y entorno Linux, y añade proyectos de juegos con grabaciones. Permite mantener el movimiento mientras se salta o ataca. El icono usa la marca principal proporcionada y la bienvenida utiliza la ilustración completa.

Se ocultan las entradas de Acerca de Mika, llamadas IA, WeChat, funciones proactivas, asistente personal al iniciar y licencias. Se conserva el código y la configuración guardada. Las actualizaciones de la aplicación original están desactivadas; no hay otra URL de actualización.

## Primeros pasos

Instala el APK del mantenedor o compílalo. Configura un modelo principal con herramientas y el [control del teléfono](../setup-guide.en.md). Tras actualizar, reinicia el helper o el servicio correspondiente de Shizuku. Crea un proyecto de juego y selecciona aplicación y orientación. La grabación manual no necesita Jev.

El APK requiere como mínimo API 29, Android 10. El control tiene requisitos adicionales: la guía heredada recomienda Android 12+ y Android 14+ para foco independiente en segundo plano. El entorno Linux solo admite arm64.

## Juegos y Jev

Calibra centro y radio del joystick y los botones. Configura tu conexión Jev en el modo de decisión del modelo. `skill` ejecuta acciones cortas; `move` mantiene una dirección; `adaptive` observa entre acciones; `realtime` actualiza intenciones durante el movimiento; `probe` observa sin entrada. Prueba primero la observación y limita las decisiones y el tiempo.

System One usa Bearer y `state`. Las decisiones visuales necesitan imágenes estructuradas y preguntas múltiples; no se incluyen claves ni pasarelas. El modelo usa `phone_game_profiles` y `phone_game_run`; Jev decide dentro del motor, no es una herramienta independiente llamada `jev`. No se garantiza respuesta por fotograma. [Control continuo](../dev/lxgameqa-realtime-control.md).

## Grabar y reproducir por nombre

Permite reproducción en pantalla virtual y asigna un nombre único y un estado inicial. Graba los toques manuales en la pantalla principal con controles flotantes y guarda. Puedes editar, borrar e importar/exportar JSON; los registros y permisos anteriores siguen siendo válidos.

Prepara el mismo estado y disposición en la pantalla del asistente y pide una reproducción por nombre. La IA obtiene ID reales, comprueba `virtualScreenReplay` y llama a `phone_game_replay`. El chat reutiliza la pantalla virtual de su tarea y abre el juego de forma segura si es necesario. Puedes preparar el inicio con `phone_launch_app` en esa misma tarea. Ajustes crea una pantalla dedicada con dimensiones y densidad grabadas. La vista previa permite preparar el inicio con un dedo y confirmar cada repetición. Salir de la página mantiene el servicio; al terminar se inspecciona y cierra la pantalla. Preparación y revisión esperan hasta cinco minutos. Se añaden comprobaciones de disposición, eventos reales e informes locales; el resultado indicado por el usuario se separa del envío de acciones. No necesita imágenes ni Jev; detén desde la notificación o ajustes. Si preparas en la principal, pulsa Home para dejar el juego en segundo plano. No se fuerza el traslado de juegos usados por ti u otras tareas. `phone_game_stop` comparte la parada; tras parar manualmente, habilita el control en ajustes.

Máximo tres contactos, 120 segundos y 6000 eventos por registro; diez repeticiones y 120 segundos totales. El helper necesita acceso a una única pantalla táctil directa Type-B. `replay_complete` confirma entrada, con `gameplayVerified=false`. [Guía](../LXGAMEQA_RECORDING.md).

## Compilar

Usa JDK 17, Android SDK Platform 36, Gradle Wrapper 8.11.1 y configura la ruta del SDK.

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

En Linux/macOS: `./gradlew :app:assemblePerf`. perf no es depurable y usa el certificado debug/test local, distinto de la firma oficial. Otro equipo puede generar otra firma que impida actualizar conservando datos. Salida: app/build/outputs/apk/perf/. [Instrucciones](../LXGAMEQA_BUILD.md).

## Verificación y límites

Los APK 0.1.52 proceden de `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`. Pasaron 165 pruebas JVM core y 42 Android seleccionadas, recursos, firma, alineación e integridad; no todas las pruebas del repositorio. No se probaron dispositivos, emuladores ni juegos reales; los verifica el usuario.

Jev realtime/probe y adaptive reintentan el primer fotograma hasta cinco segundos y ofrecen diagnósticos. Los dispositivos pueden seguir devolviendo `frame_unavailable`. Jev depende de esa observación, pero la reproducción grabada en pantalla virtual no necesita capturar imágenes. Deben coincidir juego, usuario Android y dimensiones lógicas exactas. La rotación natural puede diferir de la grabación física; cambiar rotación o destino durante la reproducción la detiene. Aleatoriedad y estado inicial afectan al resultado. Las imágenes van a tu Jev; los registros no contienen claves, vídeos ni imágenes. Expórtalos antes de desinstalar.

## Documentación

[Grabación](../LXGAMEQA_RECORDING.md) · [Control continuo](../dev/lxgameqa-realtime-control.md) · [Acciones cortas](../dev/lxgameqa-game-automation.md) · [Compilación](../LXGAMEQA_BUILD.md) · [Entrega](../LXGAMEQA_RELEASE_0.1.52.md) · [Cambios](../../LXGAMEQA_CHANGES.md) · [Arquitectura](../dev/architecture.md)

Los modelos y conocimientos se listan en los README inglés y chino simplificado. Las instrucciones de entradas heredadas de Mika pueden no aplicarse aquí.

## Contribuir

Informa en [este repositorio](https://github.com/Dikyee/LxGame-Qa-AiTest/issues) con versión, dispositivo, Android, petición y resultado, sin credenciales ni datos personales. Conserva contratos técnicos o diseña una migración y actualiza pruebas y documentos. Usa `./gradlew updateReadme` para listas generadas y actualiza traducciones y huellas juntas.

## Licencia y agradecimientos

Personalización del Mika de wangzan101 desde `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d` (0.1.49/50), no edición oficial. La ilustración fue proporcionada para esta personalización. Se conservan [Apache-2.0](../../LICENSE), [NOTICE](../../NOTICE) y [avisos de terceros](../../licenses/THIRD_PARTY_NOTICES.md). Se mantienen `com.wangzan101.mika`, paquetes, clases, herramientas, rutas y claves de protocolo por compatibilidad. Versión actual: 0.1.54/55.
