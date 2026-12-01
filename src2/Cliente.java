import java.rmi.RemoteException;
import java.util.concurrent.ExecutionException;
import javax.swing.SwingUtilities;

/**
 * Punto de entrada del cliente. Uso: Cliente [host=localhost] [puerto=1099] [usuario]
 * Abre la pantalla de acceso (VentanaAcceso) y, tras entrar, la ventana de chat.
 */
public class Cliente {

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int puerto = 1099;
        if (args.length > 1) {
            try {
                puerto = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                System.err.println("Puerto no válido, se usa 1099");
            }
        }
        String id = args.length > 2 ? args[2] : "";
        Seguridad.configurarRMI(15000);
        final int p = puerto;
        SwingUtilities.invokeLater(() -> VentanaAcceso.mostrar(host, p, id));
    }

    /** Traduce una excepción a un mensaje legible (sin detalles internos). */
    static String textoError(Throwable e) {
        while (e instanceof ExecutionException && e.getCause() != null) {
            e = e.getCause();
        }
        if (e instanceof ErrorServicio) {
            return e.getMessage();
        }
        if (e instanceof RemoteException || e instanceof java.rmi.NotBoundException) {
            return "No se pudo comunicar con el servidor";
        }
        if (e instanceof SecurityException) {
            return "Operación rechazada por seguridad";
        }
        return "Error: " + e;
    }
}
