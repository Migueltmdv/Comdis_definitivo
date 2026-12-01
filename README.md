# Mensajería instantánea con Java RMI + H2 (apartados a, b y c)

## Estructura
```
Comdis_definitivo/
├── datos/                  ← base de datos H2 (se crea sola al arrancar el servidor)
│   └── datos.mv.db         ← AQUÍ están los usuarios, amistades y solicitudes
├── gradle/                 ← wrapper de Gradle (el tuyo, no se toca)
├── lib/h2.jar              ← driver/motor H2 (el tuyo)
├── src2/
│   ├── InterfazServidor.java        interfaz remota del servidor
│   ├── InterfazCliente.java         interfaz remota de cada cliente
│   ├── ImplementacionServidor.java  lógica del servidor (sesiones, avisos, amistades)
│   ├── DAOServidor.java             ÚNICA clase que habla con la base de datos H2
│   ├── ImplementacionCliente.java   lógica del cliente (objeto remoto + envío directo)
│   ├── Servidor.java                main del servidor (crea el registro RMI)
│   ├── Cliente.java                 main del cliente
│   ├── VentanaAcceso.java           GUI: entrar / registrarse
│   ├── VentanaChat.java             GUI: amigos y chats
│   ├── Seguridad.java               hash PBKDF2, validaciones, filtro de deserialización
│   └── EstadoInicial.java, ErrorServicio.java   objetos serializables de intercambio
├── build.gradle, settings.gradle, gradlew, gradlew.bat
```
Flujo en el servidor: `cliente --RMI--> ImplementacionServidor --> DAOServidor --> H2 (datos/datos.mv.db)`.
El cliente nunca ve la base de datos. Los mensajes de chat van de cliente a cliente (nunca por el servidor).

## Ejecución
```
./gradlew servidor                       # registro en el puerto 1099, BD en datos/datos.mv.db
./gradlew cliente -Pid=ana               # una terminal por cliente
./gradlew cliente -Pid=bea
./gradlew empaquetar                     # genera mensajeria.jar (clases + H2)
```
Varios equipos: `./gradlew servidor -Pip=IP_SERVIDOR` y
`./gradlew cliente -Phost=IP_SERVIDOR -Pip=IP_DE_ESTE_EQUIPO` (los clientes se escriben directamente entre sí).

## La base de datos
- Fichero: `datos/datos.mv.db`. `datos.trace.db` es solo el log de errores de H2.
- Tablas: `CHAT_USUARIOS` (nombre, sal, clave_hash), `CHAT_AMISTADES` (a, b con a<b: una fila por amistad, relación biyectiva) y `CHAT_SOLICITUDES` (origen, destino).
- Para mirarla con la consola de H2 **con el servidor parado** (H2 bloquea el fichero mientras el servidor lo usa):
  `java -cp lib/h2.jar org.h2.tools.Console` → URL `jdbc:h2:./datos/datos`, usuario `sa`, sin clave.
- Para empezar de cero basta con borrar `datos/datos.mv.db` con el servidor parado.

## Prueba de uso
1. Cliente 1: usuario `ana` + clave → *Registrarse*, luego *Entrar*. Igual con `bea` en otra terminal.
2. `ana` → *Añadir amigo…* → `bea`. `bea` recibe el diálogo para aceptar (si estaba desconectada se lo pregunta al conectarse).
3. Al aceptar se ven con ● verde. Doble clic en el amigo → chat directo.
4. Cerrar una ventana → el otro ve ○ al instante.

## Cómo se cumple el enunciado
- **Mensajes sin pasar por el servidor**: el servidor solo entrega las referencias remotas de los amigos; `ImplementacionCliente.enviar` llama a `recibirMensaje` del cliente destino. `InterfazServidor` no tiene ningún método que reciba mensajes.
- **Avisos**: al conectar se avisa a los amigos en línea y se devuelve al recién llegado quiénes lo están (`EstadoInicial`); al desconectar (o caerse) se avisa a los amigos. Solo a amigos.
- **Amistad**: solicitud por nombre, válida solo tras aceptarla; pendientes guardadas en la BD aunque el usuario esté desconectado.
- **Clave modificable**: `cambiarClave`.

## Seguridad
- Cada operación recibe **nombre + clave + referencia remota** y el servidor comprueba las tres: sin la clave no se puede desconectar, suplantar ni modificar a otro.
- Claves con PBKDF2-HMAC-SHA256 + sal; bloqueo de 30 s tras 5 fallos; límites de registros y de solicitudes pendientes.
- Consultas SQL parametrizadas; nombres validados; filtro de deserialización.
- Cola de notificaciones y timeout por cliente: uno colgado no bloquea al servidor ni a los demás; `ping` periódico.
- Avisos del servidor con token secreto de sesión; los mensajes entre clientes se aceptan solo de amigos en línea con la referencia entregada por el servidor.
- Limitación: RMI no cifra el tráfico (haría falta SSL).
