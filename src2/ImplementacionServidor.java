import java.rmi.RemoteException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Servidor de mensajería instantánea con Java RMI.
 *
 * El servidor SOLO: (1) gestiona usuarios, amistades y solicitudes a través de
 * DAOServidor (la única clase que toca la base de datos H2), (2) lleva el control de quién está en línea y (3) intercambia
 * las referencias remotas entre amigos. Los mensajes de chat NUNCA pasan por
 * aquí: cada cliente invoca directamente el objeto remoto de su amigo.
 */
public class ImplementacionServidor implements InterfazServidor {
    // Límites anti-abuso
    private static final int MAX_FALLOS = 5;                 // intentos de clave fallidos...
    private static final long BLOQUEO_MS = 30_000;           // ...antes de bloquear 30 s
    private static final int MAX_SOLICITUDES_PENDIENTES = 50;
    private static final int MAX_REGISTROS_POR_MINUTO = 30;

    private static final ErrorServicio FALLO_LOGIN =
            new ErrorServicio("Usuario o clave incorrectos");

    private final DAOServidor dao;
    private final Map<String, Sesion> sesiones = new ConcurrentHashMap<>();
    private final Map<String, Fallos> fallos = new ConcurrentHashMap<>();
    private final ArrayDeque<Long> registrosRecientes = new ArrayDeque<>();
    private final ScheduledExecutorService vigilante =
            Executors.newSingleThreadScheduledExecutor(r -> demonio(r, "vigilante"));

    // ------------------------------------------------------------------ tipos

    /** Acción remota a ejecutar sobre un cliente (recibe su ref y su token). */
    private interface Tarea {
        void ejecutar(InterfazCliente cliente, String token) throws RemoteException;
    }

    private static final class Fallos {
        int cuantos;
        long bloqueadoHasta;
    }

    /**
     * Sesión de un usuario conectado. Cada sesión tiene su PROPIA cola de
     * notificaciones (un hilo): un cliente lento o malicioso solo se bloquea
     * a sí mismo y nunca retrasa al servidor ni al resto de usuarios.
     */
    private static final class Sesion {
        final String nombre;
        final InterfazCliente ref;
        final String token = Seguridad.nuevoToken();
        final ExecutorService cola;
        volatile boolean activa = true;

        Sesion(String nombre, InterfazCliente ref) {
            this.nombre = nombre;
            this.ref = ref;
            this.cola = Executors.newSingleThreadExecutor(r -> demonio(r, "cola-" + nombre));
        }

        void apagar() {
            activa = false;
            cola.shutdown();
        }
    }

    private static Thread demonio(Runnable r, String nombre) {
        Thread t = new Thread(r, nombre);
        t.setDaemon(true);
        return t;
    }

    // ----------------------------------------------------------- construcción

    public ImplementacionServidor(DAOServidor dao) {
        this.dao = dao;
        // Cada 20 s se comprueba qué clientes siguen vivos (detecta caídas sin desconexión)
        vigilante.scheduleWithFixedDelay(
                () -> sesiones.values().forEach(s -> enviar(s, (c, t) -> c.ping(t))),
                20, 20, TimeUnit.SECONDS);
    }

    // ------------------------------------------------------------ operaciones

    @Override
    public void registrar(String nombreIn, String clave) throws ErrorServicio {
        String nombre = Seguridad.normalizarNombre(nombreIn);
        Seguridad.validarClave(clave);
        limitarRegistros();
        String sal = Seguridad.nuevaSal();
        if (!dao.crearUsuario(nombre, sal, Seguridad.hash(clave, sal))) {
            throw new ErrorServicio("El usuario ya existe");
        }
        log("Usuario registrado: " + nombre);
    }

