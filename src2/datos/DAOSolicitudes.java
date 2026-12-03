package datos;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;


final class DAOSolicitudes {
    private final Connection db;

    DAOSolicitudes(Connection db) {
        this.db = db;
    }

    public boolean existeSolicitud(String origen, String destino) throws SQLException {
        String sql = "SELECT 1 FROM solicitud WHERE origen = ? AND destino = ?";
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setString(1, origen);
            consulta.setString(2, destino);
            try (var resultado = consulta.executeQuery()) {
                return resultado.next();
            }
        }
    }

    public List<String> listarSolicitudesPendientes(String destino) throws SQLException {
        List<String> solicitantes = new ArrayList<>();
        String sql = "SELECT origen FROM solicitud WHERE destino = ? ORDER BY origen";
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setString(1, destino);
            try (var resultado = consulta.executeQuery()) {
                while (resultado.next()) {
                    solicitantes.add(resultado.getString("origen"));
                }
            }
        }
        return solicitantes;
    }

    public void crearSolicitud(String origen, String destino) throws SQLException {
        String sql = "INSERT INTO solicitud (origen, destino) VALUES (?, ?)";
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setString(1, origen);
            consulta.setString(2, destino);
            consulta.executeUpdate();
        }
    }

    void eliminarSolicitud(String origen, String destino) throws SQLException {
        String sql = "DELETE FROM solicitud WHERE origen = ? AND destino = ?";
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setString(1, origen);
            consulta.setString(2, destino);
            consulta.executeUpdate();
        }
    }
}
