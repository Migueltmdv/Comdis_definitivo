package negocio;

import datos.FachadaBaseDatos;
import negocio.rmi.InterfazCliente;
import negocio.rmi.InterfazServidor;

import java.rmi.RemoteException;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Gestiona las cuentas, las sesiones en línea y los avisos de amistad. */
public final class ImplementacionServidor implements InterfazServidor {
    private static final long ESPERA_AVISOS_NANOS = TimeUnit.SECONDS.toNanos(5);
    private static final long INACTIVIDAD_MAXIMA_NANOS = TimeUnit.SECONDS.toNanos(30);

    private static final class Sesion {
        final UUID id = UUID.randomUUID();
        String usuario;
        final InterfazCliente buzon;
        final Deque<Vista> avisosPendientes = new ArrayDeque<>();
        long ultimaActividad = System.nanoTime();

        Sesion(String usuario, InterfazCliente buzon) {
            this.usuario = usuario;
            this.buzon = buzon;
        }
    }

    //se accede a ellos siempre dentro de un bloque synchronized
    private final Map<UUID, Sesion> sesionesPorId = new HashMap<>();
    private final Map<String, Sesion> sesionesPorUsuario = new HashMap<>();
    private final FachadaBaseDatos baseDatos;

    ImplementacionServidor(String rutaBaseDatos) throws SQLException {
        baseDatos = new FachadaBaseDatos(rutaBaseDatos);
    }


   /*Sirve para registrar un nuevo usuario. */
    @Override
    public synchronized void registrar(String usuario, String clave) throws Aviso, RemoteException {
        validarNombre(usuario);
        validarFormatoClave(clave);
        try {
            if (baseDatos.existeUsuario(usuario)) {
                throw new Aviso("Nombre ocupado.");
            }
            // Crea el usuario en la base de datos si no existe
            baseDatos.crearUsuario(usuario, clave);
        } catch (SQLException e) {
            throw errorBaseDatos(e);
        }
    }


    /*Sirve para iniciar sesión. */
    @Override
    public synchronized Acceso entrar(String usuario, String clave, InterfazCliente buzon)
            throws Aviso, RemoteException {
        validarNombre(usuario);
        if (buzon == null) {
            throw new Aviso("Falta el buzón.");
        }
        try {
            if (clave == null || !baseDatos.validarUsuario(usuario, clave)) {
                throw new Aviso("Usuario o clave incorrectos.");
            }
            if (sesionesPorUsuario.containsKey(usuario)) {
                throw new Aviso("El usuario ya está conectado.");
            }

            //si todo va bien, se crea la sesión y se devuelve el identificador de sesión
            Sesion sesion = new Sesion(usuario, buzon);

            // Crea la vista inicial con los contactos y solicitudes pendientes
            Vista vistaInicial = crearVista(sesion, "Sesión iniciada.");


            sesionesPorUsuario.put(usuario, sesion);
            sesionesPorId.put(sesion.id, sesion);
            notificarPresencia(usuario, " se ha conectado.");
            return new Acceso(sesion.id, vistaInicial);
        } catch (SQLException e) {
            throw errorBaseDatos(e);
        }
    }

    /*Sirve para cambiar la clave de un usuario. */
    @Override
    public synchronized void cambiarClave(UUID idSesion, String claveActual, String claveNueva)
            throws Aviso, RemoteException {

        //renovarActividad actualiza la última actividad de la sesión y devuelve la sesión correspondiente
        String usuario = renovarActividad(idSesion).usuario;
        validarFormatoClave(claveNueva);
        try {
            if (claveActual == null || !baseDatos.validarUsuario(usuario, claveActual)) {
                throw new Aviso("Clave actual incorrecta.");
            }
            baseDatos.cambiarClave(usuario, claveNueva);
        } catch (SQLException e) {
            throw errorBaseDatos(e);
        }
    }

