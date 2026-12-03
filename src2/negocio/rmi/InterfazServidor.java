package negocio.rmi;

import java.rmi.*;
import java.io.Serializable;
import java.util.*;

/**
 * API RMI del servidor y tipos de datos usados por esa API.
 * Los mensajes de chat NO pasan por aquí: van de cliente a cliente.
 */
public interface InterfazServidor extends Remote {

    /** Resultado de iniciar sesión: identificador de sesión y estado inicial. */
    public record Acceso(UUID sesion, Vista inicial) implements Serializable {}

    /** Estado actualizado que el servidor entrega a un cliente. */
    public record Vista(Map<String,InterfazCliente> contactos, List<String> pendientes,
                        String aviso) implements Serializable {}

    /** Error previsto producido por una operación del servidor. */
    public class Aviso extends Exception {
        public Aviso(String mensaje) { super(mensaje); }
    }

    void registrar(String nombre, String clave) throws RemoteException, Aviso;
    Acceso entrar(String nombre, String clave, InterfazCliente buzon) throws RemoteException, Aviso;
    Vista esperar(UUID sesion) throws RemoteException, Aviso;
    void salir(UUID sesion) throws RemoteException, Aviso;
    void cambiarClave(UUID sesion, String actual, String nueva) throws RemoteException, Aviso;
    void solicitar(UUID sesion, String destino) throws RemoteException, Aviso;
    void responder(UUID sesion, String origen, boolean aceptar) throws RemoteException, Aviso;
}
