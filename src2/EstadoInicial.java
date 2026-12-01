import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;

/**
 * Lo que el servidor devuelve a un cliente al conectarse: su token de sesión,
 * su lista de amigos, las referencias remotas de los amigos que están en línea
 * y las solicitudes de amistad que tenía pendientes de responder.
 */
public class EstadoInicial implements Serializable {
    private static final long serialVersionUID = 1L;

    public final String token;
    public final ArrayList<String> amigos;
    public final HashMap<String, InterfazCliente> conectados;
    public final ArrayList<String> solicitudesPendientes;

    public EstadoInicial(String token, ArrayList<String> amigos,
                         HashMap<String, InterfazCliente> conectados,
                         ArrayList<String> solicitudesPendientes) {
        this.token = token;
        this.amigos = amigos;
        this.conectados = conectados;
        this.solicitudesPendientes = solicitudesPendientes;
    }
}
