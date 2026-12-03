package datos;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;

/** Abre la conexión H2 y ofrece al servidor las operaciones de persistencia. */
public final class FachadaBaseDatos {
    private final Connection db;
    private final DAOUsuarios usuarios;
    private final DAOAmistades amistades;
    private final DAOSolicitudes solicitudes;

    public FachadaBaseDatos(String ruta) throws SQLException {
        db = DriverManager.getConnection("jdbc:h2:file:" + ruta);
        crearTablas();
        usuarios = new DAOUsuarios(db);
        amistades = new DAOAmistades(db);
        solicitudes = new DAOSolicitudes(db);
    }

    public boolean existeUsuario(String nombre) throws SQLException {
        return usuarios.existeUsuario(nombre);
    }

    public void crearUsuario(String nombre, String clave) throws SQLException {
        usuarios.crearUsuario(nombre, clave);
    }

    public void cambiarClave(String nombre, String clave) throws SQLException {
        usuarios.cambiarClave(nombre, clave);
    }

    public boolean validarUsuario(String nombre, String clave) throws SQLException {
        return usuarios.validarUsuario(nombre, clave);
    }

    public boolean sonAmigos(String primero, String segundo) throws SQLException {
        return amistades.sonAmigos(primero, segundo);
    }

    public boolean existeSolicitud(String origen, String destino) throws SQLException {
        return solicitudes.existeSolicitud(origen, destino);
    }

    public List<String> listarSolicitudesPendientes(String destino) throws SQLException {
        return solicitudes.listarSolicitudesPendientes(destino);
    }

    public void crearSolicitud(String origen, String destino) throws SQLException {
        solicitudes.crearSolicitud(origen, destino);
    }

    /** Elimina la solicitud y, si se acepta, crea la amistad en la misma transacción. */
    public void resolverSolicitud(String origen, String destino, boolean aceptar) throws SQLException {
        db.setAutoCommit(false);
        try {
            solicitudes.eliminarSolicitud(origen, destino);
            if (aceptar) {
                amistades.crearAmistad(origen, destino);
            }
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(true);
        }
    }

    public List<String> listarAmigos(String usuario) throws SQLException {
        return amistades.listarAmigos(usuario);
    }

    //La sal y el hash de la clave se guardan en la base de datos para que puedan ser verificados al iniciar sesión.
    private void crearTablas() throws SQLException {
        try (var sentencia = db.createStatement()) {
            sentencia.executeUpdate("""
                CREATE TABLE IF NOT EXISTS cuenta (
                    nombre VARCHAR PRIMARY KEY,
                    sal VARBINARY NOT NULL,
                    hash VARBINARY NOT NULL
                )
                """);
            sentencia.executeUpdate("""
                CREATE TABLE IF NOT EXISTS amistad (
                    a VARCHAR REFERENCES cuenta,
                    b VARCHAR REFERENCES cuenta,
                    PRIMARY KEY (a, b),
                    CHECK (a < b)
                )
                """);
            sentencia.executeUpdate("""
                CREATE TABLE IF NOT EXISTS solicitud (
                    origen VARCHAR REFERENCES cuenta,
                    destino VARCHAR REFERENCES cuenta,
                    PRIMARY KEY (origen, destino),
                    CHECK (origen <> destino)
                )
                """);
        }
    }
}
