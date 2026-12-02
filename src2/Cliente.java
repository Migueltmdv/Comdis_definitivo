import java.rmi.registry.LocateRegistry;
import javax.swing.*;

/** Punto de entrada del cliente. Uso: Cliente [host=localhost] [puerto=1099] [puertoBuzon=0] */
public final class Cliente {
    public static void main(String[] args) {
        try {
            var d=(InterfazServidor)LocateRegistry.getRegistry(args.length>0?args[0]:"localhost",args.length>1?Integer.parseInt(args[1]):1099).lookup("Chat");
            int p=args.length>2?Integer.parseInt(args[2]):0;
            SwingUtilities.invokeLater(()->ImplementacionCliente.acceso(d,p));
        } catch(Exception e) { JOptionPane.showMessageDialog(null,"No se pudo abrir el directorio: "+e.getMessage()); }
    }
}
