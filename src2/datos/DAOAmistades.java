package datos;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

final class DAOAmistades {
    private final Connection db;

    DAOAmistades(Connection db) {
        this.db = db;
    }

    public boolean sonAmigos(String primero, String segundo) throws SQLException {
        String[] nombres = ordenarNombres(primero, segundo);
        String sql = "SELECT 1 FROM amistad WHERE a = ? AND b = ?";
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setString(1, nombres[0]);
            consulta.setString(2, nombres[1]);
            try (var resultado = consulta.executeQuery()) {
                return resultado.next();
            }
        }
    }

    void crearAmistad(String primero, String segundo) throws SQLException {
        String[] nombres = ordenarNombres(primero, segundo);
        String sql = "INSERT INTO amistad (a, b) VALUES (?, ?)";
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setString(1, nombres[0]);
            consulta.setString(2, nombres[1]);
            consulta.executeUpdate();
        }
    }

    public List<String> obtenerAmigos(String nombre) throws SQLException {
        List<String> amigos = new ArrayList<>();
        String sql = "SELECT a, b FROM amistad WHERE a = ? OR b = ?";
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setString(1, nombre);
            consulta.setString(2, nombre);
            try (var resultado = consulta.executeQuery()) {
                while (resultado.next()) {
                    String amigo = resultado.getString("a").equals(nombre)
                        ? resultado.getString("b")
                        : resultado.getString("a");
                    amigos.add(amigo);
                }
            }
        }
        return amigos;
    }

    public List<String> listarAmigos(String usuario) throws SQLException {
        String sql = "SELECT a FROM amistad WHERE b = ? UNION SELECT b FROM amistad WHERE a = ? ORDER BY 1";
        var amigos = new ArrayList<String>();
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setString(1, usuario);
            consulta.setString(2, usuario);
            try (var resultado = consulta.executeQuery()) {
                while (resultado.next()) {
                    amigos.add(resultado.getString(1));
                }
            }
        }
        return amigos;
    }

    /* Ordena los nombres para representar cada amistad con una única fila. */
    private String[] ordenarNombres(String primero, String segundo) {
        return primero.compareTo(segundo) < 0
            ? new String[]{primero, segundo}
            : new String[]{segundo, primero};
    }
}
