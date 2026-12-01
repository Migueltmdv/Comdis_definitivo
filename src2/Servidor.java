import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;

/**
 * Punto de entrada del servidor.
 * Uso: Servidor [puertoRegistro=1099] [rutaBD=./datos/datos]
 * (la base de datos H2 queda en datos/datos.mv.db)
 */
public class Servidor {

    /** Exporta la implementación y la publica en un registro RMI propio. */
    public static Registry arrancar(ImplementacionServidor servidor, int puerto)
            throws RemoteException {
        InterfazServidor stub = (InterfazServidor) UnicastRemoteObject.exportObject(servidor, 0);
        // El registro de RMI solo admite bind/rebind/unbind desde la propia máquina
        Registry registro = LocateRegistry.createRegistry(puerto);
        registro.rebind(InterfazServidor.NOMBRE, stub);
        return registro;
    }

    public static void main(String[] args) throws Exception {
        int puerto = args.length > 0 ? Integer.parseInt(args[0]) : 1099;
        String ruta = args.length > 1 ? args[1] : "./datos/datos";

        Seguridad.configurarRMI(5000);
        DAOServidor dao = new DAOServidor(ruta);
        Runtime.getRuntime().addShutdownHook(new Thread(dao::close));
        arrancar(new ImplementacionServidor(dao), puerto);
        System.out.println("Servidor de mensajería listo en el puerto " + puerto
                + " (base de datos H2: " + ruta + ".mv.db)");
    }
}
