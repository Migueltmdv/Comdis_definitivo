import java.nio.charset.StandardCharsets;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lógica del cliente (sin interfaz gráfica). Exporta su propio objeto remoto
 * para que los AMIGOS le envíen mensajes directamente, y usa las referencias
 * remotas de sus amigos para enviarles los suyos. El servidor nunca ve un mensaje.
 */
public class ImplementacionCliente implements InterfazCliente {
    public static final int MAX_MENSAJE = 1000;

    /** Eventos que la interfaz gráfica (o un test) quiere conocer. */
    public interface Oyente {
        void listaAmigosCambiada();
        void mensaje(String de, String texto);
        void solicitud(String de);
        void aviso(String texto);
    }

    @FunctionalInterface
    public interface Accion {
        void ejecutar() throws Exception;
    }

    private final String host;
    private final int puerto;
    private final String usuario;
    private volatile String clave;

    private InterfazServidor servidor;
    private InterfazCliente stub;
    private String token;
    private final Object cerrojo = new Object();

    private final Set<String> amigos = ConcurrentHashMap.newKeySet();
    private final Map<String, InterfazCliente> conectados = new ConcurrentHashMap<>();
    private volatile Oyente oyente;
    private final ExecutorService envios = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "envio");
        t.setDaemon(true);
        return t;
    });

    public ImplementacionCliente(String host, int puerto, String usuario, String clave) throws ErrorServicio {
        this.host = host;
        this.puerto = puerto;
        this.usuario = Seguridad.normalizarNombre(usuario);
        Seguridad.validarClave(clave);
        this.clave = clave;
    }

    public void setOyente(Oyente o) {
        this.oyente = o;
    }

    public String usuario() {
        return usuario;
    }

    // -------------------------------------------------------- acceso al servidor

    private static InterfazServidor localizar(String host, int puerto) throws Exception {
        Registry registro = LocateRegistry.getRegistry(host, puerto);
        return (InterfazServidor) registro.lookup(InterfazServidor.NOMBRE);
    }

    public static void registrar(String host, int puerto, String usuario, String clave)
            throws Exception {
        Seguridad.normalizarNombre(usuario);
        Seguridad.validarClave(clave);
        localizar(host, puerto).registrar(usuario, clave);
    }

    /** Exporta el objeto remoto y se conecta. Devuelve las solicitudes pendientes. */
    public List<String> conectar() throws Exception {
        synchronized (cerrojo) { // las notificaciones del servidor esperan a que termine
            stub = (InterfazCliente) UnicastRemoteObject.exportObject(this, 0);
            try {
                servidor = localizar(host, puerto);
                EstadoInicial e = servidor.conectar(usuario, clave, stub);
                token = e.token;
                amigos.addAll(e.amigos);
                conectados.putAll(e.conectados);
                return e.solicitudesPendientes;
            } catch (Exception ex) {
                UnicastRemoteObject.unexportObject(this, true);
                throw ex;
            }
        }
    }

    public void desconectar() {
        try {
            servidor.desconectar(usuario, clave, stub);
        } catch (Exception ignorada) {
            // si el servidor no responde, él mismo nos dará por caídos
        }
        try {
            UnicastRemoteObject.unexportObject(this, true);
        } catch (Exception ignorada) { }
        envios.shutdownNow();
    }

    public void cambiarClave(String nueva) throws Exception {
        Seguridad.validarClave(nueva);
        servidor.cambiarClave(usuario, clave, stub, nueva);
        clave = nueva;
    }

    public void solicitarAmistad(String destino) throws Exception {
        servidor.solicitarAmistad(usuario, clave, stub, destino);
    }

    public void responderSolicitud(String solicitante, boolean aceptar) throws Exception {
        servidor.responderSolicitud(usuario, clave, stub, solicitante, aceptar);
    }

    // ---------------------------------------------------- mensajes cliente-cliente

    /** Envía el mensaje DIRECTAMENTE al cliente del amigo (sin pasar por el servidor). */
    public void enviar(String amigo, String texto) {
        InterfazCliente destino = conectados.get(amigo);
        if (destino == null) {
            avisar("'" + amigo + "' no está en línea");
            return;
        }
        String t = texto.length() > MAX_MENSAJE ? texto.substring(0, MAX_MENSAJE) : texto;
        envios.execute(() -> {
            try {
                destino.recibirMensaje(usuario, stub, t);
            } catch (RemoteException e) {
                conectados.remove(amigo, destino);
                avisar("No se pudo entregar el mensaje a '" + amigo + "'");
                cambiada();
            }
        });
    }

    @Override
    public void recibirMensaje(String de, InterfazCliente refEmisor, String texto) {
        // Solo se aceptan mensajes de amigos en línea cuya referencia coincide con
        // la que nos dio el servidor: nadie puede suplantar a un amigo.
        InterfazCliente esperado = de == null ? null : conectados.get(de);
        if (esperado == null || refEmisor == null || !esperado.equals(refEmisor)) {
            throw new SecurityException("Emisor no autorizado");
        }
        if (texto == null || texto.length() > 2 * MAX_MENSAJE) {
            throw new SecurityException("Mensaje no válido");
        }
        Oyente o = oyente;
        if (o != null) {
            o.mensaje(de, texto);
        }
    }

    // ------------------------------------------------- notificaciones del servidor

    private void verificar(String t) {
        synchronized (cerrojo) {
            if (t == null || token == null || !MessageDigest.isEqual(
                    t.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
                throw new SecurityException("Token de servidor no válido");
            }
        }
    }

    @Override
    public void amigoConectado(String t, String nombre, InterfazCliente ref) {
        verificar(t);
        amigos.add(nombre);
        conectados.put(nombre, ref);
        cambiada();
    }

    @Override
    public void amigoDesconectado(String t, String nombre) {
        verificar(t);
        conectados.remove(nombre);
        cambiada();
    }

    @Override
    public void solicitudRecibida(String t, String de) {
        verificar(t);
        Oyente o = oyente;
        if (o != null) {
            o.solicitud(de);
        }
    }

    @Override
    public void nuevoAmigo(String t, String nombre, InterfazCliente ref) {
        verificar(t);
        amigos.add(nombre);
        if (ref != null) {
            conectados.put(nombre, ref);
        }
        avisar("Ahora eres amigo de '" + nombre + "'");
        cambiada();
    }

    @Override
    public void ping(String t) {
        verificar(t);
    }

    // ------------------------------------------------------------------ consultas

    public List<String> amigosOrdenados() {
        List<String> l = new ArrayList<>(amigos);
        l.sort(String::compareTo);
        return l;
    }

    public boolean estaConectado(String amigo) {
        return conectados.containsKey(amigo);
    }

    private void cambiada() {
        Oyente o = oyente;
        if (o != null) {
            o.listaAmigosCambiada();
        }
    }

    private void avisar(String texto) {
        Oyente o = oyente;
        if (o != null) {
            o.aviso(texto);
        }
    }
}
