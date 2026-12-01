import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * DAO del servidor: ÚNICA clase que habla con la base de datos H2.
 *
 * - Los clientes nunca acceden a la base de datos: solo la usa el servidor,
 *   y siempre a través de esta clase (ImplementacionServidor -> DAOServidor).
 * - H2 en modo embebido: los datos quedan en el fichero  datos/datos.mv.db
 *   (datos.trace.db es solo el registro de errores de H2).
 * - Todas las consultas son parametrizadas (PreparedStatement): sin inyección SQL.
 *
 * Tablas (con prefijo CHAT_ para no chocar con tablas de otras prácticas):
 *   CHAT_USUARIOS(nombre, sal, clave_hash)   clave guardada como hash con sal
 *   CHAT_AMISTADES(a, b)                     una fila por pareja con a < b (relación biyectiva)
 *   CHAT_SOLICITUDES(origen, destino)        solicitudes de amistad pendientes
 */
public class DAOServidor implements AutoCloseable {
    private final Connection con;

    /** @param ruta ruta del fichero sin extensión, p. ej. "./datos/datos" */
    public DAOServidor(String ruta) throws SQLException, ClassNotFoundException {
        Class.forName("org.h2.Driver"); // falla con un mensaje claro si falta lib/h2.jar
        File carpeta = new File(ruta).getAbsoluteFile().getParentFile();
        if (carpeta != null) {
            carpeta.mkdirs();
        }
        con = DriverManager.getConnection("jdbc:h2:" + ruta, "sa", "");
        try (Statement st = con.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS CHAT_USUARIOS ("
                    + "nombre VARCHAR(20) PRIMARY KEY, "
                    + "sal VARCHAR(64) NOT NULL, "
                    + "clave_hash VARCHAR(128) NOT NULL)");
            st.execute("CREATE TABLE IF NOT EXISTS CHAT_AMISTADES ("
                    + "a VARCHAR(20) NOT NULL, "
                    + "b VARCHAR(20) NOT NULL, "
                    + "PRIMARY KEY (a, b), "
                    + "CONSTRAINT CHAT_AMISTADES_ORDEN CHECK (a < b), "
                    + "FOREIGN KEY (a) REFERENCES CHAT_USUARIOS(nombre), "
                    + "FOREIGN KEY (b) REFERENCES CHAT_USUARIOS(nombre))");
            st.execute("CREATE TABLE IF NOT EXISTS CHAT_SOLICITUDES ("
                    + "origen VARCHAR(20) NOT NULL, "
                    + "destino VARCHAR(20) NOT NULL, "
                    + "PRIMARY KEY (origen, destino), "
                    + "CONSTRAINT CHAT_SOLICITUDES_DISTINTOS CHECK (origen <> destino), "
                    + "FOREIGN KEY (origen) REFERENCES CHAT_USUARIOS(nombre), "
                    + "FOREIGN KEY (destino) REFERENCES CHAT_USUARIOS(nombre))");
        }
    }

    /** Registra el fallo en el log del servidor; al cliente solo le llega un mensaje genérico. */
    private static ErrorServicio fallo(SQLException e) {
        System.err.println("[BD] " + e);
        return new ErrorServicio("Error interno del servidor");
    }

    // ----------------------------------------------------------------- usuarios

