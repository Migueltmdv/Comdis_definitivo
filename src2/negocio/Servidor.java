package negocio;

import java.rmi.registry.LocateRegistry;
import java.rmi.server.UnicastRemoteObject;
import java.util.concurrent.*;

/**
 * Inicializa el servicio de mensajería y lo publica en el registro RMI.
 * Uso: negocio.Servidor [puerto=1099] [rutaBD=./datos/datos]
 */
public final class Servidor {
    public static void main(String[] args) throws Exception {
        int puerto=args.length>0?Integer.parseInt(args[0]):1099;
        var servicio=new ImplementacionServidor(args.length>1?args[1]:"./datos/datos");
        var registro=LocateRegistry.createRegistry(puerto);
        // Exporta el objeto para que los clientes puedan localizarlo como "Chat".
        registro.rebind("Chat",UnicastRemoteObject.exportObject(servicio,puerto));
        // Revisa periódicamente las sesiones para retirar las que llevan inactivas demasiado tiempo.
        Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(servicio::caducar,5,5,TimeUnit.SECONDS);
        System.out.println("Directorio disponible en el puerto "+puerto);
    }
}
