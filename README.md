# BudsPop

Pop-up nativo estilo **ColorOS / Apple Intelligence** para auriculares Bluetooth en **Android 17** (Kotlin + Jetpack Compose + AGSL Shaders).

## Características Principales
- **Integración invisible sin rastros:** Sin `ForegroundService` ni notificaciones persistentes. Se activa de forma reactiva mediante `BroadcastReceiver` y `NotificationListenerService`, oculta de Recientes (`excludeFromRecents="true"`).
- **Iluminación Edge-to-Edge AGSL + Ripple:** Shader `RuntimeShader` a 120 FPS que cubre los 4 bordes físicos de la pantalla (incluyendo barra de estado, punch-hole y barra de gestos), con despliegue progresivo desde el borde inferior central y onda expansiva tipo gota de agua.
- **Tarjeta ColorOS con Video de Fondo:** Soporta video en bucle (`.mp4` / `.webm`), imagen personalizada o shader cinematográfico fluido por defecto, con máscara de legibilidad vertical y soporte completo de Modo Claro / Oscuro.
- **Lectura inteligente de batería (L / R / Estuche):** Extrae porcentajes de notificaciones Fast Pair (`com.google.android.gms`) y metadatos nativos de `BluetoothDevice.getMetadata()`, con caché estable por dispositivo.
- **Filtro estricto de altavoces:** Verifica `BluetoothClass` para ignorar parlantes y audio de auto, además de permitir toggles individuales por dispositivo en Ajustes.

## Compilación e Instalación por ADB

```bash
# 1. Compilar APK Debug
./gradlew assembleDebug

# 2. Instalar en el dispositivo
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 3. Conceder permisos y exclusión de batería
adb shell appops set com.matias.budspop SYSTEM_ALERT_WINDOW allow
adb shell pm grant com.matias.budspop android.permission.BLUETOOTH_CONNECT
adb shell pm grant com.matias.budspop android.permission.BLUETOOTH_SCAN
adb shell dumpsys deviceidle whitelist +com.matias.budspop

# 4. Probar el pop-up desde ADB
adb shell am broadcast -a com.matias.budspop.ACTION_TEST_POPUP \
  -n com.matias.budspop/.receiver.BluetoothConnectionReceiver \
  --es device_name "Redmi Buds 6 Play" --ei bt_class 1028 --ei left 96 --ei right 94 --ei case 82
```