    /*Sirve para cerrar sesión. */
    @Override
    public synchronized void salir(UUID idSesion) throws Aviso, RemoteException {
        try {
            cerrarSesion(renovarActividad(idSesion));
        } catch (SQLException e) {
            throw errorBaseDatos(e);
        }
    }
    /*Sirve para cerrar sesiones inactivas. */
    synchronized void caducar() {
        // Recorre una copia porque cerrarSesion elimina entradas del índice.
        for (Sesion sesion : List.copyOf(sesionesPorId.values())) {
            if (System.nanoTime() - sesion.ultimaActividad > INACTIVIDAD_MAXIMA_NANOS) {
                try {
                    cerrarSesion(sesion);
                } catch (SQLException e) {
                    e.printStackTrace();
                }
            }
        }
    }
    /*Renueva la actividad de una sesión y devuelve la sesión correspondiente.*/
    private Sesion renovarActividad(UUID idSesion) throws Aviso {
        Sesion sesion = sesionesPorId.get(idSesion);
        //Lanza un aviso si la sesión ha caducado.
        if (sesion == null) {
            throw new Aviso("La sesión ha terminado.");
        }
        sesion.ultimaActividad = System.nanoTime();
        return sesion;
    }

    /*Sirve para cerrar una sesión y notificar a los amigos del usuario que se ha desconectado. */
    private void cerrarSesion(Sesion sesion) throws SQLException {
        sesionesPorId.remove(sesion.id);
        sesionesPorUsuario.remove(sesion.usuario);
        notifyAll();
        notificarPresencia(sesion.usuario, " se ha desconectado.");
    }

    /*Solicitudes de amistad*/
    @Override
    public synchronized void solicitar(UUID idSesion, String destino) throws Aviso, RemoteException {
        String origen = renovarActividad(idSesion).usuario;
        validarNombre(destino);
        // Se comprueba que la solicitud es válida y se crea en la base de datos.
        try {
            if (origen.equals(destino)) {
                throw new Aviso("No puedes solicitarte amistad a ti mismo.");
            }
            if (!baseDatos.existeUsuario(destino)) {
                throw new Aviso("Usuario desconocido.");
            }
            if (baseDatos.sonAmigos(origen, destino)) {
                throw new Aviso("Ya sois amigos.");
            }
            if (baseDatos.existeSolicitud(origen, destino)) {
                throw new Aviso("La solicitud ya está pendiente.");
            }
            if (baseDatos.existeSolicitud(destino, origen)) {
                throw new Aviso("Ya tienes una solicitud de ese usuario.");
            }

            // Crea la solicitud en la base de datos y notifica al destinatario si está conectado.
            baseDatos.crearSolicitud(origen, destino);
            encolarAviso(sesionesPorUsuario.get(destino), "Solicitud de amistad de " + origen + ".");
        } catch (SQLException e) {
            throw errorBaseDatos(e);
        }
    }

    /*Sirve para responder a una solicitud de amistad. */
    @Override
    public synchronized void responder(UUID idSesion, String origen, boolean aceptar) throws Aviso, RemoteException {


        Sesion sesionDestino = renovarActividad(idSesion);
        String destino = sesionDestino.usuario;
        try {
            if (!baseDatos.existeSolicitud(origen, destino)) {
                throw new Aviso("Esa solicitud ya no está pendiente.");
            }
            baseDatos.resolverSolicitud(origen, destino, aceptar);

            String resultado = aceptar ? "Amistad aceptada con " : "Solicitud rechazada de ";
            String respuesta = aceptar ? " ha aceptado" : " ha rechazado";

            // Notifica al usuario que envió la solicitud y al que la recibió.
            encolarAviso(sesionDestino, resultado + origen + ".");
            encolarAviso(sesionesPorUsuario.get(origen), destino + respuesta + " tu solicitud.");
        } catch (SQLException e) {
            throw errorBaseDatos(e);
        }
    }



