# Privacy Policy — Status Island

**Last updated:** December 29, 2026  
**Application:** Status Island (`com.statusisland.app`)  
**Developer:** MikeDevQH  
**Repository:** https://github.com/MikeDevQH/Status-Island

---

## English

### 1. Overview
Status Island is a floating status bar / Dynamic Island utility for Android. Your privacy is fundamental: **Status Island does not create user accounts, does not display ads, does not include analytics or tracking SDKs, and does not operate any developer-owned backend servers.**

All app preferences, module settings, and cached weather data stay locally on your device.

### 2. Data & Permissions Used

Every permission is used strictly to power the visible features you enable:

- **Display over other apps (`SYSTEM_ALERT_WINDOW`)**  
  Used to render the floating Status Island pill above other applications.

- **Optional Accessibility Service (`StatusAccessibilityOverlayService`)**  
  Used **only** when you manually enable *Top-edge docked mode* to place the pill at the very top edge above status bar icons while keeping touch input working.  
  This service is configured with `canRetrieveWindowContent="false"` and registers no accessibility event types. It **never** reads screen content, keystrokes, passwords, notifications, or any personal information, and never interacts with other apps on your behalf.

- **Notification Access (`NotificationListenerService`)**  
  Used locally on your device to detect active media sessions (title, artist, artwork, playback state), show notifications when you enable the Notifications module, and mirror active Clock timers, stopwatches, or Voice Recorder status. Notification content is **never** uploaded or shared externally. You can also hide notification text from Settings.

- **Approximate Location (`ACCESS_COARSE_LOCATION`) — Optional**  
  Requested **only** if you enable GPS mode in the Weather module. Approximate coordinates are sent directly over HTTPS to [Open-Meteo](https://open-meteo.com/) solely to fetch the current weather forecast. If you prefer not to share location, you can manually search for a city instead or turn off Weather.

- **Internet Access (`INTERNET`)**  
  Used **solely** to contact Open-Meteo HTTPS APIs:
  - `https://api.open-meteo.com/v1/forecast` (current forecast for your selected location)
  - `https://geocoding-api.open-meteo.com/v1/search` (city autocomplete when searching manually)

  See Open-Meteo's privacy documentation at https://open-meteo.com/en/terms for details on how they handle API requests.

- **Phone State & Audio Settings (`READ_PHONE_STATE`, `MODIFY_AUDIO_SETTINGS`) — Optional**  
  Requested only when you enable the Calls module, allowing the island to detect incoming/active call status and toggle microphone mute or speakerphone. Status Island does **not** access your call history, contacts, SMS, or audio.

- **Start on Boot (`RECEIVE_BOOT_COMPLETED`) & Clock Intents (`SET_ALARM`)**  
  Used to restore the floating island after restarting your phone (when enabled) and to open your system Clock app from quick actions.

- **Installed Apps List (`<queries>`)**  
  Used locally so you can choose which apps are allowed to trigger the Media and Notifications modules. This list is never sent off your device.

### 3. Data Storage & Backup
Your preferences are stored locally using Android DataStore Preferences. If Android Auto Backup is enabled on your device, Android may back up your local preferences file (`datastore/status_island_settings.preferences_pb`) using your own device/cloud backup account. Uninstalling Status Island removes all local app data.

### 4. Third-Party Sharing
Status Island does not sell, rent, trade, or share personal data with third parties, advertisers, or data brokers. The only external network requests are weather lookups to Open-Meteo when the Weather module is enabled.

### 5. Children's Privacy
Status Island does not knowingly collect personal information from children.

### 6. Changes to This Policy
Any future changes to this policy will be published at this same URL with an updated date.

### 7. Contact
If you have questions or privacy concerns, please open an issue at:  
https://github.com/MikeDevQH/Status-Island/issues

---

## Español

### 1. Resumen
Status Island es una utilidad de isla flotante (*Dynamic Island*) para Android. Tu privacidad es prioritaria: **Status Island no crea cuentas, no muestra anuncios, no incluye SDKs de analítica ni rastreo y no utiliza servidores propios del desarrollador.**

Todas tus preferencias, ajustes y la caché del clima se almacenan localmente en tu dispositivo.

### 2. Datos y permisos utilizados

Cada permiso se usa únicamente para las funciones visibles que decides activar:

- **Mostrar sobre otras apps (`SYSTEM_ALERT_WINDOW`)**  
  Para dibujar la píldora flotante por encima de otras aplicaciones.

- **Servicio de Accesibilidad opcional (`StatusAccessibilityOverlayService`)**  
  Se usa **únicamente** si activas de forma manual el modo *pegado al borde superior*, para situar la isla por encima de los iconos de la barra de estado y mantener el táctil funcionando.  
  Está configurado con `canRetrieveWindowContent="false"` y no escucha eventos de accesibilidad. **Nunca** lee el contenido de tu pantalla, pulsaciones, contraseñas ni datos personales.

- **Acceso a notificaciones (`NotificationListenerService`)**  
  Se procesa localmente en tu móvil para detectar reproducción multimedia (título, artista, portada y progreso), mostrar avisos si activas el módulo de Notificaciones y reflejar temporizadores, cronómetro o grabadora del sistema. El contenido **nunca** sale del dispositivo. Además puedes ocultar el texto de los avisos desde Ajustes.

- **Ubicación aproximada (`ACCESS_COARSE_LOCATION`) — Opcional**  
  Se solicita **solo** si activas el modo GPS en el módulo de Clima. Las coordenadas aproximadas se envían directamente por HTTPS a [Open-Meteo](https://open-meteo.com/) únicamente para obtener el pronóstico. Puedes usar la búsqueda manual de ciudad o desactivar el Clima si prefieres no compartir ubicación.

- **Acceso a Internet (`INTERNET`)**  
  Usado **exclusivamente** para consultar las APIs HTTPS de Open-Meteo:
  - `https://api.open-meteo.com/v1/forecast` (pronóstico actual)
  - `https://geocoding-api.open-meteo.com/v1/search` (autocompletado de ciudades)

- **Estado de llamada y audio (`READ_PHONE_STATE`, `MODIFY_AUDIO_SETTINGS`) — Opcional**  
  Se usa únicamente cuando activas el módulo de Llamadas para detectar el estado de la llamada y alternar silencio/altavoz. **No** accede a tu historial de llamadas, contactos, SMS ni audio.

- **Inicio automático (`RECEIVE_BOOT_COMPLETED`) y accesos al reloj (`SET_ALARM`)**  
  Para restaurar la isla al encender el teléfono (si lo activaste) y abrir la app de Reloj desde los accesos rápidos.

- **Lista local de apps instaladas (`<queries>`)**  
  Se utiliza únicamente en tu dispositivo para que elijas qué apps pueden activar los módulos de Multimedia y Notificaciones.

### 3. Almacenamiento y copias de seguridad
Tus ajustes se guardan en Android DataStore Preferences dentro del almacenamiento privado de la app. Si tienes activada la copia de seguridad de Android en tu cuenta, el sistema puede respaldar ese archivo local (`datastore/status_island_settings.preferences_pb`). Al desinstalar la app se eliminan todos sus datos locales.

### 4. Terceros y menores
Status Island no vende ni comparte datos personales con terceros ni anunciantes. Las únicas peticiones externas son las consultas de clima a Open-Meteo cuando dicho módulo está activo. No recopila intencionadamente datos de menores.

### 5. Contacto y cambios
Cualquier actualización de esta política se publicará en esta misma URL. Para consultas o dudas de privacidad, puedes abrir un *issue* en:  
https://github.com/MikeDevQH/Status-Island/issues