    public synchronized boolean existe(String nombre) throws ErrorServicio {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT 1 FROM CHAT_USUARIOS WHERE nombre = ?")) {
            ps.setString(1, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    /** @return false si el usuario ya existía */
    public synchronized boolean crearUsuario(String nombre, String sal, String hash)
            throws ErrorServicio {
        if (existe(nombre)) {
            return false;
        }
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO CHAT_USUARIOS(nombre, sal, clave_hash) VALUES (?, ?, ?)")) {
            ps.setString(1, nombre);
            ps.setString(2, sal);
            ps.setString(3, hash);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    /** @return {sal, hash} o null si el usuario no existe */
    public synchronized String[] credenciales(String nombre) throws ErrorServicio {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT sal, clave_hash FROM CHAT_USUARIOS WHERE nombre = ?")) {
            ps.setString(1, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new String[] {rs.getString(1), rs.getString(2)} : null;
            }
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    public synchronized void cambiarClave(String nombre, String sal, String hash)
            throws ErrorServicio {
        try (PreparedStatement ps = con.prepareStatement(
                "UPDATE CHAT_USUARIOS SET sal = ?, clave_hash = ? WHERE nombre = ?")) {
            ps.setString(1, sal);
            ps.setString(2, hash);
            ps.setString(3, nombre);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    // ---------------------------------------------------------------- amistades

    public synchronized List<String> amigosDe(String nombre) throws ErrorServicio {
        List<String> r = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT b FROM CHAT_AMISTADES WHERE a = ? "
                + "UNION SELECT a FROM CHAT_AMISTADES WHERE b = ?")) {
            ps.setString(1, nombre);
            ps.setString(2, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    r.add(rs.getString(1));
                }
            }
            return r;
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    public synchronized boolean sonAmigos(String x, String y) throws ErrorServicio {
        String a = x.compareTo(y) < 0 ? x : y;
        String b = x.compareTo(y) < 0 ? y : x;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT 1 FROM CHAT_AMISTADES WHERE a = ? AND b = ?")) {
            ps.setString(1, a);
            ps.setString(2, b);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    // -------------------------------------------------------------- solicitudes

    public synchronized boolean haySolicitud(String origen, String destino) throws ErrorServicio {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT 1 FROM CHAT_SOLICITUDES WHERE origen = ? AND destino = ?")) {
            ps.setString(1, origen);
            ps.setString(2, destino);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    public synchronized int contarSolicitudesPara(String destino) throws ErrorServicio {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT COUNT(*) FROM CHAT_SOLICITUDES WHERE destino = ?")) {
            ps.setString(1, destino);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    public synchronized void crearSolicitud(String origen, String destino) throws ErrorServicio {
        if (haySolicitud(origen, destino)) {
            return;
        }
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO CHAT_SOLICITUDES(origen, destino) VALUES (?, ?)")) {
            ps.setString(1, origen);
            ps.setString(2, destino);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    public synchronized List<String> solicitudesPara(String destino) throws ErrorServicio {
        List<String> r = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT origen FROM CHAT_SOLICITUDES WHERE destino = ? ORDER BY origen")) {
            ps.setString(1, destino);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    r.add(rs.getString(1));
                }
            }
            return r;
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    /** Acepta la solicitud (la borra y crea la amistad) en una única transacción. */
    public synchronized boolean aceptarSolicitud(String origen, String destino)
            throws ErrorServicio {
        String a = origen.compareTo(destino) < 0 ? origen : destino;
        String b = origen.compareTo(destino) < 0 ? destino : origen;
        try {
            con.setAutoCommit(false);
            try (PreparedStatement del = con.prepareStatement(
                    "DELETE FROM CHAT_SOLICITUDES WHERE origen = ? AND destino = ?")) {
                del.setString(1, origen);
                del.setString(2, destino);
                if (del.executeUpdate() == 0) {
                    con.rollback();
                    return false;
                }
            }
            if (!sonAmigos(a, b)) {
                try (PreparedStatement ins = con.prepareStatement(
                        "INSERT INTO CHAT_AMISTADES(a, b) VALUES (?, ?)")) {
                    ins.setString(1, a);
                    ins.setString(2, b);
                    ins.executeUpdate();
                }
            }
            con.commit();
            return true;
        } catch (SQLException e) {
            try {
                con.rollback();
            } catch (SQLException ignorada) { }
            throw fallo(e);
        } finally {
            try {
                con.setAutoCommit(true);
            } catch (SQLException ignorada) { }
        }
    }

    public synchronized boolean rechazarSolicitud(String origen, String destino)
            throws ErrorServicio {
        try (PreparedStatement ps = con.prepareStatement(
                "DELETE FROM CHAT_SOLICITUDES WHERE origen = ? AND destino = ?")) {
            ps.setString(1, origen);
            ps.setString(2, destino);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw fallo(e);
        }
    }

    @Override
    public synchronized void close() {
        try {
            con.close();
        } catch (SQLException ignorada) { }
    }
}
