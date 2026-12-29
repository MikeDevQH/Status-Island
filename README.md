<div align="center">

# Status Island

**Una isla flotante interactiva, minimalista y modular para Android nativo.**

Controla música, carga de batería, linterna, volumen, temporizadores, cronómetro, grabadora de voz, llamadas y notificaciones directamente desde la parte superior de la pantalla.

[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![License: MIT](https://img.shields.io/badge/License-MIT-000000.svg)](LICENSE)
[![Release](https://img.shields.io/github/v/release/MikeDevQH/Status-Island?label=APK&color=111111)](https://github.com/MikeDevQH/Status-Island/releases/latest)

[Descargar APK](https://github.com/MikeDevQH/Status-Island/releases/latest) · [Características](#-características) · [Instalación](#-instalación) · [Arquitectura](#-arquitectura) · [Compilar](#-compilación)

</div>

---

## ✨ Descripción

**Status Island** es una aplicación Android nativa escrita en **Kotlin** y **Jetpack Compose** que añade una cápsula flotante en el centro superior de la pantalla, adaptándose a la barra de estado y al recorte de cámara de cada dispositivo.

Está diseñada bajo una estética **monocromática por defecto (negro y blanco)**, limpia y configurable hasta el último detalle, sin `AccessibilityService` y sin permisos invasivos innecesarios.

---

## 🚀 Características

### Módulos integrados
| Módulo | Qué ofrece |
| :--- | :--- |
| **Música y Multimedia** | Detección de sesiones activas vía `MediaSession`, portada, título opcional en píldora, ecualizador animado, línea de tiempo interactiva con forma de onda y controles (anterior, reproducir/pausar, siguiente). Filtro por aplicación. |
| **Batería y Carga** | Porcentaje en tiempo real, borde de progreso en la píldora, onda líquida animada al expandir, potencia estimada (`W`), voltaje (`V`), temperatura (`°C`) y tiempo restante estimado. Modo persistente opcional mientras está conectado. |
| **Linterna** | Encendido/apagado rápido con `CameraManager` y barra recta de intensidad en dispositivos compatibles. Usa la intensidad por defecto del sistema al encender. |
| **Volumen** | Panel compacto interactivo para controlar el volumen multimedia y silenciar al instante. |
| **Temporizador** | Refleja el temporizador activo del **Reloj nativo** del teléfono con sus botones reales (pausar/reanudar/cerrar) y lectura de tiempo desde extras, `RemoteViews` y Samsung Now Bar. |
| **Cronómetro** | Espeja el cronómetro activo del **Reloj nativo** con sus acciones reales (pausar/reanudar, parcial/vuelta, reiniciar). |
| **Grabadora de voz** | Refleja la **Grabadora nativa** del móvil con tiempo transcurrido, ondas de voz animadas y botones de pausar/reanudar y guardar. |
| **Llamadas** | Muestra el estado de llamadas permitido por las APIs públicas de Android cuando el módulo está habilitado. |
| **Notificaciones** *(opcional)* | Desactivadas por defecto para evitar ruido. Cuando se activan permiten filtrar por app, ocultar contenido privado, abrir o descartar. |

### Gestos y experiencia de usuario
- **Tap** en la píldora contraída para expandir, o en la expandida para contraer.
- **Deslizar hacia abajo** en la píldora contraída para abrir la **vista apilada (`STACKED`)** con todas las actividades activas una debajo de la otra.
- **Deslizar izquierda/derecha** para alternar entre eventos simultáneos con indicador de puntos.
- **Deslizar hacia arriba** o **tocar fuera** para contraer sin saltos laterales ni rebotes extra.
- **Botón `X`** en el panel expandido para ocultar la isla temporalmente hasta que ocurra un nuevo evento.
- **Ocultación automática en modo horizontal** para no estorbar en videos o juegos.

### Personalización completa
- **Acabados de la píldora:** `Liquid Glass`, `Obsidiana Mate`, `Halo Aura` y `Cápsula Esmerilada`.
- **Dos modos de color:**
  - **Manual:** blanco y negro por defecto (`Monocromo`), temas curados (`Obsidiana`, `Cobalto`, `Esmeralda`, `Ámbar`, `Titanio`, `Luz`) y selector HSV completo con cálculo automático de contraste WCAG.
  - **Color de cada app:** adapta música al cover de cada canción en tiempo real, grabadora en rojo, carga en verde, cronómetro en morado, temporizador en violeta, linterna en ámbar y volumen en azul.
- **Físicas de animación:** `Morfismo Líquido`, `Elástico Suave` y `Directo Preciso`, más control de velocidad.
- **Previsualización real en vivo:** mover cualquier ajuste en `Colores`, `Geometría` (`px`) o `Velocidad y gestos` actualiza la isla real al instante en borrador, pero **solo se guarda al pulsar Aceptar** (si sales o pulsas Atrás pregunta si deseas **Guardar / Descartar / Cancelar**).
- **Persistencia local** mediante DataStore Preferences y reactivación automática al reiniciar (`BOOT_COMPLETED`).

---

## 📥 Instalación

1. Descarga el último archivo `.apk` desde la sección [**Releases**](https://github.com/MikeDevQH/Status-Island/releases/latest).
2. Ábrelo en tu teléfono Android (8.0 / API 26 o superior) y permite instalar desde esta fuente si Android lo solicita.
3. Abre **Status Island** y concede los permisos necesarios desde la pestaña **Inicio**:
   - **Superposición en pantalla** *(obligatorio)*: para dibujar la isla sobre otras apps.
   - **Acceso a notificaciones** *(recomendado)*: para leer música, temporizador, cronómetro, grabadora y notificaciones opcionales.
   - **Estado de llamadas** *(opcional)*: solo si activas el módulo de Llamadas.

También puedes instalarlo por ADB:

```bash
adb install -r Status-Island-v1.2.0.apk
```

---

## 🔒 Permisos

Status Island sigue el principio de mínimo privilegio — **no usa `AccessibilityService`**, ni pide `CAMERA`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS` ni `QUERY_ALL_PACKAGES`:

| Permiso | Motivo |
| :--- | :--- |
| `SYSTEM_ALERT_WINDOW` | Dibujar la isla flotante (`TYPE_APPLICATION_OVERLAY`). |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Leer sesiones multimedia y notificaciones activas (Reloj, Grabadora y alertas opcionales). |
| `RECEIVE_BOOT_COMPLETED` | Restaurar la isla automáticamente al reiniciar el dispositivo si está habilitada. |
| `READ_PHONE_STATE` | Opcional; solo se solicita al activar el módulo de Llamadas. |

---

## 🏗️ Arquitectura

El proyecto está organizado por responsabilidades y módulos desacoplados con interfaces comunes (`IslandFeatureModule` e `IslandFeatureRenderer`):

```text
app/src/main/java/com/statusisland/app/
├── app/                 # Application (AppGraph), MainActivity y BootReceiver
├── core/
│   ├── model/           # IslandSettings, enums de estilos y módulos
│   ├── permissions/     # Estado e intents de permisos del sistema
│   ├── prefs/           # SettingsRepository (DataStore Preferences)
│   └── ui/theme/        # StatusTheme (Material 3) y utilidades de contraste WCAG
├── events/              # IslandEventManager (prioridades, colas, auto-colapso)
├── island/              # Contratos IslandEvent, FeatureRegistry y presentaciones
├── overlay/             # IslandOverlayService (WindowManager) y StatusIslandContainer
├── features/
│   ├── battery/         # Batería y onda líquida de carga
│   ├── calls/           # Estado de llamadas
│   ├── flashlight/      # Linterna e intensidad recta
│   ├── live/            # Clasificador y UI espejo de Reloj/Grabadora nativos
│   ├── media/           # MediaSession, seek optimista y extracción de color del cover
│   ├── notifications/   # NotificationListenerService y puente de eventos
│   ├── recorder/        # Módulo espejo de grabadora nativa
│   ├── stopwatch/       # Módulo espejo de cronómetro nativo
│   ├── timer/           # Módulo espejo de temporizador nativo
│   └── volume/          # HUD multimedia de volumen
└── settings/            # Pantalla de ajustes, vista previa, filtros por app y ViewModel
```

### Stack técnico
- **Lenguaje:** Kotlin `2.2.21`
- **UI:** Jetpack Compose (BOM `2026.01.01`) + Material 3
- **Estado y asincronía:** Coroutines `1.10.2` + `StateFlow`
- **Persistencia:** DataStore Preferences `1.2.0`
- **Build:** Gradle Kotlin DSL `9.3.1` · AGP `9.1.0` · `compileSdk = 36` · `targetSdk = 35` · `minSdk = 26`

---

## 🛠️ Compilación

### Requisitos
- JDK 17+
- Android SDK con `platforms;android-36` y `build-tools` compatibles

### Comandos
```bash
# Ejecutar pruebas unitarias y compilar APK debug
./gradlew testDebugUnitTest assembleDebug --console=plain

# Compilar e instalar directamente en un dispositivo conectado
./gradlew testDebugUnitTest assembleDebug --console=plain && adb install -r app/build/outputs/apk/debug/app-debug.apk

# Compilar APK release (requiere configurar firma propia para instalar)
./gradlew assembleRelease --console=plain
```

El APK debug se genera en:

```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## 📌 Notas de compatibilidad

- **Samsung One UI (Now Bar / Android 14–17):** la app de Reloj almacena su cronómetro dentro de `extras["android.ongoingActivityNoti.chronometerRemoteView"]` en lugar de los campos estándar de Android. Status Island ya intenta leer esos `RemoteViews` y sus extras, pero si alguna versión del Reloj restringe su inflación por seguridad, el temporizador puede mostrarse sin dígitos en lugar de inventar un tiempo incorrecto.
- **APK inicial de Releases:** el APK publicado en `v1.0.0` está firmado con la clave debug para facilitar la instalación directa y las pruebas. Las futuras releases firmadas con keystore de producción se publicarán en la misma sección.

---

## 📄 Licencia

Distribuido bajo la licencia **MIT**. Consulta el archivo [LICENSE](LICENSE) para más detalles.
