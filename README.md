# FactorySync

**Implementación de productor-consumidor en una aplicación móvil Android desarrollada en Java.**

FactorySync visualiza el problema clásico del productor-consumidor para el curso de Computación Paralela y Distribuida. Dos hilos Java transfieren cajas a través de un almacén FIFO acotado. Los semáforos `mutex`, `empty` y `full` protegen la cola y coordinan la disponibilidad de espacios y productos.

- **Fábrica** muestra el estado de las máquinas, los movimientos de las cajas y los controles de simulación.
- **Análisis** muestra los permisos, el estado de los hilos, el gráfico de ocupación y el historial.
- **Escenarios** configura el almacén entre 1 y 12 posiciones y permite comparar tres ritmos de trabajo.

## Compilación y pruebas

Abre la carpeta que contiene `settings.gradle` en Android Studio. Se requiere JDK 17 y Android SDK 35. Android Studio puede crear `local.properties` con la ubicación del SDK. La aplicación se ejecuta desde Android 7.0 (API 24).

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Con un dispositivo Android autorizado mediante USB también se puede ejecutar `:app:connectedDebugAndroidTest`. El caso de captura utiliza PixelCopy de ventana y requiere API 26.

Space Grotesk, Inter y JetBrains Mono se incluyen localmente bajo la SIL Open Font License 1.1. Los avisos se encuentran en `app/src/main/assets/licenses`.
