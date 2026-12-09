<!-- translated-from: README.md @ 2edbe665d104 -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

Asistente Android para pruebas de juegos basado en Mika: tareas en lenguaje natural, grabación de acciones y reproducción en una pantalla virtual.

[Mika](https://github.com/wangzan101/Mika) · [APK 0.1.58](https://github.com/Dikyee/LxGame-Qa-AiTest/releases/tag/v0.1.58) · [English](../../README.md) · [简体中文](README.zh-CN.md)

## Funciones

Memoria persistente, grabaciones por proyecto, pruebas parametrizadas, reutilización local de reglas visuales enseñadas y movimiento continuo con botones simultáneos. Jev y la observación Poco son opcionales. Conserva chat, control del teléfono, navegador, archivos y sandbox. Usa la marca y las imágenes LxGameQA; algunas opciones están ocultas. Las actualizaciones de Mika están desactivadas: instala manualmente desde este repositorio.

## Primeros pasos

Descarga el APK universal del lanzamiento, configura tu modelo principal con tu dirección y clave y completa la configuración del teléfono. Tras actualizar, reinicia el helper y el servicio Shizuku si lo usas. Crea un proyecto en Automatización de juegos, selecciona juego y orientación y prueba una grabación corta. Instalación mínima Android 10; el control tiene requisitos adicionales. La guía recomienda Android 12+ y Android 14+ para el foco independiente en segundo plano. El sandbox Linux solo admite arm64.

[Phone setup](../setup-guide.en.md)

## Uso

Prepara el inicio en la pantalla principal, graba y guarda las acciones y permite la reproducción virtual. Prepara el mismo estado y disposición en la pantalla del asistente y pide la grabación por nombre. También puedes iniciarla desde el proyecto y detenerla desde ajustes o la notificación. Guarda condiciones iniciales y un resultado esperado independiente; ejecuta el caso directamente o por chat. Los pasos deterministas no llaman al modelo durante la ejecución; los visuales/adaptativos requieren permiso de IA. Entregar entradas no demuestra que la prueba pasó.

El control local requiere calibrar y enseñar/confirmar reglas visuales, y no es un modelo universal de aprendizaje. Configura Jev en el modo de decisión; prueba la observación antes del control limitado. System One usa Bearer y `state`. Poco necesita un juego de pruebas compatible y vinculación de identidad. No incluye claves. Las observaciones seleccionadas se envían a tu servicio; las evidencias pueden contener capturas y texto de nodos.

## Cambios en 0.1.58

Acelera el reconocimiento de escenas conocidas, rechaza cuadros antiguos/duplicados y decisiones de nube caducadas, protege imágenes y aísla errores al detener. Añade acceso desde el chat, simplifica el código del helper y agrega pruebas reproducibles. Conserva reproducción virtual, casos, Poco, presets y control local. Los resultados parciales de escritorio no prueban una mejora global de 100× ni P95 inferior a 200ms en juegos reales.

[0.1.58](../LXGAMEQA_RELEASE_0.1.58.md)

## Compilar

Usa JDK 17, Android SDK Platform 36 y el Gradle Wrapper incluido. Salida: app/build/outputs/apk/perf/. perf no es depurable y usa el certificado Android debug/test de la máquina. Un certificado distinto puede impedir actualizar sobre la instalación.

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS: `./gradlew` · [Build](../LXGAMEQA_BUILD.md)

## Verificación y límites

0.1.58 pasó compilación, recursos, firma, alineación e integridad; 259 comprobaciones JVM core + 94 del host Android relacionadas pasaron. Las suites completas conservan 53 fallos core y 84 del host Android, que pueden afectar sus funciones. No se probaron dispositivos, emuladores ni juegos; lo hace el usuario. Captura, aleatoriedad y cambios iniciales pueden afectar resultados. Se mantienen las comprobaciones de parada y disposición; exporta grabaciones antes de desinstalar. APK universal 0.1.58 / code 59, com.wangzan101.mika, firma local de prueba, arm64-v8a / armeabi-v7a / x86 / x86_64.

[Assurance](../LXGAMEQA_ASSURANCE.md)

## Documentación

Consulta las guías siguientes. Las listas generadas de conocimientos y proveedores están en el README inglés o chino simplificado.

- [Recording / replay](../LXGAMEQA_RECORDING.md)
- [Saved flows](../LXGAMEQA_SAVED_FLOWS.md)
- [Tests / Poco](../LXGAMEQA_GAME_TESTING.md)
- [Local control](../LXGAMEQA_LOCAL_REALTIME.md)
- [Jev](../dev/lxgameqa-realtime-control.md)
- [History](../../LXGAMEQA_CHANGES.md) / [Architecture](../dev/architecture.md)

## Licencia y comentarios

Mika es de wangzan101. Se conservan Apache-2.0, NOTICE y atribuciones; nombres de paquetes, clases, herramientas, claves de protocolo y rutas Mika se mantienen por compatibilidad. Imágenes suministradas por el usuario. Informa versión, dispositivo/OS, pasos y resultado; elimina claves y datos personales. Actualiza pruebas, documentos, listas generadas y traducciones al cambiar el comportamiento.

[LICENSE](../../LICENSE) · [NOTICE](../../NOTICE) · [Third-party notices](../../licenses/THIRD_PARTY_NOTICES.md) · [Issues](https://github.com/Dikyee/LxGame-Qa-AiTest/issues)

`./gradlew updateReadme`
