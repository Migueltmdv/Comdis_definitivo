package chat;

import java.io.Serializable;
import java.rmi.*;
import java.util.*;

public final class Api {
    private Api() {}
    public enum Modo { LIBRE, ESTATICO, DINAMICO }
    public static class Aviso extends Exception {
        public Aviso(String mensaje) { super(mensaje); }
    }
    public interface Buzon extends Remote {
        void recibir(String emisor, String texto) throws RemoteException;
    }
    public record Vista(Map<String,Buzon> contactos, List<String> pendientes,
                        String aviso) implements Serializable {}
    public record Acceso(UUID sesion, Vista inicial) implements Serializable {}
    public interface Directorio extends Remote {
        Modo modo() throws RemoteException;
        void registrar(String nombre, String clave) throws RemoteException, Aviso;
        Acceso entrar(String nombre, String clave, Buzon buzon) throws RemoteException, Aviso;
        Vista esperar(UUID sesion) throws RemoteException, Aviso;
        void salir(UUID sesion) throws RemoteException, Aviso;
        void cambiarClave(UUID sesion, String actual, String nueva) throws RemoteException, Aviso;
        void solicitar(UUID sesion, String destino) throws RemoteException, Aviso;
        void responder(UUID sesion, String origen, boolean aceptar) throws RemoteException, Aviso;
    }
}
