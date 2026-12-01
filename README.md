# Mensajería instantánea con Java RMI

## Puesta en marcha

Necesitas Java 17 o posterior con soporte de escritorio en los equipos cliente. El proyecto incluye las clases compiladas en `mensajeria.jar` y la base de datos H2 en `lib/h2.jar`. Abre las terminales en la carpeta que contiene este README. El registro RMI arranca dentro del servidor.

En Linux o macOS, inicia un servidor:

```bash
java -cp 'mensajeria.jar:lib/*' chat.Servidor DINAMICO
```

En dos terminales adicionales, ejecuta una vez por cliente:

```bash
java -cp mensajeria.jar chat.Cliente localhost
```

En Windows, el comando del servidor es `java -cp "mensajeria.jar;lib/*" chat.Servidor DINAMICO`. El comando del cliente es el mismo.

## Qué probar en cada modalidad

| Modo del servidor | Cuentas | Demostración |
|---|---|---|
| LIBRE | Elige cualquier nombre disponible, sin clave. | Abre Ana y Bruno. Cada ventana muestra al otro. Selecciona el contacto, escribe y pulsa Intro. Cierra Bruno y observa el aviso en Ana. |
| ESTATICO | ana, bruno y carla. Clave inicial compartida: practica123. | Ana y Carla son amigas de Bruno. Ana y Carla no son amigas entre sí. Entra con los tres y compara sus listas. Cambia la clave desde la ventana de Ana y vuelve a entrar. |
| DINAMICO | Cada persona elige «Registrarme» con nombre y clave. Al registrarse entra en la sesión. | Registra dos cuentas. Desconecta a la segunda. Desde la primera usa «Añadir amigo» con el nombre exacto de la segunda. Cuando esta vuelva, abre «Solicitudes» y acepta o rechaza. Si acepta, los dos podrán escribirse cuando estén en línea. |

Los nombres distinguen mayúsculas de minúsculas. Cada modo con cuentas mantiene su propio archivo en la carpeta `datos` del servidor. Reiniciar el servidor conserva las cuentas, claves, amistades y solicitudes. Los mensajes quedan únicamente en la memoria de cada cliente durante la sesión. Puedes consultar un chat previo aunque el contacto se haya desconectado.

## Ejecución entre ordenadores

Ejemplo para una red de prácticas en la que el servidor tiene IP 192.168.1.10 y dos clientes tienen IP 192.168.1.20 y 192.168.1.30. Sustituye las direcciones por las tuyas. Cada proceso debe anunciar una dirección que los demás puedan alcanzar.

```bash
# Servidor
java -Djava.rmi.server.hostname=192.168.1.10 -cp 'mensajeria.jar:lib/*' chat.Servidor DINAMICO 1099

# Cliente A
java -Djava.rmi.server.hostname=192.168.1.20 -cp mensajeria.jar chat.Cliente 192.168.1.10 1099 5001

# Cliente B
java -Djava.rmi.server.hostname=192.168.1.30 -cp mensajeria.jar chat.Cliente 192.168.1.10 1099 5001
```

El servidor comparte el puerto TCP 1099 entre registro y directorio. Los clientes deben poder recibir conexiones TCP de los demás en el puerto de su buzón. Si utilizas dos clientes en un mismo equipo, asigna puertos distintos u omite el último argumento para que RMI elija un puerto libre.

## Funcionamiento

1. Cada cliente exporta un objeto remoto que implementa `Api.Buzon`. Al llamar a `entrar`, entrega la referencia remota de su buzón. El directorio devuelve un identificador de sesión y una vista con los contactos visibles en línea y sus referencias.
2. El servidor mantiene una cola de novedades por sesión. El cliente espera en segundo plano con `esperar`. Una conexión, desconexión o solicitud pertinente despierta la espera. La primera vista se obtiene durante el alta y los cambios posteriores se encolan para conservar el orden. Si un proceso desaparece sin cerrar sesión, el servidor lo retira tras unos 30–35 segundos sin actividad.
3. Al pulsar «Enviar», el cliente emisor obtiene el buzón del destinatario de su vista local y llama directamente a `destino.recibir(usuario, mensaje)`. El receptor incorpora el texto a la conversación usando el hilo de eventos de Swing. El directorio carece de una operación para enviar mensajes.
4. H2 guarda tres tablas: `cuenta` contiene nombre, sal y hash PBKDF2 de la clave; `solicitud` conserva el par ordenado solicitante/destinatario; `amistad` guarda una sola fila por pareja, con los nombres ordenados. Al aceptar se borra la solicitud y se inserta la pareja en una misma transacción. Ambos usuarios pasan a verse. Rechazar solo retira la solicitud.

## Archivos y comprobación

- `src/chat/Api.java` define los contratos RMI y los datos transferidos.
- `src/chat/Servidor.java` gestiona sesiones, visibilidad, solicitudes y caducidad.
- `src/chat/Almacen.java` implementa la persistencia SQL y el tratamiento de claves.
- `src/chat/Cliente.java` contiene la interfaz Swing y el buzón de mensajes.
- `pruebas/chat/Prueba.java` arranca servidores en procesos separados y comprueba los tres modos, la persistencia tras reiniciar y una entrega directa después de detener el servidor.

Para recompilar y ejecutar las pruebas desde Linux o macOS con el JDK instalado:

```bash
mkdir -p out
javac --release 17 -encoding UTF-8 -d out src/chat/*.java
jar --create --file mensajeria.jar -C out chat
javac --release 17 -encoding UTF-8 -cp out -d out pruebas/chat/Prueba.java
java -Djava.rmi.server.hostname=127.0.0.1 -cp 'out:lib/*' chat.Prueba
```

La prueba trabaja sobre una base de datos temporal independiente de los datos de la aplicación.

## Dependencia

H2 Database Engine 2.3.232 se distribuye con su licencia en lib/LICENCIA-H2.txt. Proyecto y código fuente: https://github.com/h2database/h2database/releases/tag/version-2.3.232
