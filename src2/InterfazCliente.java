import java.rmi.Remote;
import java.rmi.RemoteException;

/**
 * Interfaz remota que exporta cada cliente.
 *
 * - recibirMensaje la invoca directamente otro CLIENTE (nunca el servidor):
 *   así los mensajes jamás pasan por el servidor.
 * - El resto son notificaciones del SERVIDOR. Llevan un token secreto de
 *   sesión que solo conocen el servidor y este cliente; si no coincide, se
 *   rechaza la llamada (evita que un tercero falsee avisos de conexión).
 */
public interface InterfazCliente extends Remote {

    /** Mensaje directo de otro cliente. refEmisor permite verificar al emisor. */
    void recibirMensaje(String de, InterfazCliente refEmisor, String texto) throws RemoteException;

    void amigoConectado(String token, String nombre, InterfazCliente ref) throws RemoteException;

    void amigoDesconectado(String token, String nombre) throws RemoteException;

    /** Alguien te ha enviado una solicitud de amistad estando tú en línea. */
    void solicitudRecibida(String token, String de) throws RemoteException;

    /** Se ha completado una amistad (ref es null si el amigo no está en línea). */
    void nuevoAmigo(String token, String nombre, InterfazCliente ref) throws RemoteException;

    /** Comprobación de que el cliente sigue vivo. */
    void ping(String token) throws RemoteException;
}
