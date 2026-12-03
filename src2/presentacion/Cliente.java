package presentacion;

import negocio.rmi.InterfazServidor;
import java.rmi.registry.LocateRegistry;
import javax.swing.*;

/**
 * Conecta con el directorio RMI y abre el diálogo de acceso.
 * Uso: presentacion.Cliente [host=localhost] [puerto=1099] [puertoBuzon=0]
 */
public final class Cliente {
    public static void main(String[] args) {
        try {
            // Obtiene la referencia remota publicada por el servidor con el nombre "Chat".
            var d=(InterfazServidor)LocateRegistry.getRegistry(args.length>0?args[0]:"localhost",args.length>1?Integer.parseInt(args[1]):1099).lookup("Chat");
            // Con el puerto 0, RMI asigna automáticamente un puerto al buzón local.
            int p=args.length>2?Integer.parseInt(args[2]):0;
            // Crea el diálogo en el hilo de eventos de Swing.
            SwingUtilities.invokeLater(()->ImplementacionCliente.acceso(d,p));
        } catch(Exception e) {
            ImplementacionCliente.mostrarError("No se pudo abrir el directorio", e.getMessage());
        }
    }
}
