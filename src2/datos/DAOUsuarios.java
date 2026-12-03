package datos;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Consultas de cuentas y credenciales. */
final class DAOUsuarios {
    private final Connection db;
    private final SecureRandom azar = new SecureRandom();

    DAOUsuarios(Connection db) {
        this.db = db;
    }

    public boolean existeUsuario(String nombre) throws SQLException {
        String sql = "SELECT 1 FROM cuenta WHERE nombre = ?";
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setString(1, nombre);
            try (var resultado = consulta.executeQuery()) {
                return resultado.next();
            }
        }
    }

    public void crearUsuario(String nombre, String clave) throws SQLException {
        byte[] sal = azar.generateSeed(16);
        byte[] hash = derivar(clave, sal);
        String sql = "INSERT INTO cuenta (nombre, sal, hash) VALUES (?, ?, ?)";
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setString(1, nombre);
            consulta.setBytes(2, sal);
            consulta.setBytes(3, hash);
            consulta.executeUpdate();
        }
    }

    public void cambiarClave(String nombre, String clave) throws SQLException {
        byte[] sal = azar.generateSeed(16);
        byte[] hash = derivar(clave, sal);
        String sql = "UPDATE cuenta SET sal = ?, hash = ? WHERE nombre = ?";
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setBytes(1, sal);
            consulta.setBytes(2, hash);
            consulta.setString(3, nombre);
            consulta.executeUpdate();
        }
    }

    /* Recalcula el hash con la sal guardada y lo compara con el de la cuenta. */
    public boolean validarUsuario(String nombre, String clave) throws SQLException {
        String sql = "SELECT sal, hash FROM cuenta WHERE nombre = ?";
        try (var consulta = db.prepareStatement(sql)) {
            consulta.setString(1, nombre);
            try (var resultado = consulta.executeQuery()) {
                if (!resultado.next()) {
                    return false;
                }
                byte[] sal = resultado.getBytes("sal");
                byte[] hashGuardado = resultado.getBytes("hash");
                return MessageDigest.isEqual(hashGuardado, derivar(clave, sal));
            }
        }
    }

    /** Deriva con PBKDF2 el hash que se guarda junto a la sal de la cuenta. */
    private byte[] derivar(String clave, byte[] sal) {
        var spec = new PBEKeySpec(clave.toCharArray(), sal, 210000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        } finally {
            spec.clearPassword();
        }
    }
}
