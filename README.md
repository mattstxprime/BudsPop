<div align="center">

<img src="app/src/main/res/drawable/ic_launcher_fg.png" width="84" alt="" />

# 🎧 BudsPop

### Pop-up nativo estilo ColorOS / Apple Intelligence para auriculares Bluetooth en Android 17
*Native ColorOS / Apple Intelligence-style Bluetooth earbuds popup for Android*

<p>
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/AGSL-Shaders-FF4081?style=for-the-badge" alt="AGSL Shaders" />
  <img src="https://img.shields.io/badge/Refresh%20Rate-60%E2%80%93165%20Hz-00C853?style=for-the-badge" alt="60-165 Hz" />
  <img src="https://img.shields.io/badge/i18n-ES%20%7C%20EN%20%7C%20PT-0EA5E9?style=for-the-badge" alt="Multi-language" />
  <img src="https://img.shields.io/badge/Android%2017-API%2037-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 17" />
  <img src="https://img.shields.io/badge/License-MIT-F59E0B?style=for-the-badge" alt="MIT License" />
</p>

<br />

<img src="docs/assets/demo.gif" width="280" alt="BudsPop Demo" />

</div>

---

## ✨ Características Principales

- ⚡ **Persistencia fiable en Android 17:** `ForegroundService` mínimo de tipo `connectedDevice` (`IMPORTANCE_MIN`) + `NotificationListenerService` + `BootReceiver` para disparar siempre tras horas en segundo plano.
- 🌈 **Shaders AGSL (`RuntimeShader`) independientes de FPS:** Iluminación perimetral orgánica que cubre los 4 bordes físicos de la pantalla con despliegue progresivo desde el borde inferior central y onda de distorsión circular (*Screen Ripple*) isotrópica.
- 🚀 **Soporte 60 / 90 / 120 / 165 Hz:** Selector de tasa de refresco aplicado tanto al `WindowManager` del overlay como a la Activity de Ajustes (`preferredRefreshRate` + `preferredDisplayModeId`), con UI en `LazyColumn` y sliders sin recomposiciones por pixel.
- 🎨 **Colores e Iluminación Personalizables:** 5 paletas curadas (*Apple Intelligence*, *Aurora Cian/Violeta*, *Atardecer Cálido*, *Esmeralda*, *Monocromático/Cristal*), modo dinámico **Material You** o 3 colores personalizados.
- 🎬 **Tarjeta ColorOS + Modos de Fondo:** Soporta **video loop** (`.mp4`/`.webm`), imagen estática o shader cinematográfico fluido, con interruptores independientes para **Aura** y **Difuminado progresivo**.
- 🔊 **Enrutamiento inteligente de audio:** Tono de confirmación forzado al **altavoz del teléfono** (`TYPE_BUILTIN_SPEAKER`) y audio opcional del video de fondo **exclusivo para auriculares Bluetooth** (`AudioDeviceCallback`).
- 🔋 **Batería L / R / Estuche sin `--`:** Combina `NotificationListenerService` (Fast Pair) con polling de `BluetoothDevice.getMetadata()`, caché por MAC y filtro estricto de `BluetoothClass` que ignora altavoces y autos.
- 📱 **Diseño adaptativo y Multi-idioma:** Escalable a plegables, teléfonos y tablets, con selector integrado (**Español / English / Português**).

---

## 📸 Galería / Screenshots

<div align="center">
<table>
  <tr>
    <td align="center"><strong>Solo Aura + Ripple</strong></td>
    <td align="center"><strong>Solo Difuminado Progresivo</strong></td>
    <td align="center"><strong>Modo Claro</strong></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/assets/overlay-aura.png" width="220" alt="Overlay Solo Aura" /></td>
    <td align="center"><img src="docs/assets/overlay-blur.png" width="220" alt="Overlay Solo Difuminado" /></td>
    <td align="center"><img src="docs/assets/overlay-light.png" width="220" alt="Overlay Modo Claro" /></td>
  </tr>
</table>

<table>
  <tr>
    <td align="center"><strong>Ajustes Principal</strong></td>
    <td align="center"><strong>Personalización y 60–165 Hz</strong></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/assets/settings-main.png" width="240" alt="Ajustes Principal" /></td>
    <td align="center"><img src="docs/assets/settings-custom.png" width="240" alt="Personalización y Tasa de Refresco" /></td>
  </tr>
</table>
</div>

---

## 🎨 Personalización y Tasa de Refresco

- **Tasa de refresco / Fluidez:** Elige entre *Automático (Sistema)*, *60 Hz*, *90 Hz*, *120 Hz* o *165 Hz* según las capacidades del panel. Los shaders usan tiempo real en nanosegundos (`withFrameNanos`) para mantener idéntica duración en cualquier frecuencia.
- **Colores de iluminación:** 5 paletas predefinidas, **Material You** del sistema o 3 colores personalizados.
- **Efectos de fondo:** Interruptores independientes para **Efecto Aura** y **Difuminado progresivo** con intensidad configurable.
- **Tiempos y cierre:** **Velocidad de despliegue** (`300–1500 ms`), **Retraso para mostrar datos** (`0.0–5.0 s`) y cierre *Automático* o *Al interactuar*.
- **Idioma y Tema:** *Sistema / Español / English / Português* y *Sistema / Claro / Oscuro*.

---

## 🚀 Instalación por ADB

```bash
# 1. Compilar el APK Debug
./gradlew assembleDebug

# 2. Instalar en el dispositivo
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 3. Conceder permisos necesarios
adb shell appops set com.matias.budspop SYSTEM_ALERT_WINDOW allow
adb shell pm grant com.matias.budspop android.permission.BLUETOOTH_CONNECT
adb shell pm grant com.matias.budspop android.permission.BLUETOOTH_SCAN
adb shell pm grant com.matias.budspop android.permission.POST_NOTIFICATIONS

# 4. Excluir de optimización de batería (Doze)
adb shell dumpsys deviceidle whitelist +com.matias.budspop

# 5. Probar el pop-up desde ADB
adb shell am broadcast -a com.matias.budspop.ACTION_TEST_POPUP \
  -n com.matias.budspop/.receiver.BluetoothConnectionReceiver \
  --es device_name "Redmi Buds 6 Play" --es glow_style APPLE_INTELLIGENCE --ei left 96 --ei right 94 --ei case 82
```

---

## 🌍 English Summary

**BudsPop** replaces Android's basic Bluetooth battery notification with an edge-to-edge **ColorOS / Apple Intelligence-style** popup:

- **60–165 Hz Adaptive Rendering:** Smooth `LazyColumn` settings UI and frame-rate-independent AGSL `RuntimeShader` animations (`withFrameNanos`), with a built-in refresh rate selector (`Auto`, `60`, `90`, `120`, `165 Hz`).
- **Reliable Background Trigger:** Minimal `connectedDevice` `ForegroundService` (`IMPORTANCE_MIN`) paired with `NotificationListenerService` and `BootReceiver`.
- **Smart Audio & Battery:** Reads L / R / Case percentages via Fast Pair + `BluetoothDevice.getMetadata()` with MAC backup cache, routes the connect chime to the phone speaker, and keeps background video audio strictly on Bluetooth earbuds.
- **Adaptive & Localized:** Scales cleanly across tall foldables, standard phones, and tablets, with built-in **English**, **Spanish**, and **Portuguese** support.

---

## 📄 Licencia / License

Distribuido bajo la licencia **MIT**. Consulta el archivo [LICENSE](LICENSE) para más información.