    @Override
    public EstadoInicial conectar(String nombreIn, String clave, InterfazCliente ref)
            throws ErrorServicio {
        final String nombre = Seguridad.normalizarNombre(nombreIn);
        if (ref == null) {
            throw new ErrorServicio("Referencia remota no válida");
        }
        verificarClave(nombre, clave);

        // Si ya había una sesión: si sigue viva se rechaza; si estaba caída se limpia
        Sesion previa = sesiones.get(nombre);
        if (previa != null) {
            if (sigueViva(previa)) {
                throw new ErrorServicio("Este usuario ya está conectado desde otro cliente");
            }
            cerrarSesion(previa);
        }

        final Sesion nueva = new Sesion(nombre, ref);
        List<String> amigos;
        List<String> pendientes;
        HashMap<String, InterfazCliente> conectados = new HashMap<>();
        List<Sesion> amigosEnLinea = new ArrayList<>();
        synchronized (this) {
            if (sesiones.putIfAbsent(nombre, nueva) != null) {
                nueva.apagar();
                throw new ErrorServicio("Este usuario ya está conectado desde otro cliente");
            }
            try {
                amigos = dao.amigosDe(nombre);
                pendientes = dao.solicitudesPara(nombre);
            } catch (ErrorServicio e) {
                sesiones.remove(nombre, nueva);
                nueva.apagar();
                throw e;
            }
            for (String amigo : amigos) {
                Sesion s = sesiones.get(amigo);
                if (s != null) {
                    conectados.put(amigo, s.ref);
                    amigosEnLinea.add(s);
                }
            }
        }

        // 1) Avisar al resto de amigos de que hay un nuevo cliente en línea
        for (Sesion s : amigosEnLinea) {
            enviar(s, (c, t) -> c.amigoConectado(t, nombre, ref));
        }
        log("Conectado: " + nombre + " (amigos en línea: " + conectados.size() + ")");

        // 2) Informar al recién conectado de quiénes están en línea
        return new EstadoInicial(nueva.token, new ArrayList<>(amigos), conectados,
                new ArrayList<>(pendientes));
    }

    @Override
    public void desconectar(String nombreIn, String clave, InterfazCliente ref)
            throws ErrorServicio {
        cerrarSesion(autenticar(nombreIn, clave, ref));
    }

    @Override
    public void cambiarClave(String nombreIn, String clave, InterfazCliente ref, String nuevaClave)
            throws ErrorServicio {
        Sesion s = autenticar(nombreIn, clave, ref);
        Seguridad.validarClave(nuevaClave);
        String sal = Seguridad.nuevaSal();
        dao.cambiarClave(s.nombre, sal, Seguridad.hash(nuevaClave, sal));
        log("Clave modificada: " + s.nombre);
    }

    @Override
    public void solicitarAmistad(String nombreIn, String clave, InterfazCliente ref,
                                 String destinoIn) throws ErrorServicio {
        Sesion yo = autenticar(nombreIn, clave, ref);
        final String nombre = yo.nombre;
        final String destino = Seguridad.normalizarNombre(destinoIn);
        synchronized (this) {
            if (destino.equals(nombre)) {
                throw new ErrorServicio("No puedes enviarte una solicitud a ti mismo");
            }
            if (!dao.existe(destino)) {
                throw new ErrorServicio("El usuario '" + destino + "' no existe");
            }
            if (dao.sonAmigos(nombre, destino)) {
                throw new ErrorServicio("Ya sois amigos");
            }
            if (dao.haySolicitud(nombre, destino)) {
                throw new ErrorServicio("Ya has enviado una solicitud a ese usuario");
            }
            if (dao.haySolicitud(destino, nombre)) {
                // Solicitudes cruzadas: el otro ya quería ser amigo tuyo -> se acepta directamente
                if (dao.aceptarSolicitud(destino, nombre)) {
                    amistadCompletada(yo, destino);
                }
                return;
            }
            if (dao.contarSolicitudesPara(destino) >= MAX_SOLICITUDES_PENDIENTES) {
                throw new ErrorServicio("El usuario tiene demasiadas solicitudes pendientes");
            }
            dao.crearSolicitud(nombre, destino);
            Sesion d = sesiones.get(destino);
            if (d != null) {
                enviar(d, (c, t) -> c.solicitudRecibida(t, nombre));
            }
        }
        log("Solicitud de amistad: " + nombre + " -> " + destino);
    }

    @Override
    public void responderSolicitud(String nombreIn, String clave, InterfazCliente ref,
                                   String solicitanteIn, boolean aceptar) throws ErrorServicio {
        Sesion yo = autenticar(nombreIn, clave, ref);
        final String origen = Seguridad.normalizarNombre(solicitanteIn);
        synchronized (this) {
            if (aceptar) {
                if (!dao.aceptarSolicitud(origen, yo.nombre)) {
                    throw new ErrorServicio("No hay ninguna solicitud pendiente de ese usuario");
                }
                amistadCompletada(yo, origen);
                log("Amistad creada: " + origen + " <-> " + yo.nombre);
            } else if (!dao.rechazarSolicitud(origen, yo.nombre)) {
                throw new ErrorServicio("No hay ninguna solicitud pendiente de ese usuario");
            }
        }
    }

    // ------------------------------------------------------------- auxiliares

