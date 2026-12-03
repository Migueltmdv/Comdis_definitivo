package datos;

import java.sql.Connection;
import java.sql.SQLException;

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

    /* Ordena los nombres para representar cada amistad con una única fila. */
    private String[] ordenarNombres(String primero, String segundo) {
        return primero.compareTo(segundo) < 0
            ? new String[]{primero, segundo}
            : new String[]{segundo, primero};
    }
}
