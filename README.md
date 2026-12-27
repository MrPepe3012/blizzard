# Blizzard

Las mismas opciones, servidores, resource packs y capturas en todos sus Minecraft. Lo que cambie en uno llega a los demás.

Tiene dos partes:

- **La aplicación**, para Windows. En ella agrega las carpetas de Minecraft (`.minecraft`) que quiera sincronizar, de cualquier launcher y versión.
- **El mod**, para Minecraft 26.3 con Fabric. Añade un menú propio y los botones **SAVE** y **LOAD** en las pantallas de opciones. La aplicación lo instala sola.

## Instalar

1. Abra la última ejecución correcta de [Actions](../../actions/workflows/windows.yml) y descargue `Blizzard-installer`.
2. Descomprima el archivo y abra el `.msi`. No pide permisos de administrador y ya incluye Java. Si tenía Blizzard abierto, el instalador lo cierra.
3. Windows puede mostrar «Windows protegió su PC», porque el instalador no está firmado. Pulse **Más información** y **Ejecutar de todas formas**.
4. Abra Blizzard con doble clic en su icono del escritorio. También está en el menú Inicio.

Desde entonces se inicia con Windows y se queda junto al reloj, aunque cierre la ventana. Puede desactivarlo en **Iniciar con Windows**.

## Carpetas

Pulse **Agregar carpeta…** o arrastre las carpetas a la ventana. Blizzard guarda antes una copia de su `options.txt`.

| La carpeta tiene | Qué hace Blizzard |
|---|---|
| Fabric y Minecraft 26.3 | Instala el mod y, si falta, Fabric API. Las opciones se cargan al abrir o cerrar el juego |
| Otra versión u otro loader | No instala el mod, porque el juego no se abriría. Cambia `options.txt` cuando Minecraft está cerrado |
| Varias versiones con mods | Pregunta antes de instalar el mod, porque las demás no se abrirían |

- **SAVE** guarda las opciones de esa carpeta. Las demás carpetas activadas las reciben.
- **El interruptor** deja de sincronizarla sin quitarla de la lista. Al encenderlo otra vez se suma lo que tenga, sin borrar nada.
- **Quitar** retira el mod. Las opciones, los servidores, los resource packs, los mundos y los demás mods se quedan como estén.

Si más adelante cambia la versión de una carpeta, Blizzard retira lo que impediría abrirla y lo vuelve a poner cuando se pueda. Hágalo con Blizzard abierto, junto al reloj. En los launchers que no indican la versión en la carpeta, Blizzard la sabe después de abrir el juego una vez: si el primer intento falla por el mod, espere unos segundos y ábralo otra vez.

Si copia una instancia que ya tiene el mod, agregue también la copia para que Blizzard la mantenga al día.

Si borra el mod de una carpeta, Blizzard no lo vuelve a instalar hasta que apague y encienda su interruptor.

Las versiones anteriores a 1.13 usan otro formato. Entre ellas y las modernas solo se comparten el ratón, el sonido y el vídeo básico, no las teclas.

## Opciones

Aquí están todos los estados que ha guardado. De cada uno puede:

- **Usar en todas:** lo convierte en el que cargan las carpetas activadas.
- **Cargar en…:** lo carga solo en las carpetas que elija.
- **Comparar…:** muestra en qué se diferencia de otro estado o de una carpeta.
- **Editarlo:** cambie controles, ratón, sonido o vídeo y pulse **Guardar como…**. El original no cambia.

Un Minecraft abierto con el mod carga al momento lo que le pida desde la aplicación. Antes de cargar algo, lo que no estuviera guardado queda en **Automáticos**.

## Packs

Los resource packs `.zip` de todas las carpetas activadas están en todas ellas. Añada uno en cualquier Minecraft, o arrástrelo a esta sección.

- Un pack nuevo llega aunque el juego esté abierto. Lo que cambie, renombre o elimine espera a que se cierre.
- Si borra uno en una carpeta, desaparece de las demás. Queda 30 días en **Eliminados**, donde puede recuperarlo.
- Dos packs distintos con el mismo nombre se conservan: el segundo pasa a llamarse `Nombre (2).zip`.
- Cada Minecraft conserva los que tiene activados y su orden. En la lista se ve en qué carpetas está activo cada uno.
- En el mismo disco no ocupan espacio de más. En otro disco se copian.
- Si otro programa escribe dentro de un `.zip` ya compartido, el cambio llega a todas las carpetas y el anterior no queda en **Eliminados**.
- Los packs sin comprimir, que son una carpeta, no se comparten.

## Servidores

La lista de Multijugador es la misma en todas las carpetas activadas. Puede cambiarla aquí o en cualquier Minecraft: nombre, dirección, orden y si acepta su resource pack.

- Con el mod, la lista se actualiza al entrar en Multijugador o al pulsar **Actualizar**. En las demás versiones, al cerrar el juego.
- Lo que elimine queda 30 días en **Eliminados**.
- Sin el mod, si elimina varios servidores seguidos con Blizzard cerrado, o justo antes de cerrar el juego, vuelven a aparecer. Blizzard no puede distinguirlo de una lista perdida. Elimínelos aquí.
- Los servidores de **Conexión directa** no se comparten.
- Con el teclado: flechas para moverse, `Alt` con las flechas para cambiar el orden, `Intro` para editar y `Supr` para eliminar.

## Capturas

Las capturas de todas las carpetas activadas aparecen aquí en cuanto las hace, también las que ya tenía. Pulse una para verla en grande, copiarla o abrir su carpeta.

- Blizzard no toca las capturas originales. Si elimina una aquí, sigue en la carpeta del juego. Si la elimina allí, sigue aquí.
- Las que elimina aquí quedan 30 días en la papelera de Blizzard, en `%APPDATA%\Blizzard\trash`, y no vuelven a aparecer.
- Si el juego y Blizzard están en el mismo disco, no ocupan espacio de más. En otro disco se copian.
- Al quitar una carpeta, las capturas ya recogidas se quedan en Blizzard.

## Desinstalar

Quite antes las carpetas, para que Blizzard retire el mod de cada una. Después desinstálelo desde la configuración de Windows.

Sus opciones guardadas, servidores, resource packs y capturas no se borran. Están en `%APPDATA%\Blizzard`, junto con las copias de seguridad en `backups`.

## Compilar

Hace falta Java 25.

```bash
./gradlew build
```

El instalador solo se puede crear en Windows:

```bash
./gradlew :app:installer
```
