# Blizzard

Una sola carpeta de opciones para todas las instancias de Prism Launcher. Lo que guarde en una llega a las demás.

Tiene dos partes:

- **El mod**, para Minecraft 26.3 con Fabric. Añade un menú propio y los botones **SAVE** y **LOAD** en las pantallas de opciones.
- **La aplicación**, para Windows. Muestra sus instancias y carga las opciones guardadas también en las que no tienen el mod, sea cual sea su versión de Minecraft.

## Instalar la aplicación

1. Abra la última ejecución correcta de [Actions](../../actions/workflows/windows.yml) y descargue `Blizzard-installer`.
2. Descomprima el archivo y abra el `.msi`. No pide permisos de administrador y ya incluye Java.
3. Windows puede mostrar «Windows protegió su PC», porque el instalador no está firmado. Pulse **Más información** y **Ejecutar de todas formas**.
4. Abra Blizzard desde el menú Inicio.

## Usarla

1. Active las instancias que quiera sincronizar. Blizzard guarda antes una copia de su `options.txt`.
2. Cierre Prism Launcher y pulse **Conectar**. Así Prism ejecuta Blizzard antes de abrir cada partida.
3. Pulse **SAVE** en una instancia con el mod. Las demás reciben esas opciones la próxima vez que las abra.

Las versiones anteriores a 1.13 usan otro formato. Entre ellas y las modernas solo se comparten el ratón, el sonido y el vídeo básico, no las teclas.

Si una instancia ya tiene su propio comando previo, Blizzard se añade detrás. Si no puede hacerlo sin cambiar lo que hace ese comando, lo deja como está y lo indica en la lista.

## Desinstalar

Pulse **Desconectar** y desinstale Blizzard desde la configuración de Windows. Si olvida lo primero, Prism sigue abriendo sus instancias con normalidad.

Sus opciones guardadas no se borran. Están en `%APPDATA%\Blizzard`, junto con las copias de seguridad en `backups`.

## Instalar el mod

Copie `Blizzard-<versión>.jar` en la carpeta `mods` de la instancia. Necesita Fabric Loader y Fabric API.

## Compilar

Hace falta Java 25.

```bash
./gradlew build
```

El instalador solo se puede crear en Windows:

```bash
./gradlew :app:installer --configure-on-demand
```
