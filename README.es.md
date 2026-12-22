# Prince of Persia: Las Arenas Olvidadas, port nativo de Android para móviles modestos (Mali)

<img src="recomp/source/android/app/res/mipmap-xxxhdpi/ic_launcher.png" width="128" alt="Icono de la app">

[English](README.md) · **Español** · [página web](https://icleyvin.github.io/ForgottenSands/es/) · [descarga](https://github.com/iCleyvin/ForgottenSands/releases/latest)

Un port nativo de Android para móviles modestos con GPU Mali y Vulkan 1.1. Sin emulador. Es un fork del port de
[retrogameworld](https://github.com/retrogameworld/ForgottenSands), que fue el primero; si tu teléfono no tiene una GPU Mali,
prueba antes ese. No es oficial: Prince of Persia es una marca de Ubisoft Entertainment, que no tiene relación con este proyecto.

**Necesitas tu propio disco de Xbox 360.** En este repositorio no hay nada del juego: ni datos, ni ejecutable, ni código traducido.
La app lleva el programa del juego traducido para móviles; sin los archivos de tu disco no hace nada.

Teléfono de pruebas: Tecno Pova 5 (Helio G99, Mali-G57 MC2, 8 GB, Android 14), con la imagen enviada a un GamePad de
Wii U a 854x480.

## Hecho para móviles modestos

Lo afinamos en un móvil de gama baja, no en uno caro: un Helio G99 con una Mali-G57 de dos núcleos. La escena más pesada
que conocemos pasó de unos 15 a 27 fps **con todos los efectos puestos**. Lo logramos quitando trabajo inútil, y
más abajo están los cambios de velocidad con los fps que dio cada uno en ese móvil.

### Móviles probados

| Móvil | Procesador y GPU | Android | Resolución | Cómo va | Probado por |
|---|---|---|---|---|---|
| Tecno Pova 5 | Helio G99, Mali-G57 MC2 | 14 | 854x480 | de 21 a 35 fps según la zona | nosotros |
| POCO X6 Pro | Dimensity 8300 Ultra, Mali-G615 | 16 | 2001x900 | unos 50 fps en los primeros minutos | nosotros |
| Infinix GT 20 Pro | Dimensity 8200 Ultimate, Mali-G610 MC6 | 16 | 900p | 30 fps, se juega bien; algo más lento en zonas pesadas | un jugador ([#17](https://github.com/iCleyvin/ForgottenSands/issues/17)) |

**¿Tienes un móvil con Mali? Pruébalo y [cuéntanos cómo te va](https://github.com/iCleyvin/ForgottenSands/issues/new/choose), bien o mal.** Cada informe
entra en esta tabla y nos ayuda a arreglar el siguiente móvil.

## Instalar

Necesitas un teléfono Android y tu propio disco de Xbox 360 del juego: su imagen (`.iso`), un `.zip` con esa imagen o una
carpeta con los archivos del disco (`default.xex` y los demás). No hace falta saber de informática.

1. **Instala la app.** En el teléfono, descarga `ForgottenSands-Mali.apk` de la [última versión](https://github.com/iCleyvin/ForgottenSands/releases/latest)
   y ábrelo. Android avisa de que no viene de Play Store: toca **Ajustes**, activa **Permitir de esta fuente** y vuelve atrás.
2. **Pasa tu juego al teléfono**, a la carpeta `Download` (en algunos se llama *Descargas*). Con el cable USB: desbloquea
   el teléfono, toca el aviso de USB y elige **Transferir archivos**. El teléfono aparece en *Este equipo* en Windows, o en el
   administrador de archivos en Linux. Un ZIP se lee tal cual, sin descomprimirlo; un 7z o un RAR hay que descomprimirlo antes
   (la app te lo dice si eliges uno).
3. **Abre Forgotten Sands Mali**, elige el idioma, toca **Elegir un archivo** y elige tu `.iso` o tu `.zip` (o **Elegir una
   carpeta** para los archivos del disco). La app comprueba que es el disco correcto y copia solo lo que hace falta para jugar en
   ese idioma. Tarda unos minutos, una sola vez. Si algo está mal, la app te dice qué y en qué archivo, nunca un simple «falló».
4. **Toca Jugar.** Ya puedes borrar tu copia de `Download`.

| Necesita | |
|---|---|
| Android | 11 o más nuevo |
| Procesador | De 64 bits, de 2018 en adelante aproximadamente (ARMv8.2) |
| Gráficos | Vulkan 1.1. Hecho para Mali; otras GPU no están probadas |
| Memoria | Probado con 8 GB. Con menos puede no alcanzar |
| Espacio libre | 13 GB mientras se instala, contando tu copia; 5 GB después |

**Si va lento**, entra en **Ajustes**, **Resolución** y elige la que termina en «para móviles modestos».
Los teléfonos modestos ya empiezan con ella.

**Idiomas**: español, inglés, francés, alemán, italiano y neerlandés. Para tener otro más, entra en **Ajustes**,
**Añadir otro idioma**, y elige otra vez tu copia. Una partida ya empezada conserva sus voces; se cambian en el menú principal
del juego, en **Opciones**, **Idioma de voz**.

### Jugar en el teléfono

- **En la pantalla**: los botones táctiles salen solos y se esconden mientras usas un mando. El gesto de atrás de Android pausa el juego.
- **Con un mando Bluetooth o USB**: conéctalo cuando quieras, también a mitad de partida. Los dibujos de los botones cambian con él.
  Comprobado con los modelos de Xbox One y PlayStation 4, emulados por Bluetooth; cuéntanos qué tal el tuyo.
- **Pantallas anchas**: la imagen llena la pantalla y enseña más escena a los lados. Los vídeos siguen en 16:9.
  Si prefieres la imagen de la consola, con franjas, ve a **Ajustes**, **Imagen**.
- **Resolución**: **Ajustes** ofrece la de tu pantalla y después otras más ligeras con la misma forma. La de la pantalla es la
  más pesada: unos 10 fotogramas por segundo en nuestro Helio G99, donde 1092x480 va igual que la imagen 16:9 de la consola.
- **Medidor de rendimiento**: viene apagado. En **Ajustes** hay tres diseños: **Solo FPS**, **Línea** (de lado a lado) o **Caja**
  (con la gráfica). Los dos últimos enseñan también la media, el fotograma más lento de cada segundo (ms), la GPU, la CPU que usa el juego, y la
  temperatura y el consumo de la batería. Dibujarlo cuesta algo: la línea, alrededor de 1 fps de 28 en nuestro teléfono.
- **Lugar del medidor**: ponlo en cualquiera de nueve sitios, o elige **Donde yo lo deje** y arrástralo con el dedo (o la
  cruceta) en una pantalla como la del juego. La línea va arriba, abajo o a la altura a la que la arrastres. Nunca le
  quita un toque al juego y se aparta de los botones táctiles.

**Si algo falla**, [cuéntanoslo aquí](https://github.com/iCleyvin/ForgottenSands/issues/new/choose). Desinstalar la app borra el juego y tus partidas.

## Estado

Arranca, se juega, guarda y continúa, con sonido y mando, a 854x480 y con todos los efectos. Por defecto no hay límite de
fps: desde una partida más avanzada vemos entre 25 y 35 según la zona. La tabla se midió con un límite de 30, en el
teléfono y en caliente:

| Lugar | fps |
|---|---|
| Primera escena jugable, quieto (el sitio más pesado que conocemos) | 27 de media, 23 en el peor segundo |
| Primer combate | de 24 a 26 de media, de 20 a 23 en el peor segundo |
| Casi todo el resto de la primera zona | 30 |

Empezó en unos 15 fps. La sesión más larga hasta ahora es de 37 minutos.

Problemas conocidos:

- Esa sesión acabó con un cierre: el juego liberó un bloque de su propia memoria que ya estaba dañado. Ahora ese borrado se
  omite y se anota en el registro (`[heap]`). Aún no sabemos qué lo daña, y no hemos repetido una sesión larga.
- La primera vez que aparece un efecto, el juego puede pararse hasta 0,8 s mientras prepara sus *pipelines*. En las
  visitas siguientes no pasa.
- En una batalla muy grande el sonido puede cortarse. El descodificador ya no retiene su cerrojo para todas las voces,
  pero no hemos vuelto a medir esa batalla.

## Qué cambiamos para que arrancara

| Problema en la Mali-G57 | Cambio |
|---|---|
| La app se detiene: falta `VK_EXT_robustness2` | Ahora es opcional; los flujos de vértices sin usar leen un búfer de ceros |
| Cierre al crear el *pipeline layout*: admite 4 conjuntos de descriptores y el port usaba 5 | El montón de texturas se enlazaba tres veces; basta con una |
| Cierre: el cargador de Android da el nombre de Vulkan 1.2 de una función que el controlador 1.1 no tiene | Se toma del dispositivo la función de la extensión |
| No hay texturas BC (DXT) | Se descomprimen a RGBA8 al subirlas. Se ven igual y ocupan de 4 a 8 veces más |
| El menú de inicio no cabe en 480 líneas | Título a la izquierda y botones a la derecha |
| Se ignoraban los tamaños de menos de 720 líneas | Un tamaño fijo menor se usa tal cual |

## Qué cambiamos para que fuera jugable

Los fps son de la primera escena, en el orden en que lo hicimos.

| Cambio | fps |
|---|---|
| Constantes de los shaders en bloques uniformes en vez de un búfer de almacenamiento | de 16,8 a 18,1 |
| Se leen los niveles de mipmap de las texturas (su dirección no se convertía y no había ninguno) | 20,0 |
| El hilo de presentación ya no se crea de nuevo en cada imagen | 22,8 |
| Los registros del juego viven en variables locales, porque cada acceso a memoria es atómico | 23,7 |
| Compilación guiada por perfil; anillos separados para mallas e instantáneas del dispositivo; barreras más estrechas | 25,7 |
| Solo se convierten las constantes que lee cada shader: 0,9 KB en vez de 3,4 KB por dibujo | 26,8 |
| Los borrados de un destino entero pasan a ser la carga del pase siguiente: de 97 a 71 pases y copias en el primer combate | 27,3 |

Arreglos que no son de velocidad y pueden servir a otras GPU:

- Los pases de dibujo declaran que dependen de lo que escribieron los pases anteriores. Sin eso, al estrechar las
  barreras, el mundo entero desaparecía en imágenes sueltas.
- Una cascada de sombras que llega tarde conserva la imagen anterior en vez de quedar vacía.
- El descodificador XMA se queda sin contextos con menos facilidad, así que el sonido ya no desaparece.

Casi todas las decisiones dependen de lo que dice la GPU, nunca del nombre del teléfono.

## Compilar

En Linux, paso a paso: [BUILDING.md](recomp/BUILDING.md) (en inglés).

## Créditos y licencia

Partimos del port de Android 1.4.8 de [retrogameworld/ForgottenSands](https://github.com/retrogameworld/ForgottenSands):
la recompilación del juego y el primer port son trabajo suyo. Este repositorio contiene solo la app de Android para Mali.

Licencia: [GPL-3.0](LICENSE), como el original. Otros componentes: [THIRD_PARTY.md](recomp/THIRD_PARTY.md). El icono es un
personaje nuestro, modelado en Blender; no usa arte del juego.