    /** Espera un aviso hasta cinco segundos y devuelve null si la cola sigue vacía. */
    @Override
    public synchronized Vista esperar(UUID idSesion) throws Aviso, RemoteException {
        Sesion sesion = renovarActividad(idSesion);
        long plazo = System.nanoTime() + ESPERA_AVISOS_NANOS;

        // Espera hasta que haya un aviso pendiente o se agote el plazo.
        while (sesion.avisosPendientes.isEmpty() && sesionesPorId.containsKey(idSesion)) {
            long tiempoRestante = plazo - System.nanoTime();
            if (tiempoRestante <= 0) {
                break;
            }
            try {
                // La espera libera el monitor para que otras llamadas puedan añadir avisos.
                TimeUnit.NANOSECONDS.timedWait(this, tiempoRestante);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RemoteException("Espera interrumpida.");
            }
        }

        renovarActividad(idSesion);
        // Devuelve el primer aviso pendiente o null si no hay ninguno.
        return sesion.avisosPendientes.poll();
    }


    // Crea una vista con los contactos y solicitudes pendientes de un usuario.
    private Vista crearVista(Sesion sesion, String mensaje) throws SQLException {


        //ESTO DEL TREE MAP ES PARA QUE LOS CONTACTOS SALGAN ORDENADOS ALFABÉTICAMENTE PERO NO LO PILLO
        //HAY Q ECHARLE UN VISTAZO
        // YO ENTIENDO QUE PUEDDE SER UN HASHMAP TENGI Q VER
        ///IMPOTTANTEEEEEEEEEEEEEEEEEEEEEEEEEEE
        var contactos = new TreeMap<String, InterfazCliente>();
        for (String amigo : baseDatos.listarAmigos(sesion.usuario)) {
            contactos.put(amigo, null);
        }
        for (Sesion otraSesion : sesionesPorUsuario.values()) {
            if (contactos.containsKey(otraSesion.usuario)) {
                contactos.put(otraSesion.usuario, otraSesion.buzon);
            }
        }
        List<String> solicitudes = baseDatos.listarSolicitudesPendientes(sesion.usuario);
        return new Vista(contactos, solicitudes, mensaje);
    }


    // Notifica a todos los amigos de un usuario que se ha conectado o desconectado.
    private void notificarPresencia(String usuario, String cambio) throws SQLException {
        for (Sesion otraSesion : sesionesPorUsuario.values()) {
            if (sonAmigos(usuario, otraSesion.usuario)) {
                encolarAviso(otraSesion, usuario + cambio);
            }
        }
    }

    // Comprueba si dos usuarios son amigos según la base de datos.
    private boolean sonAmigos(String primero, String segundo) throws SQLException {
        return !primero.equals(segundo) && baseDatos.sonAmigos(primero, segundo);
    }

    // Añade un aviso a la cola de avisos pendientes de una sesión y notifica a cualquier hilo que esté esperando.
    private void encolarAviso(Sesion sesion, String mensaje) throws SQLException {
        if (sesion != null) {
            sesion.avisosPendientes.add(crearVista(sesion, mensaje));
            notifyAll();
        }
    }

    // Valida que un nombre de usuario cumpla con las reglas de formato.
    private static void validarNombre(String usuario) throws Aviso {
        if (usuario == null || !usuario.matches("[a-zA-Z0-9_]{1,24}")) {
            throw new Aviso("Usa de 1 a 24 letras ASCII, números o guiones bajos.");
        }
    }

    // Valida que una clave cumpla con las reglas de formato.
    private static void validarFormatoClave(String clave) throws Aviso {
        if (clave == null || clave.length() < 6 || clave.length() > 128) {
            throw new Aviso("La clave debe tener entre 6 y 128 caracteres.");
        }
    }

    // Convierte una excepción de base de datos en una excepción remota con un mensaje genérico.
    private static RemoteException errorBaseDatos(SQLException e) {
        e.printStackTrace();
        return new RemoteException("Error de base de datos en el servidor.");
    }
}