    /** Avisa a ambos usuarios (si están en línea) de la nueva amistad, con sus referencias. */
    private void amistadCompletada(Sesion yo, String otro) {
        final String nombre = yo.nombre;
        Sesion s = sesiones.get(otro);
        InterfazCliente refOtro = s == null ? null : s.ref;
        enviar(yo, (c, t) -> c.nuevoAmigo(t, otro, refOtro));
        if (s != null) {
            enviar(s, (c, t) -> c.nuevoAmigo(t, nombre, yo.ref));
        }
    }

    /**
     * Comprueba nombre + clave + referencia remota en CADA llamada. Sin la clave
     * correcta y sin ser el cliente que abrió la sesión no se puede hacer nada.
     */
    private Sesion autenticar(String nombreIn, String clave, InterfazCliente ref)
            throws ErrorServicio {
        String nombre = Seguridad.normalizarNombre(nombreIn);
        if (ref == null) {
            throw new ErrorServicio("Referencia remota no válida");
        }
        verificarClave(nombre, clave);
        Sesion s = sesiones.get(nombre);
        if (s == null || !s.ref.equals(ref)) {
            throw new ErrorServicio("Sesión no válida");
        }
        return s;
    }

    /** Verifica la clave con hash+sal, con bloqueo temporal tras demasiados fallos. */
    private void verificarClave(String nombre, String clave) throws ErrorServicio {
        String[] cred = dao.credenciales(nombre);
        if (cred == null) {
            // Gasta el mismo tiempo que un usuario real y responde igual
            Seguridad.hash(clave == null ? "" : clave, Seguridad.SAL_FALSA);
            throw FALLO_LOGIN;
        }
        Fallos f = fallos.computeIfAbsent(nombre, k -> new Fallos());
        synchronized (f) {
            if (System.currentTimeMillis() < f.bloqueadoHasta) {
                throw new ErrorServicio(
                        "Demasiados intentos fallidos: cuenta bloqueada unos segundos");
            }
        }
        boolean ok = clave != null && clave.length() <= Seguridad.MAX_CLAVE
                && Seguridad.iguales(Seguridad.hash(clave, cred[0]), cred[1]);
        synchronized (f) {
            if (ok) {
                f.cuantos = 0;
                return;
            }
            if (++f.cuantos >= MAX_FALLOS) {
                f.cuantos = 0;
                f.bloqueadoHasta = System.currentTimeMillis() + BLOQUEO_MS;
                log("Bloqueo temporal por intentos fallidos: " + nombre);
            }
        }
        throw FALLO_LOGIN;
    }

    private synchronized void limitarRegistros() throws ErrorServicio {
        long ahora = System.currentTimeMillis();
        while (!registrosRecientes.isEmpty() && ahora - registrosRecientes.peekFirst() > 60_000) {
            registrosRecientes.pollFirst();
        }
        if (registrosRecientes.size() >= MAX_REGISTROS_POR_MINUTO) {
            throw new ErrorServicio("Demasiados registros; inténtalo de nuevo en un minuto");
        }
        registrosRecientes.addLast(ahora);
    }

    private boolean sigueViva(Sesion s) {
        try {
            s.ref.ping(s.token);
            return true;
        } catch (RemoteException | RuntimeException e) {
            return false;
        }
    }

    /** Pone una notificación en la cola del destinatario; si falla, se le da por caído. */
    private void enviar(Sesion destino, Tarea tarea) {
        try {
            destino.cola.execute(() -> {
                if (!destino.activa) {
                    return;
                }
                try {
                    tarea.ejecutar(destino.ref, destino.token);
                } catch (RemoteException e) {
                    cerrarSesion(destino);
                } catch (RuntimeException e) {
                    log("Cliente " + destino.nombre + " rechazó una notificación: " + e);
                }
            });
        } catch (RejectedExecutionException cerrada) {
            // la sesión ya se cerró
        }
    }

    /** Cierra la sesión (idempotente) y avisa a los amigos en línea de la desconexión. */
    private void cerrarSesion(Sesion s) {
        if (!sesiones.remove(s.nombre, s)) {
            return;
        }
        s.apagar();
        log("Desconectado: " + s.nombre);
        try {
            for (String amigo : dao.amigosDe(s.nombre)) {
                Sesion d = sesiones.get(amigo);
                if (d != null) {
                    enviar(d, (c, t) -> c.amigoDesconectado(t, s.nombre));
                }
            }
        } catch (ErrorServicio e) {
            // ya registrado por BaseDatos
        }
    }

    private static void log(String mensaje) {
        System.out.println("[" + new SimpleDateFormat("HH:mm:ss").format(new Date()) + "] " + mensaje);
    }
}
