package negocio.rmi;

import java.rmi.*;

/** Lo que cada cliente expone por RMI: otros clientes le envían mensajes directamente. */
public interface InterfazCliente extends Remote {
    void recibir(String emisor, String texto) throws RemoteException;
}
