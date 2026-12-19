# Las Arenas Olvidadas en Mali

<img src="recomp/source/android/app/res/mipmap-xxxhdpi/ic_launcher.png" width="128" alt="Icono de la app">

[English](README-MALI.md)

Un fork de [retrogameworld/ForgottenSands](https://github.com/retrogameworld/ForgottenSands) (versión de Android 1.4.8)
que arranca, y se juega bien, en GPU Mali con Vulkan 1.1. Todo el trabajo duro, la recompilación y el port, es suyo; este fork solo añade
lo que necesitaba nuestro teléfono. No es oficial ni tiene relación con Ubisoft.

**Necesitas tu propio disco de Xbox 360.** Aquí no hay nada del juego: ni datos, ni ejecutable, ni código traducido.

Teléfono de pruebas: Tecno Pova 5 (Helio G99, Mali-G57 MC2, 8 GB, Android 14), con la imagen enviada a un GamePad de
Wii U a 854x480.

## Hecho para móviles modestos

Lo afinamos en un móvil de gama baja, no en uno caro: un Helio G99 con una Mali-G57 de dos núcleos. La escena más pesada
que conocemos pasó de unos 15 a 27 fps **con todos los efectos puestos**. Lo logramos quitando trabajo inútil, y
más abajo están los cambios de velocidad con los fps que dio cada uno en ese móvil.

**¿Tienes un móvil con Mali? Pruébalo y [cuéntanos cómo te va](https://github.com/iCleyvin/ForgottenSands/issues/new/choose), bien o mal.** Solo lo hemos
probado en un teléfono, así que cada informe ayuda. Tienes que compilarlo tú, con tu propio disco (mira [Compilar](#compilar)).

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

En Linux: [LINUX.md](recomp/source/android/linux/LINUX.md). En Windows: [BUILDING.md](recomp/BUILDING.md).
Licencia: GPL-3.0, como el original. El icono es un personaje nuestro, modelado en Blender;
no usa arte del juego.
