import java.rmi.Remote;
import java.rmi.RemoteException;

/**
 * Interfaz remota del servidor. Es el único punto de entrada de los clientes.
 *
 * SEGURIDAD: toda operación (salvo registrar) recibe SIEMPRE el nombre de
 * usuario, su clave y su referencia remota. El servidor comprueba las tres
 * cosas en cada llamada, de modo que nadie que no conozca la clave puede
 * desconectar, suplantar o modificar a otro usuario.
 *
 * Los mensajes entre usuarios NO pasan por aquí: van de cliente a cliente.
 */
public interface InterfazServidor extends Remote {

    /** Nombre con el que el servidor se publica en el registro RMI. */
    String NOMBRE = "ServidorMensajeria";

    /** Da de alta un usuario nuevo en la base de datos. */
    void registrar(String nombre, String clave) throws RemoteException, ErrorServicio;

    /**
     * Conecta al usuario. Notifica a sus amigos en línea y devuelve al cliente
     * su lista de amigos, los que están en línea y las solicitudes pendientes.
     */
    EstadoInicial conectar(String nombre, String clave, InterfazCliente ref)
            throws RemoteException, ErrorServicio;

    /** Desconecta al usuario y avisa a sus amigos en línea. */
    void desconectar(String nombre, String clave, InterfazCliente ref)
            throws RemoteException, ErrorServicio;

    /** Cambia la clave de acceso del usuario. */
    void cambiarClave(String nombre, String clave, InterfazCliente ref, String nuevaClave)
            throws RemoteException, ErrorServicio;

    /** Solicita amistad a otro usuario (aunque no esté en línea). */
    void solicitarAmistad(String nombre, String clave, InterfazCliente ref, String destino)
            throws RemoteException, ErrorServicio;

    /** Acepta o rechaza una solicitud de amistad recibida. */
    void responderSolicitud(String nombre, String clave, InterfazCliente ref,
                            String solicitante, boolean aceptar)
            throws RemoteException, ErrorServicio;
}
