import java.rmi.registry.LocateRegistry;
import java.rmi.server.UnicastRemoteObject;
import java.util.concurrent.*;

/** Punto de entrada del servidor. Uso: Servidor [puerto=1099] [rutaBD=./datos/datos] */
public final class Servidor {
    public static void main(String[] args) throws Exception {
        int puerto=args.length>0?Integer.parseInt(args[0]):1099;
        var servicio=new ImplementacionServidor(args.length>1?args[1]:"./datos/datos");
        var registro=LocateRegistry.createRegistry(puerto);
        registro.rebind("Chat",UnicastRemoteObject.exportObject(servicio,puerto));
        Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(servicio::caducar,5,5,TimeUnit.SECONDS);
        System.out.println("Directorio disponible en el puerto "+puerto);
    }
}
